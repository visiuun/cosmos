package dev.vis.cosmos.data.satellites

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Sgp4
import dev.vis.cosmos.astro.Tle
import dev.vis.cosmos.data.net.OpenDataClient
import dev.vis.cosmos.domain.net.OpenEndpoint
import dev.vis.cosmos.ui.format.Str
import java.io.File

/** Broad families of satellites, used for colours and filters. */
enum class SatCategory(private val englishLabel: String, @StringRes val labelRes: Int, val color: Int) {
    STATION("Space stations", R.string.sat_cat_station, 0xFFFFD54F.toInt()),
    STARLINK("Starlink", R.string.sat_cat_starlink, 0xFF8AB4F8.toInt()),
    ONEWEB("OneWeb", R.string.sat_cat_oneweb, 0xFF80CBC4.toInt()),
    NAVIGATION("Navigation", R.string.sat_cat_navigation, 0xFFA5D6A7.toInt()),
    WEATHER("Weather", R.string.sat_cat_weather, 0xFF81D4FA.toInt()),
    SCIENCE("Science", R.string.sat_cat_science, 0xFFCE93D8.toInt()),
    COMMS("Communications", R.string.sat_cat_comms, 0xFFFFAB91.toInt()),
    OTHER("Other", R.string.sat_cat_other, 0xFFB0BEC5.toInt());

    /** Localised label; English when resources are unavailable (plain JVM tests). */
    val label: String get() = Str.or(labelRes, englishLabel)

    companion object {
        private val stationWords = listOf("ISS", "TIANHE", "WENTIAN", "MENGTIAN", "CSS ", "SHENZHOU", "TIANZHOU", "SOYUZ-MS", "PROGRESS-MS", "CREW DRAGON", "DRAGON", "CYGNUS", "STARLINER", "AXIOM")
        private val navWords = listOf("NAVSTAR", "GPS ", "GLONASS", "GALILEO", "GSAT0", "BEIDOU", "QZS", "IRNSS", "NAVIC")
        private val weatherWords = listOf("NOAA", "GOES", "METEOSAT", "METOP", "HIMAWARI", "FENGYUN", "FY-", "DMSP", "SUOMI", "JPSS", "ELEKTRO", "METEOR-M", "INSAT-3D", "GK-2")
        private val scienceWords = listOf("HST", "HUBBLE", "TESS", "SWIFT", "FERMI", "NUSTAR", "AQUA", "TERRA", "LANDSAT", "SENTINEL", "ICESAT", "GRACE", "SMAP", "CALIPSO", "CLOUDSAT", "XMM", "CHANDRA", "INTEGRAL", "GAIA", "CHEOPS", "IXPE", "SWOT", "AURA", "JASON", "OCO-2", "SDO", "HINODE", "IRIS", "SPEKTR")
        private val commsWords = listOf("INTELSAT", "SES", "EUTELSAT", "IRIDIUM", "GLOBALSTAR", "ORBCOMM", "TDRS", "INMARSAT", "VIASAT", "KUIPER", "ASTRA", "TELSTAR", "ECHOSTAR", "DIRECTV", "SIRIUS", "XM-", "AMAZONAS", "HISPASAT", "ARABSAT", "THURAYA", "O3B", "TURKSAT", "YAMAL", "EXPRESS", "CHINASAT", "APSTAR", "ASIASAT", "JCSAT", "SKYNET", "MUOS", "WGS", "AEHF", "LUCH")

        fun of(name: String, catalogNumber: Int): SatCategory {
            val n = name.uppercase()
            val fragment = n.contains("OBJECT") || n.contains(" DEB") || n.contains("R/B") || n.contains("ISS-")
            return when {
                catalogNumber == 25544 || catalogNumber == 48274 -> STATION
                !fragment && stationWords.any { n.startsWith(it) || n.contains("($it") } -> STATION
                n.startsWith("STARLINK") -> STARLINK
                n.startsWith("ONEWEB") -> ONEWEB
                navWords.any { n.contains(it) } -> NAVIGATION
                weatherWords.any { n.startsWith(it) } -> WEATHER
                scienceWords.any { n.startsWith(it) } -> SCIENCE
                commsWords.any { n.startsWith(it) } -> COMMS
                else -> OTHER
            }
        }
    }
}

class Satellite(
    val tle: Tle,
    val sgp4: Sgp4,
    val category: SatCategory,
    /** On CelesTrak's list of the ~150 brightest satellites. */
    val bright: Boolean,
) {
    val name: String get() = tle.name
    val id: Int get() = tle.catalogNumber

    /** Readable name: "ISS (ZARYA)" stays, "STARLINK-1234" becomes "Starlink-1234". */
    val displayName: String get() = when (tle.catalogNumber) {
        25544 -> Str.or(R.string.sat_name_iss, "International Space Station")
        20580 -> Str.or(R.string.sat_name_hubble, "Hubble Space Telescope")
        else -> prettyName
    }
    private val prettyName: String = prettify(tle.name, tle.catalogNumber)

    companion object {
        private fun prettify(raw: String, id: Int): String {
            if (id == 48274) return "Tiangong (CSS)"
            val keepUpper = setOf("ISS", "CSS", "GPS", "NOAA", "GOES", "HST", "TESS", "USA", "SES", "NAVSTAR", "TDRS", "DMSP", "ICESAT", "SMAP", "OCO", "IRIS", "SDO", "XMM", "WGS", "AEHF", "MUOS", "JCSAT", "O3B", "QZS", "IRNSS", "GSAT", "CZ", "SL", "R/B", "DEB", "II", "III", "IV", "NROL")
            return raw.split(' ').joinToString(" ") { w ->
                val core = w.trim('(', ')', ',')
                if (core.isEmpty() || core.any { it.isDigit() } && core.length <= 4 || core in keepUpper || core.length <= 3) w
                else w.lowercase().replace(Regex("(^|[(-])([a-z])")) { it.groupValues[1] + it.groupValues[2].uppercase() }
            }
        }
    }
}

/**
 * Orbital elements for every active satellite (CelesTrak "active", about 15,000 objects) plus the bright
 * list. A copy ships with the app so it works offline from the first launch; a fresh set is downloaded
 * at most every [OpenEndpoint.CELESTRAK] refresh interval and kept in app storage.
 */
class SatelliteRepository(private val context: Context) {
    private val dir = File(context.filesDir, "tle").apply { mkdirs() }
    private val activeFile = File(dir, "active.tle")
    private val visualFile = File(dir, "visual.tle")

    /** Age of the newest elements in milliseconds, or null before anything is loaded. */
    fun cachedAgeMillis(): Long? = activeFile.takeIf { it.exists() }?.let { System.currentTimeMillis() - it.lastModified() }

    fun load(): List<Satellite> {
        val active = if (activeFile.exists()) activeFile.readText() else context.assets.open("tle/active.tle").bufferedReader().readText()
        val visual = if (visualFile.exists()) visualFile.readText() else context.assets.open("tle/visual.tle").bufferedReader().readText()
        val brightIds = Tle.parseAll(visual).mapTo(HashSet()) { it.catalogNumber }
        val seen = HashSet<Int>()
        val out = ArrayList<Satellite>(16_000)
        val now = System.currentTimeMillis()
        for (tle in Tle.parseAll(active) + Tle.parseAll(visual)) {
            if (!seen.add(tle.catalogNumber)) continue
            // Elements more than 60 days old are useless for anything in low orbit.
            if (now - tle.epochMillis > 60L * 86_400_000L && tle.periodMinutes < 225) continue
            val sgp4 = Sgp4(tle)
            out += Satellite(tle, sgp4, SatCategory.of(tle.name, tle.catalogNumber), tle.catalogNumber in brightIds)
        }
        return out
    }

    /** Downloads fresh elements if the cache is older than the refresh interval. Returns true if updated. */
    suspend fun refreshIfStale(force: Boolean = false): Boolean {
        val age = cachedAgeMillis()
        val minAge = OpenEndpoint.CELESTRAK.minRefreshMinutes * 60_000L
        if (!force && age != null && age < minAge) return false
        return try {
            val base = OpenEndpoint.CELESTRAK.baseUrl + "gp.php?FORMAT=tle&GROUP="
            val active = OpenDataClient.get(base + "active", timeoutMs = 30_000)
            if (Tle.parseAll(active).size < 1000) return false
            val visual = runCatching { OpenDataClient.get(base + "visual") }.getOrNull()
            File(dir, "active.tmp").apply { writeText(active) }.renameTo(activeFile)
            if (visual != null && Tle.parseAll(visual).isNotEmpty()) visualFile.writeText(visual)
            true
        } catch (e: Exception) {
            Log.w("Satellites", "TLE refresh failed: ${e.message}")
            false
        }
    }
}

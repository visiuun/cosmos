package dev.vis.cosmos.data.catalog

import android.content.Context
import dev.vis.cosmos.astro.Vec3
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** A named star (only stars with a proper name or a Bayer/Flamsteed designation have one). */
data class StarName(val proper: String, val designation: String, val constellation: String) {
    val display: String get() = proper.ifEmpty { designation }
}

class Constellation(
    val abbr: String,
    val name: String,
    val english: String,
    /** Pairs of star indices into [SkyCatalog] arrays. */
    val segments: IntArray,
    /** Mean direction of the line stars, J2000. */
    val center: Vec3,
)

class DeepSkyObject(
    val id: String,
    val catalogId: String,
    val name: String,
    /** OpenNGC type in English, used for logic; see [typeLabel] for display. */
    val type: String,
    val direction: Vec3,
    val magnitude: Double,
    val sizeArcmin: Double,
    val constellation: String,
    /** [type] in the user's language. */
    val typeLabel: String = type,
) {
    val display: String get() = if (name.isNotEmpty()) "$id · $name" else id
    val isMessier: Boolean get() = id.startsWith("M") && id.drop(1).all { it.isDigit() }
}

/**
 * Bundled star, constellation and deep-sky catalogs (HYG 4.1, Stellarium modern sky culture, OpenNGC),
 * all in the J2000 equatorial frame. Stars are sorted brightest first.
 */
class SkyCatalog(
    val starCount: Int,
    /** x, y, z per star: J2000 unit vectors. */
    val starDirs: FloatArray,
    val starMags: FloatArray,
    /** r, g, b per star, from the B−V colour index. */
    val starColors: FloatArray,
    val starHip: IntArray,
    val names: Map<Int, StarName>,
    val hipToIndex: Map<Int, Int>,
    val constellations: List<Constellation>,
    val deepSky: List<DeepSkyObject>,
) {
    fun starDirection(i: Int) = Vec3(starDirs[i * 3].toDouble(), starDirs[i * 3 + 1].toDouble(), starDirs[i * 3 + 2].toDouble())

    fun starName(i: Int): StarName? = names[starHip[i]]

    fun constellationOf(abbr: String): Constellation? = constellations.firstOrNull { it.abbr.equals(abbr, ignoreCase = true) }

    companion object {
        fun load(context: Context): SkyCatalog {
            val assets = context.assets
            val local = localNames(context)
            val bytes = assets.open("catalog/stars.bin").use { it.readBytes() }
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val n = buf.int
            val dirs = FloatArray(n * 3)
            val mags = FloatArray(n)
            val colors = FloatArray(n * 3)
            val hips = IntArray(n)
            val hipToIndex = HashMap<Int, Int>(n)
            // Proper motion from J2000 to the current year: fast stars (Barnard's Star, 61 Cygni, Arcturus)
            // have moved arcminutes since the catalog epoch.
            val years = (System.currentTimeMillis() / 31_557_600_000.0) - 30.0 // years since 2000.0
            val masToRad = Math.PI / 180.0 / 3_600_000.0
            for (i in 0 until n) {
                var ra = buf.float.toDouble()
                var dec = buf.float.toDouble()
                mags[i] = buf.float
                val bv = buf.float
                hips[i] = buf.int
                val pmRa = buf.float.toDouble()
                val pmDec = buf.float.toDouble()
                val c0 = cos(dec)
                if (c0 > 1e-6) ra += pmRa * years * masToRad / c0
                dec += pmDec * years * masToRad
                val c = cos(dec)
                dirs[i * 3] = (c * cos(ra)).toFloat()
                dirs[i * 3 + 1] = (c * sin(ra)).toFloat()
                dirs[i * 3 + 2] = sin(dec).toFloat()
                bvToRgb(bv, colors, i * 3)
                if (hips[i] != 0) hipToIndex[hips[i]] = i
            }

            val names = HashMap<Int, StarName>()
            assets.open("catalog/star_names.tsv").bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val p = line.split('\t')
                    if (p.size >= 4) names[p[0].toInt()] = StarName(local.stars[p[0]] ?: p[1], p[2], p[3])
                }
            }

            val constellations = ArrayList<Constellation>()
            val cj = JSONArray(assets.open("catalog/constellations.json").bufferedReader().readText())
            for (i in 0 until cj.length()) {
                val o = cj.getJSONObject(i)
                val lines = o.getJSONArray("lines")
                val seg = ArrayList<Int>()
                var cx = 0.0
                var cy = 0.0
                var cz = 0.0
                for (j in 0 until lines.length()) {
                    val pair = lines.getJSONArray(j)
                    val a = hipToIndex[pair.getInt(0)] ?: continue
                    val b = hipToIndex[pair.getInt(1)] ?: continue
                    seg += a
                    seg += b
                    for (s in intArrayOf(a, b)) {
                        cx += dirs[s * 3]
                        cy += dirs[s * 3 + 1]
                        cz += dirs[s * 3 + 2]
                    }
                }
                constellations += Constellation(
                    o.getString("abbr"), o.getString("name"), local.constellations[o.getString("abbr")] ?: o.optString("english"),
                    seg.toIntArray(), Vec3(cx, cy, cz).normalized(),
                )
            }

            val deepSky = ArrayList<DeepSkyObject>()
            val dj = JSONArray(assets.open("catalog/dso.json").bufferedReader().readText())
            for (i in 0 until dj.length()) {
                val o = dj.getJSONObject(i)
                val id = o.getString("id")
                val type = o.getString("type")
                deepSky += DeepSkyObject(
                    id, o.getString("catalog"), local.dso[id] ?: o.optString("name"), type,
                    Vec3.fromSpherical(o.getDouble("ra"), o.getDouble("dec")),
                    o.getDouble("mag"), o.getDouble("size"), o.optString("con"),
                    local.types[type] ?: type,
                )
            }
            return SkyCatalog(n, dirs, mags, colors, hips, names, hipToIndex, constellations, deepSky)
        }

        private class LocalNames(
            val constellations: Map<String, String> = emptyMap(),
            val dso: Map<String, String> = emptyMap(),
            val types: Map<String, String> = emptyMap(),
            val stars: Map<String, String> = emptyMap(),
        )

        /** Names in the user's language from catalog/i18n/<language>.json, when there is one. */
        private fun localNames(context: Context): LocalNames {
            val lang = context.resources.configuration.locales[0].language
            val text = runCatching { context.assets.open("catalog/i18n/$lang.json").bufferedReader().readText() }.getOrNull()
                ?: return LocalNames()
            val o = JSONObject(text)
            fun map(key: String): Map<String, String> {
                val m = o.optJSONObject(key) ?: return emptyMap()
                return m.keys().asSequence().associateWith { m.getString(it) }
            }
            return LocalNames(map("constellations"), map("dso"), map("types"), map("stars"))
        }

        /** B−V colour index → sRGB, via the Ballesteros temperature and a blackbody approximation. */
        fun bvToRgb(bv: Float, out: FloatArray, offset: Int) {
            val b = bv.coerceIn(-0.4f, 2.0f).toDouble()
            val t = 4600.0 * (1.0 / (0.92 * b + 1.7) + 1.0 / (0.92 * b + 0.62))
            val (r, g, bl) = kelvinToRgb(t)
            // Desaturate a little: stars look nearly white to the eye, with a hint of colour.
            val s = 0.75
            out[offset] = (1 - s + s * r).toFloat()
            out[offset + 1] = (1 - s + s * g).toFloat()
            out[offset + 2] = (1 - s + s * bl).toFloat()
        }

        /** Tanner Helland's blackbody fit, normalised to 0..1. */
        fun kelvinToRgb(kelvin: Double): Triple<Double, Double, Double> {
            val t = kelvin / 100.0
            val r = if (t <= 66) 255.0 else 329.698727446 * (t - 60).pow(-0.1332047592)
            val g = if (t <= 66) 99.4708025861 * ln(t) - 161.1195681661 else 288.1221695283 * (t - 60).pow(-0.0755148492)
            val b = when {
                t >= 66 -> 255.0
                t <= 19 -> 0.0
                else -> 138.5177312231 * ln(t - 10) - 305.0447927307
            }
            fun c(v: Double) = min(255.0, max(0.0, v)) / 255.0
            return Triple(c(r), c(g), c(b))
        }
    }
}

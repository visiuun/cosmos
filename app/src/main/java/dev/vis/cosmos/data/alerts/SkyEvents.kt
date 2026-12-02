package dev.vis.cosmos.data.alerts

import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.PassPredictor
import dev.vis.cosmos.astro.RAD
import dev.vis.cosmos.astro.RiseSet
import dev.vis.cosmos.astro.Sgp4
import dev.vis.cosmos.astro.Tle
import dev.vis.cosmos.astro.angleBetween
import dev.vis.cosmos.astro.lon
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** One thing worth telling the user about, and when to tell them. */
data class SkyEvent(
    /** Stable id, so the same event is never announced twice. */
    val id: String,
    val notifyAt: Long,
    val channel: AlertChannel,
    val title: String,
    val text: String,
)

/**
 * The annual meteor showers with a zenithal hourly rate of 10 or more. Peaks drift by about a day from
 * year to year; [peakMonth]/[peakDay] is the usual night of maximum.
 */
enum class MeteorShower(val displayName: String, val peakMonth: Int, val peakDay: Int, val zhr: Int, val radiant: String, val parent: String) {
    QUADRANTIDS("Quadrantids", 1, 3, 110, "Boötes", "asteroid 2003 EH1"),
    LYRIDS("Lyrids", 4, 22, 18, "Lyra", "comet Thatcher"),
    ETA_AQUARIIDS("Eta Aquariids", 5, 6, 50, "Aquarius", "comet Halley"),
    SOUTHERN_DELTA_AQUARIIDS("Southern Delta Aquariids", 7, 30, 25, "Aquarius", "comet 96P/Machholz"),
    PERSEIDS("Perseids", 8, 12, 100, "Perseus", "comet Swift–Tuttle"),
    DRACONIDS("Draconids", 10, 8, 10, "Draco", "comet Giacobini–Zinner"),
    ORIONIDS("Orionids", 10, 21, 20, "Orion", "comet Halley"),
    LEONIDS("Leonids", 11, 17, 15, "Leo", "comet Tempel–Tuttle"),
    GEMINIDS("Geminids", 12, 14, 150, "Gemini", "asteroid 3200 Phaethon"),
    URSIDS("Ursids", 12, 22, 10, "Ursa Minor", "comet Tuttle"),
}

object SkyEvents {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private fun localTime(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun today(now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    /** Visible passes of the ISS and Tiangong (and, if asked, the ~150 brightest satellites). */
    fun passes(tleText: String, visualText: String?, observer: Observer, now: Long, leadMinutes: Int, bright: Boolean, hours: Int = 24): List<SkyEvent> {
        val wanted = HashSet<Int>().apply { add(25544); add(48274) }
        if (bright && visualText != null) Tle.parseAll(visualText).forEach { wanted += it.catalogNumber }
        val tles = (Tle.parseAll(tleText) + (visualText?.let(Tle::parseAll) ?: emptyList())).filter { it.catalogNumber in wanted }.distinctBy { it.catalogNumber }
        val out = ArrayList<SkyEvent>()
        for (tle in tles) {
            val sat = Sgp4(tle)
            if (sat.deepSpace) continue
            val name = when (tle.catalogNumber) {
                25544 -> "The ISS"
                48274 -> "Tiangong"
                else -> tle.name.trim()
            }
            for (p in PassPredictor.passes(sat, observer, now, hours, minElevation = 25.0, limit = 4)) {
                if (!p.visible) continue
                val at = p.rise - leadMinutes * 60_000L
                if (at < now) continue
                out += SkyEvent(
                    id = "pass-${tle.catalogNumber}-${p.rise / 60_000}",
                    notifyAt = at,
                    channel = AlertChannel.PASSES,
                    title = "$name passes over in $leadMinutes minutes",
                    text = "Rises in the ${Coordinates.compassPoint(p.riseAzimuth)}, ${p.maxElevation.roundToInt()}° high at best, " +
                        "sets in the ${Coordinates.compassPoint(p.setAzimuth)}. Visible for about ${((p.set - p.rise) / 60_000).coerceAtLeast(1)} min.",
                )
            }
        }
        return out
    }

    /** Full and new moons in the next two days, announced at 18:00 on the day. */
    fun moonPhases(now: Long): List<SkyEvent> {
        val out = ArrayList<SkyEvent>()
        for ((target, label) in listOf(0.5 to "Full moon", 0.0 to "New moon")) {
            val t = Ephemeris.nextMoonPhase(now, target)
            if (t - now > 2 * 86_400_000L) continue
            val day = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
            val at = maxOf(now + 60_000L, minOf(t, localTime(day, 18)))
            out += SkyEvent(
                id = "moon-${label.lowercase().replace(' ', '-')}-$day",
                notifyAt = at,
                channel = AlertChannel.MOON,
                title = "$label tonight",
                text = if (target == 0.5) "The Moon is full: bright enough to wash out faint stars, beautiful through binoculars."
                else "New moon: the darkest skies of the month for galaxies, nebulae and the Milky Way.",
            )
        }
        return out
    }

    /** Meteor showers peaking tonight or tomorrow night, at 20:00 local, with the Moon's interference. */
    fun meteorShowers(now: Long, observer: Observer): List<SkyEvent> {
        val out = ArrayList<SkyEvent>()
        val d0 = today(now)
        for (offset in 0..1) {
            val day = d0.plusDays(offset.toLong())
            for (s in MeteorShower.entries) {
                if (day.monthValue != s.peakMonth || day.dayOfMonth != s.peakDay) continue
                val at = localTime(day, 20)
                if (at < now) continue
                val moon = Ephemeris.position(Body.MOON, at, observer)
                val moonNote = when {
                    moon.illumination > 0.7 -> "A bright Moon (${(moon.illumination * 100).roundToInt()}% lit) will hide the fainter meteors."
                    moon.illumination < 0.3 -> "The Moon is only ${(moon.illumination * 100).roundToInt()}% lit: good conditions."
                    else -> "The Moon is ${(moon.illumination * 100).roundToInt()}% lit."
                }
                out += SkyEvent(
                    id = "meteor-${s.name}-${day.year}",
                    notifyAt = at,
                    channel = AlertChannel.METEORS,
                    title = "${s.displayName} peak tonight",
                    text = "Up to ${s.zhr} meteors an hour under dark skies, radiating from ${s.radiant} (debris of ${s.parent}). " +
                        "Best after midnight. $moonNote",
                )
            }
        }
        return out
    }

    /**
     * Close approaches (under 3°) between the Moon and the bright planets, or between two planets, that
     * happen while both are up in a dark sky within the next 36 hours. Announced half an hour before.
     */
    fun conjunctions(now: Long, observer: Observer): List<SkyEvent> {
        val bodies = listOf(Body.MOON, Body.VENUS, Body.JUPITER, Body.MARS, Body.SATURN, Body.MERCURY)
        data class Best(var sep: Double = 999.0, var time: Long = 0L, var alt: Double = 0.0, var az: Double = 0.0)
        val best = HashMap<Pair<Body, Body>, Best>()
        var t = now
        val end = now + 36 * 3600_000L
        while (t < end) {
            val sun = Ephemeris.position(Body.SUN, t, observer).horizontal.altitude
            if (sun < -6) {
                val pos = bodies.associateWith { Ephemeris.position(it, t, observer) }
                for (i in bodies.indices) for (j in i + 1 until bodies.size) {
                    val a = pos.getValue(bodies[i])
                    val b = pos.getValue(bodies[j])
                    if (a.horizontal.altitude < 8 || b.horizontal.altitude < 8) continue
                    val sep = angleBetween(a.direction, b.direction) * RAD
                    val key = bodies[i] to bodies[j]
                    val cur = best.getOrPut(key) { Best() }
                    if (sep < cur.sep) {
                        cur.sep = sep; cur.time = t; cur.alt = a.horizontal.altitude; cur.az = a.horizontal.azimuth
                    }
                }
            }
            t += 30 * 60_000L
        }
        return best.filter { it.value.sep < 3.0 }.map { (pair, b) ->
            val day = Instant.ofEpochMilli(b.time).atZone(zone).toLocalDate()
            SkyEvent(
                id = "conj-${pair.first.name}-${pair.second.name}-$day",
                notifyAt = maxOf(now + 60_000L, b.time - 30 * 60_000L),
                channel = AlertChannel.PLANETS,
                title = "${pair.first.displayName} and ${pair.second.displayName} meet",
                text = "Only ${"%.1f".format(b.sep)}° apart, ${b.alt.roundToInt()}° high in the ${Coordinates.compassPoint(b.az)}. " +
                    "They fit in one binocular view.",
            )
        }
    }

    /** "Clear tonight" at 17:00 when the forecast cloud cover after dark averages under 25%. */
    fun clearSky(now: Long, observer: Observer, hours: List<Pair<Long, Int>>): SkyEvent? {
        val day = today(now)
        val at = localTime(day, 17)
        if (at < now) return null
        val dusk = RiseSet.search(localTime(day, 12), 24 * 3600_000L, 10 * 60_000L, RiseSet.NAUTICAL_TWILIGHT, RiseSet.bodyAltitude(Body.SUN, observer))
        val start = dusk.set ?: return null
        val night = hours.filter { it.first in start..(start + 6 * 3600_000L) }
        if (night.isEmpty()) return null
        val cloud = night.map { it.second }.average()
        if (cloud >= 25) return null
        val moon = Ephemeris.position(Body.MOON, start + 2 * 3600_000L, observer)
        return SkyEvent(
            id = "clear-$day",
            notifyAt = at,
            channel = AlertChannel.CONDITIONS,
            title = "Clear skies tonight",
            text = "About ${cloud.roundToInt()}% cloud after dark. " +
                if (moon.illumination < 0.4 || moon.horizontal.altitude < 0) "A dark night: good for the Milky Way." else "The Moon is ${(moon.illumination * 100).roundToInt()}% lit.",
        )
    }

    /**
     * Oppositions of the outer planets (best of the year: closest, brightest, up all night) and greatest
     * elongations of Mercury and Venus (furthest from the Sun, easiest to see), within the next three days.
     */
    fun planetEvents(now: Long): List<SkyEvent> {
        val out = ArrayList<SkyEvent>()
        val step = 6 * 3600_000L
        val samples = 14
        for (b in listOf(Body.MERCURY, Body.VENUS, Body.MARS, Body.JUPITER, Body.SATURN, Body.URANUS, Body.NEPTUNE)) {
            val e = DoubleArray(samples) { Ephemeris.elongation(b, now + it * step) }
            for (i in 1 until samples - 1) {
                if (e[i] >= e[i - 1] && e[i] >= e[i + 1]) {
                    val t = now + i * step
                    val day = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
                    val inner = b == Body.MERCURY || b == Body.VENUS
                    if (inner) {
                        // Evening or morning: is the planet east of the Sun?
                        val bl = Ephemeris.geocentricEquatorialDate(b, t)
                        val sl = Ephemeris.geocentricEquatorialDate(Body.SUN, t)
                        val east = ((bl.lon - sl.lon + 2 * Math.PI) % (2 * Math.PI)) < Math.PI
                        out += SkyEvent(
                            "elong-${b.name}-$day", maxOf(now + 60_000L, localTime(day, if (east) 17 else 6)), AlertChannel.PLANETS,
                            "${b.displayName} at greatest elongation",
                            "${b.displayName} is ${e[i].roundToInt()}° from the Sun, as far as it gets: the best time to see it " +
                                (if (east) "low in the west after sunset." else "low in the east before sunrise."),
                        )
                    } else if (e[i] > 170) {
                        out += SkyEvent(
                            "opp-${b.name}-$day", maxOf(now + 60_000L, localTime(day, 19)), AlertChannel.PLANETS,
                            "${b.displayName} at opposition",
                            "${b.displayName} is opposite the Sun: closest and brightest of the year, rising at sunset and up all night.",
                        )
                    }
                }
            }
        }
        return out
    }

    /** Equatorward edge of the auroral oval (geographic latitude, degrees) for a planetary K index. */
    fun auroraEdge(kp: Double): Double = 66.5 - 2.0 * kp
}

package dev.vis.cosmos.data.alerts

import androidx.annotation.StringRes
import dev.vis.cosmos.R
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
import dev.vis.cosmos.ui.format.Fmt
import dev.vis.cosmos.ui.format.Str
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
enum class MeteorShower(
    @StringRes private val nameRes: Int,
    val peakMonth: Int,
    val peakDay: Int,
    val zhr: Int,
    @StringRes private val radiantRes: Int,
    /** The parent body's designation, the same in every language; [parentIsComet] picks "comet"/"asteroid". */
    private val parentName: String,
    private val parentIsComet: Boolean = true,
) {
    QUADRANTIDS(R.string.event_shower_quadrantids, 1, 3, 110, R.string.event_radiant_bootes, "2003 EH1", parentIsComet = false),
    LYRIDS(R.string.event_shower_lyrids, 4, 22, 18, R.string.event_radiant_lyra, "Thatcher"),
    ETA_AQUARIIDS(R.string.event_shower_eta_aquariids, 5, 6, 50, R.string.event_radiant_aquarius, "Halley"),
    SOUTHERN_DELTA_AQUARIIDS(R.string.event_shower_southern_delta_aquariids, 7, 30, 25, R.string.event_radiant_aquarius, "96P/Machholz"),
    PERSEIDS(R.string.event_shower_perseids, 8, 12, 100, R.string.event_radiant_perseus, "Swift–Tuttle"),
    DRACONIDS(R.string.event_shower_draconids, 10, 8, 10, R.string.event_radiant_draco, "Giacobini–Zinner"),
    ORIONIDS(R.string.event_shower_orionids, 10, 21, 20, R.string.event_radiant_orion, "Halley"),
    LEONIDS(R.string.event_shower_leonids, 11, 17, 15, R.string.event_radiant_leo, "Tempel–Tuttle"),
    GEMINIDS(R.string.event_shower_geminids, 12, 14, 150, R.string.event_radiant_gemini, "3200 Phaethon", parentIsComet = false),
    URSIDS(R.string.event_shower_ursids, 12, 22, 10, R.string.event_radiant_ursa_minor, "Tuttle");

    val displayName: String get() = Str.get(nameRes)
    val radiant: String get() = Str.get(radiantRes)
    val parent: String get() = Str.get(if (parentIsComet) R.string.event_parent_comet else R.string.event_parent_asteroid, parentName)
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
                25544 -> Str.or(R.string.event_iss_name, "The ISS")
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
                    title = Str.plural(R.plurals.event_pass_title, leadMinutes, name, leadMinutes),
                    text = Str.get(
                        R.string.event_pass_text,
                        Coordinates.compassPoint(p.riseAzimuth), p.maxElevation.roundToInt(),
                        Coordinates.compassPoint(p.setAzimuth), ((p.set - p.rise) / 60_000).coerceAtLeast(1).toInt(),
                    ),
                )
            }
        }
        return out
    }

    /** Full and new moons in the next two days, announced at 18:00 on the day. */
    fun moonPhases(now: Long): List<SkyEvent> {
        val out = ArrayList<SkyEvent>()
        for ((target, label) in listOf(0.5 to "full-moon", 0.0 to "new-moon")) {
            val t = Ephemeris.nextMoonPhase(now, target)
            if (t - now > 2 * 86_400_000L) continue
            val day = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
            val at = maxOf(now + 60_000L, minOf(t, localTime(day, 18)))
            out += SkyEvent(
                id = "moon-$label-$day",
                notifyAt = at,
                channel = AlertChannel.MOON,
                title = Str.get(if (target == 0.5) R.string.event_full_moon_title else R.string.event_new_moon_title),
                text = Str.get(if (target == 0.5) R.string.event_full_moon_text else R.string.event_new_moon_text),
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
                val lit = (moon.illumination * 100).roundToInt()
                val moonNote = when {
                    moon.illumination > 0.7 -> Str.get(R.string.event_meteor_moon_bright, lit)
                    moon.illumination < 0.3 -> Str.get(R.string.event_meteor_moon_dim, lit)
                    else -> Str.get(R.string.event_meteor_moon, lit)
                }
                out += SkyEvent(
                    id = "meteor-${s.name}-${day.year}",
                    notifyAt = at,
                    channel = AlertChannel.METEORS,
                    title = Str.get(R.string.event_meteor_title, s.displayName),
                    text = Str.get(R.string.event_meteor_text, s.zhr, s.radiant, s.parent, moonNote),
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
                title = Str.get(R.string.event_conj_title, pair.first.displayName, pair.second.displayName),
                text = Str.get(R.string.event_conj_text, Fmt.decimal(b.sep, 1), b.alt.roundToInt(), Coordinates.compassPoint(b.az)),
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
            title = Str.get(R.string.event_clear_title),
            text = if (moon.illumination < 0.4 || moon.horizontal.altitude < 0) Str.get(R.string.event_clear_text_dark, cloud.roundToInt())
            else Str.get(R.string.event_clear_text_moon, cloud.roundToInt(), (moon.illumination * 100).roundToInt()),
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
                            Str.get(R.string.event_elong_title, b.displayName),
                            Str.get(if (east) R.string.event_elong_text_evening else R.string.event_elong_text_morning, b.displayName, e[i].roundToInt()),
                        )
                    } else if (e[i] > 170) {
                        out += SkyEvent(
                            "opp-${b.name}-$day", maxOf(now + 60_000L, localTime(day, 19)), AlertChannel.PLANETS,
                            Str.get(R.string.event_opp_title, b.displayName),
                            Str.get(R.string.event_opp_text, b.displayName),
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

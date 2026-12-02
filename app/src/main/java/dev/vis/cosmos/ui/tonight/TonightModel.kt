package dev.vis.cosmos.ui.tonight

import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.PassPredictor
import dev.vis.cosmos.astro.RiseSet
import dev.vis.cosmos.astro.SatellitePass
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.satellites.SatCategory
import dev.vis.cosmos.data.satellites.Satellite
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

data class SunTimes(
    val sunset: Long?,
    val civilDusk: Long?,
    val nauticalDusk: Long?,
    val astroDusk: Long?,
    val astroDawn: Long?,
    val nauticalDawn: Long?,
    val civilDawn: Long?,
    val sunrise: Long?,
    /** Start and end of the dark window used for "tonight" (nautical dusk to dawn, or sunset to sunrise). */
    val darkStart: Long,
    val darkEnd: Long,
)

data class PlanetTonight(
    val body: Body,
    val bestTime: Long,
    val bestAltitude: Double,
    val bestAzimuth: Double,
    val magnitude: Double,
    val rise: Long?,
    val set: Long?,
    val nakedEye: Boolean,
)

data class PassTonight(val satellite: Satellite, val pass: SatellitePass)

data class DeepSkyTonight(val index: Int, val bestTime: Long, val bestAltitude: Double, val bestAzimuth: Double)

data class MoonTonight(
    val illumination: Double,
    val phase: Double,
    val phaseName: String,
    val rise: Long?,
    val set: Long?,
    val nextFull: Long,
    val nextNew: Long,
)

data class TonightReport(
    val computedFor: Long,
    val sun: SunTimes,
    val moon: MoonTonight,
    val planets: List<PlanetTonight>,
    val deepSky: List<DeepSkyTonight>,
    val photo: PhotoTimes,
)

/** Pure computations behind the Tonight screen. Slow enough to run on a background dispatcher. */
object Tonight {
    /** Local noon of the observing night that contains [now] (before 06:00 counts as the previous night). */
    private fun nightAnchor(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val z = Instant.ofEpochMilli(now).atZone(zone)
        val date = if (z.toLocalTime().isBefore(LocalTime.of(6, 0))) z.toLocalDate().minusDays(1) else z.toLocalDate()
        return date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    }

    fun report(now: Long, observer: Observer, catalog: SkyCatalog): TonightReport {
        val anchor = nightAnchor(now)
        val day = 24 * 3600_000L
        val sunAlt = RiseSet.bodyAltitude(Body.SUN, observer)
        fun crossing(threshold: Double) = RiseSet.search(anchor, day, 5 * 60_000L, threshold, sunAlt)
        val official = crossing(RiseSet.SUN_ALTITUDE)
        val civil = crossing(RiseSet.CIVIL_TWILIGHT)
        val nautical = crossing(RiseSet.NAUTICAL_TWILIGHT)
        val astro = crossing(RiseSet.ASTRONOMICAL_TWILIGHT)
        val darkStart = nautical.set ?: official.set ?: (anchor + 9 * 3600_000L)
        val darkEnd = nautical.rise ?: official.rise ?: (anchor + 18 * 3600_000L)
        val sun = SunTimes(official.set, civil.set, nautical.set, astro.set, astro.rise, nautical.rise, civil.rise, official.rise, darkStart, darkEnd)

        val moonPos = Ephemeris.position(Body.MOON, now, observer)
        val moonRs = RiseSet.forBody(Body.MOON, anchor, observer)
        val moon = MoonTonight(
            moonPos.illumination, moonPos.phase, Ephemeris.moonPhaseName(moonPos.phase), moonRs.rise, moonRs.set,
            Ephemeris.nextMoonPhase(now, 0.5), Ephemeris.nextMoonPhase(now, 0.0),
        )

        val planets = ArrayList<PlanetTonight>()
        for (b in listOf(Body.MERCURY, Body.VENUS, Body.MARS, Body.JUPITER, Body.SATURN, Body.URANUS, Body.NEPTUNE)) {
            var bestT = darkStart
            var bestAlt = -90.0
            var bestAz = 0.0
            var mag = 0.0
            // Include the twilight edges: Mercury and Venus are evening and morning objects.
            var t = (official.set ?: darkStart) + 20 * 60_000L
            val end = (official.rise ?: darkEnd) - 20 * 60_000L
            while (t <= end) {
                val p = Ephemeris.position(b, t, observer)
                val sunNow = Ephemeris.position(Body.SUN, t, observer).horizontal.altitude
                if (sunNow < -4 && p.horizontal.altitude > bestAlt) {
                    bestAlt = p.horizontal.altitude
                    bestT = t
                    bestAz = p.horizontal.azimuth
                    mag = p.magnitude
                }
                t += 15 * 60_000L
            }
            if (bestAlt > 5) {
                val rs = RiseSet.forBody(b, anchor, observer)
                planets += PlanetTonight(b, bestT, bestAlt, bestAz, mag, rs.rise, rs.set, mag < 6.0)
            }
        }
        planets.sortBy { it.magnitude }

        val dso = ArrayList<DeepSkyTonight>()
        catalog.deepSky.forEachIndexed { i, d ->
            if (!d.isMessier && d.name.isEmpty()) return@forEachIndexed
            if (d.magnitude > 8.0) return@forEachIndexed
            val alt = RiseSet.fixedAltitude(d.direction, observer)
            var bestT = darkStart
            var bestAlt = -90.0
            var t = darkStart
            while (t <= darkEnd) {
                val a = alt(t)
                if (a > bestAlt) {
                    bestAlt = a
                    bestT = t
                }
                t += 30 * 60_000L
            }
            if (bestAlt > 30) {
                val p = dev.vis.cosmos.astro.Coordinates.precession(dev.vis.cosmos.astro.AstroTime.centuriesTT(bestT))
                val enu = Coordinates.equatorialToEnu(dev.vis.cosmos.astro.AstroTime.lst(bestT, observer.lonRad), observer.latRad) * (p * d.direction)
                dso += DeepSkyTonight(i, bestT, bestAlt, Coordinates.enuToHorizontal(enu).azimuth)
            }
        }
        val topDso = dso.sortedBy { catalog.deepSky[it.index].magnitude }.take(8)
        return TonightReport(now, sun, moon, planets, topDso, PhotoPlanner.compute(anchor, observer))
    }

    /** Naked-eye passes of bright satellites and space stations over the next [hours]. */
    fun passes(now: Long, observer: Observer, satellites: List<Satellite>, hours: Int = 24): List<PassTonight> {
        val out = ArrayList<PassTonight>()
        for (s in satellites) {
            if (!(s.bright || s.category == SatCategory.STATION)) continue
            if (s.category == SatCategory.STATION && !(s.id == 25544 || s.id == 48274)) continue
            if (s.sgp4.deepSpace) continue
            for (p in PassPredictor.passes(s.sgp4, observer, now, hours, minElevation = 25.0, limit = 4)) {
                if (p.visible) out += PassTonight(s, p)
            }
        }
        return out.sortedBy { it.pass.rise }.take(12)
    }
}

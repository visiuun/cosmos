package dev.vis.cosmos.astro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Reference values from Meeus, Astronomical Algorithms (2nd ed.) and Vallado's SGP4 verification set. */
class EphemerisTest {
    private fun millisTT(jdTT: Double) = AstroTime.epochMillis(jdTT - 69.184 / 86400.0)

    private fun angleDiff(a: Double, b: Double): Double = abs(((a - b + 540.0) % 360.0) - 180.0)

    @Test
    fun sunMatchesMeeus25a() {
        val v = Ephemeris.geocentricEquatorialDate(Body.SUN, millisTT(2448908.5))
        assertTrue("ra ${v.lon * RAD}", angleDiff(v.lon * RAD, 198.38083) < 0.03)
        assertEquals(-7.78507, v.lat * RAD, 0.03)
        assertEquals(0.99766, v.length, 0.0005)
    }

    @Test
    fun venusMatchesMeeus33a() {
        val v = Ephemeris.geocentricEquatorialDate(Body.VENUS, millisTT(2448976.5))
        assertTrue("ra ${v.lon * RAD}", angleDiff(v.lon * RAD, 316.17291) < 0.05)
        assertEquals(-18.88801, v.lat * RAD, 0.05)
        assertEquals(0.910947, v.length, 0.001)
    }

    @Test
    fun moonMatchesMeeus47a() {
        val v = Ephemeris.moonGeocentricEquatorialDate(millisTT(2448724.5))
        assertTrue("ra ${v.lon * RAD}", angleDiff(v.lon * RAD, 134.688470) < 0.15)
        assertEquals(13.768368, v.lat * RAD, 0.15)
        assertEquals(368409.7, v.length, 500.0) // Schlyter: a few hundred km
    }

    @Test
    fun gmstMatchesMeeus12a() {
        // 1987 April 10, 0h UT: 13h10m46.3668s
        assertEquals(197.693195, AstroTime.gmstJd(2446895.5) * RAD, 1e-4)
    }

    @Test
    fun sgp4MatchesVallado00005() {
        val tle = Tle.parse(
            "TEME example",
            "1 00005U 58002B   00179.78495062  .00000023  00000-0  28098-4 0  4753",
            "2 00005  34.2682 348.7242 1859667 331.7664  19.3264 10.82419157413667",
        )!!
        val sat = Sgp4(tle)
        val out = DoubleArray(6)
        assertTrue(sat.propagate(0.0, out))
        assertEquals(7022.46529266, out[0], 1e-3)
        assertEquals(-1400.08296755, out[1], 1e-3)
        assertEquals(0.03995155, out[2], 1e-3)
        assertEquals(1.893841015, out[3], 1e-6)
        assertEquals(6.405893759, out[4], 1e-6)
        assertEquals(4.534807250, out[5], 1e-6)
        assertTrue(sat.propagate(360.0, out))
        assertEquals(-7154.03120202, out[0], 1e-2)
        assertEquals(-3783.17682504, out[1], 1e-2)
        assertEquals(-3536.19412294, out[2], 1e-2)
    }

    @Test
    fun issStaysInLowEarthOrbit() {
        val tle = Tle.parse(
            "ISS (ZARYA)",
            "1 25544U 98067A   26335.50000000  .00016717  00000+0  30200-3 0  9990",
            "2 25544  51.6400 200.0000 0004000  90.0000 270.0000 15.50000000 10000",
        )!!
        val sat = Sgp4(tle)
        val out = DoubleArray(6)
        for (minute in 0..1440 step 10) {
            assertTrue(sat.propagate(minute.toDouble(), out))
            val r = Vec3(out[0], out[1], out[2]).length - 6378.0
            assertTrue("altitude $r", r in 380.0..460.0)
        }
    }

    @Test
    fun tleEpochParses() {
        val tle = Tle.parse(
            "X",
            "1 00005U 58002B   00179.78495062  .00000023  00000-0  28098-4 0  4753",
            "2 00005  34.2682 348.7242 1859667 331.7664  19.3264 10.82419157413667",
        )!!
        // 2000 June 27, 18:50:19.73 UTC
        assertEquals(2451723.28495062, tle.epochJd, 1e-7)
        assertEquals(0.28098e-4, tle.bstar, 1e-12)
    }

    @Test
    fun sunriseInLisbonIsPlausible() {
        val lisbon = Observer(38.72, -9.14)
        val start = AstroTime.epochMillis(2461195.5) // 2026-06-21 00:00 UTC
        val rs = RiseSet.forBody(Body.SUN, start, lisbon)
        val riseHourUtc = (rs.rise!! - start) / 3600_000.0
        val setHourUtc = (rs.set!! - start) / 3600_000.0
        assertEquals(5.2, riseHourUtc, 0.15) // 06:12 local (UTC+1)
        assertEquals(20.1, setHourUtc, 0.15) // 21:05 local
    }
}

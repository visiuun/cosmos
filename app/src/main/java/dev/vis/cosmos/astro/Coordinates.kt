package dev.vis.cosmos.astro

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** A place on Earth. Latitude and longitude in degrees (east positive), height in metres. */
data class Observer(val latitude: Double, val longitude: Double, val heightM: Double = 0.0) {
    val latRad: Double get() = latitude * DEG
    val lonRad: Double get() = longitude * DEG
}

/** Altitude above the horizon and azimuth from true north through east, both in degrees. */
data class Horizontal(val altitude: Double, val azimuth: Double)

object Coordinates {
    /** Mean obliquity of the ecliptic at J2000, radians. */
    val OBLIQUITY_J2000 = 23.4392911 * DEG

    fun obliquity(centuriesTT: Double): Double =
        (23.439291111 - 0.013004167 * centuriesTT - 1.6389e-7 * centuriesTT * centuriesTT) * DEG

    val ECLIPTIC_TO_EQUATORIAL_J2000: Mat3 = Mat3.rotX(OBLIQUITY_J2000)

    /**
     * Precession from the J2000 mean equator and equinox to the mean equator and equinox of date
     * (IAU 1976 angles ζ, z, θ). v_date = P · v_J2000.
     */
    fun precession(centuriesTT: Double): Mat3 {
        val t = centuriesTT
        val asec = DEG / 3600.0
        val zeta = (2306.2181 * t + 0.30188 * t * t + 0.017998 * t * t * t) * asec
        val z = (2306.2181 * t + 1.09468 * t * t + 0.018203 * t * t * t) * asec
        val theta = (2004.3109 * t - 0.42665 * t * t - 0.041833 * t * t * t) * asec
        val cz = cos(zeta)
        val sz = sin(zeta)
        val cZ = cos(z)
        val sZ = sin(z)
        val ct = cos(theta)
        val st = sin(theta)
        return Mat3(
            doubleArrayOf(
                cz * cZ * ct - sz * sZ, -sz * cZ * ct - cz * sZ, -st * cZ,
                cz * sZ * ct + sz * cZ, -sz * sZ * ct + cz * cZ, -st * sZ,
                cz * st, -sz * st, ct,
            )
        )
    }

    /**
     * Rotation from the equatorial frame of date to the local East-North-Up frame for a local sidereal
     * time [lst] and geodetic latitude [lat] (radians).
     */
    fun equatorialToEnu(lst: Double, lat: Double): Mat3 {
        val sl = sin(lst)
        val cl = cos(lst)
        val sp = sin(lat)
        val cp = cos(lat)
        return Mat3(
            doubleArrayOf(
                -sl, cl, 0.0,
                -sp * cl, -sp * sl, cp,
                cp * cl, cp * sl, sp,
            )
        )
    }

    /** Rotation from Earth-fixed coordinates to the local ENU frame at a geodetic latitude and longitude. */
    fun ecefToEnu(lat: Double, lon: Double): Mat3 = equatorialToEnu(lon, lat)

    /** Altitude and azimuth (degrees) of an ENU direction, without refraction. */
    fun enuToHorizontal(v: Vec3): Horizontal {
        val l = v.length
        val alt = asin((v.z / l).coerceIn(-1.0, 1.0)) * RAD
        val az = norm360(atan2(v.x, v.y) * RAD)
        return Horizontal(alt, az)
    }

    fun horizontalToEnu(h: Horizontal): Vec3 {
        val alt = h.altitude * DEG
        val az = h.azimuth * DEG
        return Vec3(cos(alt) * sin(az), cos(alt) * cos(az), sin(alt))
    }

    /** Atmospheric refraction in degrees for a true altitude in degrees (Sæmundsson), standard conditions. */
    fun refraction(trueAltitude: Double): Double {
        if (trueAltitude < -2.0) return 0.0
        val h = trueAltitude.coerceAtLeast(-1.9)
        return 1.02 / tan((h + 10.3 / (h + 5.11)) * DEG) / 60.0
    }

    /** J2000 equatorial → galactic rotation (Hipparcos definition). */
    val EQUATORIAL_TO_GALACTIC: Mat3 = Mat3(
        doubleArrayOf(
            -0.0548755604, -0.8734370902, -0.4838350155,
            0.4941094279, -0.4448296300, 0.7469822445,
            -0.8676661490, -0.1980763734, 0.4559837762,
        )
    )

    /** Observer position in kilometres, Earth-fixed (WGS84). */
    fun observerEcef(o: Observer): Vec3 {
        val a = 6378.137
        val f = 1.0 / 298.257223563
        val e2 = f * (2 - f)
        val lat = o.latRad
        val lon = o.lonRad
        val sLat = sin(lat)
        val n = a / sqrt(1 - e2 * sLat * sLat)
        val h = o.heightM / 1000.0
        return Vec3((n + h) * cos(lat) * cos(lon), (n + h) * cos(lat) * sin(lon), (n * (1 - e2) + h) * sLat)
    }

    /** Earth-fixed (km) → geodetic latitude, longitude (degrees) and height (km), iterated (WGS84). */
    fun ecefToGeodetic(p: Vec3): Triple<Double, Double, Double> {
        val a = 6378.137
        val f = 1.0 / 298.257223563
        val e2 = f * (2 - f)
        val lon = atan2(p.y, p.x)
        val rxy = sqrt(p.x * p.x + p.y * p.y)
        var lat = atan2(p.z, rxy * (1 - e2))
        var h = 0.0
        repeat(5) {
            val s = sin(lat)
            val n = a / sqrt(1 - e2 * s * s)
            h = rxy / cos(lat) - n
            lat = atan2(p.z, rxy * (1 - e2 * n / (n + h)))
        }
        var lonDeg = lon * RAD
        if (lonDeg > 180) lonDeg -= 360
        return Triple(lat * RAD, lonDeg, h)
    }

    /** Compass point name for an azimuth in degrees ("N", "NE", ...). */
    fun compassPoint(azimuth: Double): String {
        val points = dev.vis.cosmos.ui.format.Str.array(dev.vis.cosmos.R.array.compass_points)
            ?: arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        return points[((norm360(azimuth) + 11.25) / 22.5).toInt() % 16]
    }
}

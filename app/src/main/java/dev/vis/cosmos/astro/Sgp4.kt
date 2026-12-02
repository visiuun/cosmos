package dev.vis.cosmos.astro

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A two-line element set. Angles in radians, mean motion in radians per minute (Kozai). */
class Tle(
    val name: String,
    val catalogNumber: Int,
    val intlDesignator: String,
    /** Epoch as a Julian day (UTC). */
    val epochJd: Double,
    val bstar: Double,
    val inclination: Double,
    val raan: Double,
    val eccentricity: Double,
    val argPerigee: Double,
    val meanAnomaly: Double,
    val meanMotion: Double,
    val line1: String,
    val line2: String,
) {
    val epochMillis: Long get() = AstroTime.epochMillis(epochJd)

    /** Orbital period in minutes. */
    val periodMinutes: Double get() = TWO_PI / meanMotion

    companion object {
        /** Parses a TLE; returns null for malformed input rather than throwing. */
        fun parse(name: String, line1: String, line2: String): Tle? = runCatching {
            if (line1.length < 69 || line2.length < 69 || line1[0] != '1' || line2[0] != '2') return null
            val catalog = line1.substring(2, 7).trim().toInt()
            val intl = line1.substring(9, 17).trim()
            val epochYear = line1.substring(18, 20).trim().toInt()
            val epochDay = line1.substring(20, 32).trim().toDouble()
            val year = if (epochYear < 57) 2000 + epochYear else 1900 + epochYear
            val bstar = parseExp(line1.substring(53, 61))
            val inc = line2.substring(8, 16).trim().toDouble() * DEG
            val raan = line2.substring(17, 25).trim().toDouble() * DEG
            val ecc = ("0." + line2.substring(26, 33).trim()).toDouble()
            val argp = line2.substring(34, 42).trim().toDouble() * DEG
            val ma = line2.substring(43, 51).trim().toDouble() * DEG
            val mm = line2.substring(52, 63).trim().toDouble() * TWO_PI / 1440.0
            if (mm <= 0.0) return null
            Tle(name.trim(), catalog, intl, julianDayOfYear(year) + epochDay - 1.0, bstar, inc, raan, ecc, argp, ma, mm, line1, line2)
        }.getOrNull()

        private fun parseExp(field: String): Double {
            val s = field.trim()
            if (s.isEmpty()) return 0.0
            val sign = if (s[0] == '-') -1.0 else 1.0
            val body = s.trimStart('+', '-')
            val expIdx = body.indexOfAny(charArrayOf('-', '+'), 1)
            if (expIdx < 0) return sign * ("0.$body").toDouble()
            val mantissa = ("0." + body.substring(0, expIdx)).toDouble()
            val exponent = body.substring(expIdx).toInt()
            return sign * mantissa * 10.0.pow(exponent)
        }

        private fun julianDayOfYear(year: Int): Double {
            // Julian day of January 1, 0h UTC.
            val y = year - 1
            val a = floor(y / 100.0)
            val b = 2 - a + floor(a / 4.0)
            return floor(365.25 * (y + 4716)) + floor(30.6001 * 14) + 1 + b - 1524.5
        }

        /** Parses a whole file of 3-line (name + 2 lines) or 2-line sets. */
        fun parseAll(text: String): List<Tle> {
            val lines = text.lineSequence().map { it.trimEnd() }.filter { it.isNotEmpty() }.toList()
            val out = ArrayList<Tle>(lines.size / 3 + 1)
            var i = 0
            while (i < lines.size) {
                if (lines[i].startsWith("1 ") && i + 1 < lines.size && lines[i + 1].startsWith("2 ")) {
                    parse(lines[i].substring(2, 7).trim(), lines[i], lines[i + 1])?.let(out::add)
                    i += 2
                } else if (i + 2 < lines.size && lines[i + 1].startsWith("1 ") && lines[i + 2].startsWith("2 ")) {
                    parse(lines[i], lines[i + 1], lines[i + 2])?.let(out::add)
                    i += 3
                } else {
                    i++
                }
            }
            return out
        }
    }
}

/**
 * SGP4 orbit propagator (Hoots & Roehrich, as revised by Vallado et al. 2006), WGS72 constants.
 *
 * Near-Earth orbits (period < 225 min) use the full SGP4 model. Deep-space orbits (GPS, geostationary,
 * Molniya) use the same secular and short-period terms without the lunar-solar and resonance terms of
 * SDP4: positions stay within a few tens of kilometres for days around the element epoch, which is far
 * below what a phone screen or a sky view can show.
 *
 * Outputs are in the TEME frame, kilometres and kilometres per second. One instance per satellite,
 * created once; [propagate] allocates nothing.
 */
class Sgp4(val tle: Tle) {
    private companion object {
        const val MU = 398600.8
        const val RE = 6378.135
        val XKE = 60.0 / sqrt(RE * RE * RE / MU)
        const val J2 = 0.001082616
        const val J3 = -0.00000253881
        const val J4 = -0.00000165597
        const val J3OJ2 = J3 / J2
        const val X2O3 = 2.0 / 3.0
        val VKMPERSEC = RE * XKE / 60.0
    }

    val deepSpace: Boolean
    var valid: Boolean = true
        private set

    private val ecco = tle.eccentricity
    private val inclo = tle.inclination
    private val nodeo = tle.raan
    private val argpo = tle.argPerigee
    private val mo = tle.meanAnomaly
    private val bstar = tle.bstar

    private var isimp = 0
    private var aycof = 0.0
    private var con41 = 0.0
    private var cc1 = 0.0
    private var cc4 = 0.0
    private var cc5 = 0.0
    private var d2 = 0.0
    private var d3 = 0.0
    private var d4 = 0.0
    private var delmo = 0.0
    private var eta = 0.0
    private var argpdot = 0.0
    private var omgcof = 0.0
    private var sinmao = 0.0
    private var t2cof = 0.0
    private var t3cof = 0.0
    private var t4cof = 0.0
    private var t5cof = 0.0
    private var x1mth2 = 0.0
    private var x7thm1 = 0.0
    private var mdot = 0.0
    private var nodedot = 0.0
    private var xlcof = 0.0
    private var xmcof = 0.0
    private var nodecf = 0.0
    private var noUnkozai = 0.0
    private var cosio = 0.0
    private var sinio = 0.0

    init {
        val ss = 78.0 / RE + 1.0
        val qzms2t = ((120.0 - 78.0) / RE).pow(4)
        val no = tle.meanMotion

        val eccsq = ecco * ecco
        val omeosq = 1.0 - eccsq
        val rteosq = sqrt(omeosq)
        cosio = cos(inclo)
        val cosio2 = cosio * cosio
        val ak = (XKE / no).pow(X2O3)
        val d1 = 0.75 * J2 * (3.0 * cosio2 - 1.0) / (rteosq * omeosq)
        var del = d1 / (ak * ak)
        val adel = ak * (1.0 - del * del - del * (1.0 / 3.0 + 134.0 * del * del / 81.0))
        del = d1 / (adel * adel)
        noUnkozai = no / (1.0 + del)
        val ao = (XKE / noUnkozai).pow(X2O3)
        sinio = sin(inclo)
        val po = ao * omeosq
        val con42 = 1.0 - 5.0 * cosio2
        con41 = -con42 - cosio2 - cosio2
        val posq = po * po
        val rp = ao * (1.0 - ecco)

        deepSpace = TWO_PI / noUnkozai >= 225.0
        isimp = if (rp < 220.0 / RE + 1.0 || deepSpace) 1 else 0

        var sfour = ss
        var qzms24 = qzms2t
        val perige = (rp - 1.0) * RE
        if (perige < 156.0) {
            sfour = perige - 78.0
            if (perige < 98.0) sfour = 20.0
            qzms24 = ((120.0 - sfour) / RE).pow(4)
            sfour = sfour / RE + 1.0
        }
        val pinvsq = 1.0 / posq
        val tsi = 1.0 / (ao - sfour)
        eta = ao * ecco * tsi
        val etasq = eta * eta
        val eeta = ecco * eta
        val psisq = abs(1.0 - etasq)
        val coef = qzms24 * tsi.pow(4)
        val coef1 = coef / psisq.pow(3.5)
        val cc2 = coef1 * noUnkozai * (ao * (1.0 + 1.5 * etasq + eeta * (4.0 + etasq)) +
            0.375 * J2 * tsi / psisq * con41 * (8.0 + 3.0 * etasq * (8.0 + etasq)))
        cc1 = bstar * cc2
        var cc3 = 0.0
        if (ecco > 1.0e-4) cc3 = -2.0 * coef * tsi * J3OJ2 * noUnkozai * sinio / ecco
        x1mth2 = 1.0 - cosio2
        cc4 = 2.0 * noUnkozai * coef1 * ao * omeosq * (eta * (2.0 + 0.5 * etasq) + ecco * (0.5 + 2.0 * etasq) -
            J2 * tsi / (ao * psisq) * (-3.0 * con41 * (1.0 - 2.0 * eeta + etasq * (1.5 - 0.5 * eeta)) +
                0.75 * x1mth2 * (2.0 * etasq - eeta * (1.0 + etasq)) * cos(2.0 * argpo)))
        cc5 = 2.0 * coef1 * ao * omeosq * (1.0 + 2.75 * (etasq + eeta) + eeta * etasq)
        val cosio4 = cosio2 * cosio2
        val temp1 = 1.5 * J2 * pinvsq * noUnkozai
        val temp2 = 0.5 * temp1 * J2 * pinvsq
        val temp3 = -0.46875 * J4 * pinvsq * pinvsq * noUnkozai
        mdot = noUnkozai + 0.5 * temp1 * rteosq * con41 + 0.0625 * temp2 * rteosq * (13.0 - 78.0 * cosio2 + 137.0 * cosio4)
        argpdot = -0.5 * temp1 * con42 + 0.0625 * temp2 * (7.0 - 114.0 * cosio2 + 395.0 * cosio4) +
            temp3 * (3.0 - 36.0 * cosio2 + 49.0 * cosio4)
        val xhdot1 = -temp1 * cosio
        nodedot = xhdot1 + (0.5 * temp2 * (4.0 - 19.0 * cosio2) + 2.0 * temp3 * (3.0 - 7.0 * cosio2)) * cosio
        omgcof = bstar * cc3 * cos(argpo)
        xmcof = if (ecco > 1.0e-4) -X2O3 * coef * bstar / eeta else 0.0
        nodecf = 3.5 * omeosq * xhdot1 * cc1
        t2cof = 1.5 * cc1
        xlcof = if (abs(cosio + 1.0) > 1.5e-12) {
            -0.25 * J3OJ2 * sinio * (3.0 + 5.0 * cosio) / (1.0 + cosio)
        } else {
            -0.25 * J3OJ2 * sinio * (3.0 + 5.0 * cosio) / 1.5e-12
        }
        aycof = -0.5 * J3OJ2 * sinio
        val delmotemp = 1.0 + eta * cos(mo)
        delmo = delmotemp * delmotemp * delmotemp
        sinmao = sin(mo)
        x7thm1 = 7.0 * cosio2 - 1.0
        if (isimp != 1) {
            val cc1sq = cc1 * cc1
            d2 = 4.0 * ao * tsi * cc1sq
            val temp = d2 * tsi * cc1 / 3.0
            d3 = (17.0 * ao + sfour) * temp
            d4 = 0.5 * temp * ao * tsi * (221.0 * ao + 31.0 * sfour) * cc1
            t3cof = d2 + 2.0 * cc1sq
            t4cof = 0.25 * (3.0 * d3 + cc1 * (12.0 * d2 + 10.0 * cc1sq))
            t5cof = 0.2 * (3.0 * d4 + 12.0 * cc1 * d3 + 6.0 * d2 * d2 + 15.0 * cc1sq * (2.0 * d2 + cc1sq))
        }
    }

    /**
     * Position and velocity [tsince] minutes after the element epoch, written to [out] as
     * x, y, z (km), vx, vy, vz (km/s) in TEME. Returns false if the orbit has decayed or the model
     * broke down; [out] is then left unchanged.
     */
    fun propagate(tsince: Double, out: DoubleArray): Boolean {
        val t = tsince
        val xmdf = mo + mdot * t
        val argpdf = argpo + argpdot * t
        val nodedf = nodeo + nodedot * t
        var argpm = argpdf
        var mm = xmdf
        val t2 = t * t
        var nodem = nodedf + nodecf * t2
        var tempa = 1.0 - cc1 * t
        var tempe = bstar * cc4 * t
        var templ = t2cof * t2
        if (isimp != 1) {
            val delomg = omgcof * t
            val delmtemp = 1.0 + eta * cos(xmdf)
            val delm = xmcof * (delmtemp * delmtemp * delmtemp - delmo)
            val temp = delomg + delm
            mm = xmdf + temp
            argpm = argpdf - temp
            val t3 = t2 * t
            val t4 = t3 * t
            tempa = tempa - d2 * t2 - d3 * t3 - d4 * t4
            tempe += bstar * cc5 * (sin(mm) - sinmao)
            templ = templ + t3cof * t3 + t4 * (t4cof + t * t5cof)
        }
        val nm0 = noUnkozai
        var em = ecco
        val inclm = inclo
        if (nm0 <= 0.0) return fail()
        val am = (XKE / nm0).pow(X2O3) * tempa * tempa
        val nm = XKE / am.pow(1.5)
        em -= tempe
        if (em >= 1.0 || em < -0.001) return fail()
        if (em < 1.0e-6) em = 1.0e-6
        mm += noUnkozai * templ
        var xlm = mm + argpm + nodem
        nodem = norm2Pi(nodem)
        argpm = norm2Pi(argpm)
        xlm = norm2Pi(xlm)
        mm = norm2Pi(xlm - argpm - nodem)

        val sinip = sin(inclm)
        val cosip = cos(inclm)
        val axnl = em * cos(argpm)
        var temp = 1.0 / (am * (1.0 - em * em))
        val aynl = em * sin(argpm) + temp * aycof
        val xl = mm + argpm + nodem + temp * xlcof * axnl

        val u = norm2Pi(xl - nodem)
        var eo1 = u
        var tem5 = 9999.9
        var ktr = 1
        var sineo1 = 0.0
        var coseo1 = 0.0
        while (abs(tem5) >= 1.0e-12 && ktr <= 10) {
            sineo1 = sin(eo1)
            coseo1 = cos(eo1)
            tem5 = 1.0 - coseo1 * axnl - sineo1 * aynl
            tem5 = (u - aynl * coseo1 + axnl * sineo1 - eo1) / tem5
            if (abs(tem5) >= 0.95) tem5 = if (tem5 > 0.0) 0.95 else -0.95
            eo1 += tem5
            ktr++
        }
        val ecose = axnl * coseo1 + aynl * sineo1
        val esine = axnl * sineo1 - aynl * coseo1
        val el2 = axnl * axnl + aynl * aynl
        val pl = am * (1.0 - el2)
        if (pl < 0.0) return fail()
        val rl = am * (1.0 - ecose)
        val rdotl = sqrt(am) * esine / rl
        val rvdotl = sqrt(pl) / rl
        val betal = sqrt(1.0 - el2)
        temp = esine / (1.0 + betal)
        val sinu = am / rl * (sineo1 - aynl - axnl * temp)
        val cosu = am / rl * (coseo1 - axnl + aynl * temp)
        var su = atan2(sinu, cosu)
        val sin2u = (cosu + cosu) * sinu
        val cos2u = 1.0 - 2.0 * sinu * sinu
        temp = 1.0 / pl
        val temp1 = 0.5 * J2 * temp
        val temp2 = temp1 * temp

        val mrt = rl * (1.0 - 1.5 * temp2 * betal * con41) + 0.5 * temp1 * x1mth2 * cos2u
        su -= 0.25 * temp2 * x7thm1 * sin2u
        val xnode = nodem + 1.5 * temp2 * cosip * sin2u
        val xinc = inclm + 1.5 * temp2 * cosip * sinip * cos2u
        val mvt = rdotl - nm * temp1 * x1mth2 * sin2u / XKE
        val rvdot = rvdotl + nm * temp1 * (x1mth2 * cos2u + 1.5 * con41) / XKE

        val sinsu = sin(su)
        val cossu = cos(su)
        val snod = sin(xnode)
        val cnod = cos(xnode)
        val sini = sin(xinc)
        val cosi = cos(xinc)
        val xmx = -snod * cosi
        val xmy = cnod * cosi
        val ux = xmx * sinsu + cnod * cossu
        val uy = xmy * sinsu + snod * cossu
        val uz = sini * sinsu
        val vx = xmx * cossu - cnod * sinsu
        val vy = xmy * cossu - snod * sinsu
        val vz = sini * cossu

        if (mrt < 1.0) return fail()
        out[0] = mrt * ux * RE
        out[1] = mrt * uy * RE
        out[2] = mrt * uz * RE
        out[3] = (mvt * ux + rvdot * vx) * VKMPERSEC
        out[4] = (mvt * uy + rvdot * vy) * VKMPERSEC
        out[5] = (mvt * uz + rvdot * vz) * VKMPERSEC
        return true
    }

    /** Propagates to a wall-clock instant. */
    fun propagateAt(epochMillis: Long, out: DoubleArray): Boolean =
        propagate((AstroTime.julianDay(epochMillis) - tle.epochJd) * 1440.0, out)

    private fun fail(): Boolean {
        valid = false
        return false
    }
}

/** Where a satellite is relative to an observer and the ground. */
data class SatelliteLook(
    val horizontal: Horizontal,
    val rangeKm: Double,
    val latitude: Double,
    val longitude: Double,
    val altitudeKm: Double,
    val speedKmS: Double,
    val sunlit: Boolean,
)

object SatelliteMath {
    const val EARTH_RADIUS_KM = 6378.137

    /** TEME position (km) → Earth-fixed, rotating by GMST (polar motion neglected). */
    fun temeToEcef(teme: Vec3, gmst: Double): Vec3 = Mat3.rotZ(-gmst) * teme

    /**
     * True when a satellite at TEME position [r] (km) is in sunlight, given the unit vector [sunDir]
     * toward the Sun (equatorial of date ≈ TEME). Cylindrical shadow model.
     */
    fun isSunlit(r: Vec3, sunDir: Vec3): Boolean {
        val d = r dot sunDir
        if (d > 0) return true
        val perp = r - sunDir * d
        return perp.length > EARTH_RADIUS_KM
    }

    fun look(sat: Sgp4, epochMillis: Long, observer: Observer, sunDir: Vec3, buf: DoubleArray = DoubleArray(6)): SatelliteLook? {
        if (!sat.propagateAt(epochMillis, buf)) return null
        val r = Vec3(buf[0], buf[1], buf[2])
        val v = Vec3(buf[3], buf[4], buf[5])
        val gmst = AstroTime.gmst(epochMillis)
        val ecef = temeToEcef(r, gmst)
        val obs = Coordinates.observerEcef(observer)
        val enu = Coordinates.ecefToEnu(observer.latRad, observer.lonRad) * (ecef - obs)
        val h = Coordinates.enuToHorizontal(enu)
        val (lat, lon, alt) = Coordinates.ecefToGeodetic(ecef)
        return SatelliteLook(h, enu.length, lat, lon, alt, v.length, isSunlit(r, sunDir))
    }
}

/** One pass of a satellite over an observer. */
data class SatellitePass(
    val rise: Long,
    val peak: Long,
    val set: Long,
    val maxElevation: Double,
    val riseAzimuth: Double,
    val peakAzimuth: Double,
    val setAzimuth: Double,
    /** Sunlit while the observer's sky is dark: the pass can be seen with the naked eye. */
    val visible: Boolean,
)

object PassPredictor {
    /**
     * Passes of [sat] above [minElevation] degrees in the [hours] after [start]. Samples every 30 s,
     * refines rise and set to a second.
     */
    fun passes(sat: Sgp4, observer: Observer, start: Long, hours: Int = 24, minElevation: Double = 10.0, limit: Int = 8): List<SatellitePass> {
        val buf = DoubleArray(6)
        val obs = Coordinates.observerEcef(observer)
        val toEnu = Coordinates.ecefToEnu(observer.latRad, observer.lonRad)
        fun el(t: Long): Double {
            if (!sat.propagateAt(t, buf)) return -90.0
            val ecef = SatelliteMath.temeToEcef(Vec3(buf[0], buf[1], buf[2]), AstroTime.gmst(t))
            return Coordinates.enuToHorizontal(toEnu * (ecef - obs)).altitude
        }
        fun az(t: Long): Double {
            sat.propagateAt(t, buf)
            val ecef = SatelliteMath.temeToEcef(Vec3(buf[0], buf[1], buf[2]), AstroTime.gmst(t))
            return Coordinates.enuToHorizontal(toEnu * (ecef - obs)).azimuth
        }
        fun refine(a: Long, b: Long, rising: Boolean): Long {
            var lo = a
            var hi = b
            while (hi - lo > 1000) {
                val mid = (lo + hi) / 2
                val up = el(mid) > 0
                if (up == rising) hi = mid else lo = mid
            }
            return hi
        }
        val step = if (sat.deepSpace) 300_000L else 30_000L
        val end = start + hours * 3600_000L
        val out = ArrayList<SatellitePass>()
        var t = start
        var prevEl = el(t)
        var riseT: Long? = if (prevEl > 0) start else null
        while (t < end && out.size < limit && sat.valid) {
            val next = t + step
            val e = el(next)
            if (prevEl <= 0 && e > 0) riseT = refine(t, next, rising = true)
            val risen = riseT
            if (prevEl > 0 && e <= 0 && risen != null) {
                val setT = refine(t, next, rising = false)
                // Peak by golden-section search.
                var a: Long = risen
                var b: Long = setT
                repeat(40) {
                    val m1 = a + (b - a) / 3
                    val m2 = b - (b - a) / 3
                    if (el(m1) < el(m2)) a = m1 else b = m2
                }
                val peak = (a + b) / 2
                val maxEl = el(peak)
                if (maxEl >= minElevation) {
                    out += SatellitePass(risen, peak, setT, maxEl, az(risen), az(peak), az(setT), isVisible(sat, observer, risen, setT))
                }
                riseT = null
            }
            prevEl = e
            t = next
        }
        return out
    }

    private fun isVisible(sat: Sgp4, observer: Observer, rise: Long, set: Long): Boolean {
        val buf = DoubleArray(6)
        var t = rise
        while (t <= set) {
            val sun = Ephemeris.position(Body.SUN, t, observer)
            if (sun.horizontal.altitude < -6.0 && sat.propagateAt(t, buf)) {
                val sunDir = Ephemeris.geocentricEquatorialDate(Body.SUN, t).normalized()
                if (SatelliteMath.isSunlit(Vec3(buf[0], buf[1], buf[2]), sunDir)) return true
            }
            t += 30_000L
        }
        return false
    }
}

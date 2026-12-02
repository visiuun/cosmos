package dev.vis.cosmos.astro

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

const val DEG = PI / 180.0
const val RAD = 180.0 / PI
const val TWO_PI = 2.0 * PI

/** Wraps an angle in radians into 0 until 2π. */
fun norm2Pi(a: Double): Double {
    val r = a % TWO_PI
    return if (r < 0) r + TWO_PI else r
}

/** Wraps an angle in degrees into 0 until 360. */
fun norm360(a: Double): Double {
    val r = a % 360.0
    return if (r < 0) r + 360.0 else r
}

/** Immutable 3-vector of doubles. Used off the hot paths; hot loops use primitive arrays. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length: Double get() = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val l = length
        return if (l == 0.0) this else Vec3(x / l, y / l, z / l)
    }

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)

        /** Unit vector from spherical angles (radians): x toward lon 0, z toward lat +90°. */
        fun fromSpherical(lon: Double, lat: Double): Vec3 {
            val c = cos(lat)
            return Vec3(c * cos(lon), c * sin(lon), sin(lat))
        }
    }
}

/** Longitude (0..2π) of a vector, for example its right ascension. */
val Vec3.lon: Double get() = norm2Pi(atan2(y, x))

/** Latitude (−π/2..π/2) of a vector, for example its declination. */
val Vec3.lat: Double get() = asin((z / length).coerceIn(-1.0, 1.0))

/** Angle between two vectors in radians. */
fun angleBetween(a: Vec3, b: Vec3): Double = atan2((a cross b).length, a dot b)

/** Row-major 3×3 matrix. */
class Mat3(val m: DoubleArray) {
    init {
        require(m.size == 9)
    }

    operator fun times(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    operator fun times(o: Mat3): Mat3 {
        val r = DoubleArray(9)
        for (i in 0..2) for (j in 0..2) {
            r[i * 3 + j] = m[i * 3] * o.m[j] + m[i * 3 + 1] * o.m[3 + j] + m[i * 3 + 2] * o.m[6 + j]
        }
        return Mat3(r)
    }

    fun transposed() = Mat3(doubleArrayOf(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]))

    /** Column-major float array for GL uniforms. */
    fun toGl(out: FloatArray = FloatArray(9)): FloatArray {
        for (i in 0..2) for (j in 0..2) out[j * 3 + i] = m[i * 3 + j].toFloat()
        return out
    }

    companion object {
        val IDENTITY = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        /** Active rotation about x by [a] radians. */
        fun rotX(a: Double): Mat3 {
            val c = cos(a)
            val s = sin(a)
            return Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, c, -s, 0.0, s, c))
        }

        fun rotY(a: Double): Mat3 {
            val c = cos(a)
            val s = sin(a)
            return Mat3(doubleArrayOf(c, 0.0, s, 0.0, 1.0, 0.0, -s, 0.0, c))
        }

        fun rotZ(a: Double): Mat3 {
            val c = cos(a)
            val s = sin(a)
            return Mat3(doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0))
        }

        /** Rows are the given vectors. */
        fun rows(a: Vec3, b: Vec3, c: Vec3) = Mat3(doubleArrayOf(a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z))
    }
}

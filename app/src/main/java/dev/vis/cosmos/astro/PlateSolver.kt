package dev.vis.cosmos.astro

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A star found in a camera frame: pixel position (image coordinates, y down) and integrated brightness. */
data class DetectedStar(val x: Float, val y: Float, val flux: Float)

/** Pinhole camera: image size in pixels and focal length in pixels; the principal point is the centre. */
data class CameraModel(val width: Int, val height: Int, val focalPx: Double) {
    val cx: Double get() = width / 2.0
    val cy: Double get() = height / 2.0

    /** Projects a direction given in camera coordinates (x right, y up, z back). Null if behind the camera. */
    fun project(c: Vec3): DoubleArray? {
        if (c.z >= -1e-6) return null
        return doubleArrayOf(cx + focalPx * (c.x / -c.z), cy - focalPx * (c.y / -c.z))
    }

    /** Direction (camera coordinates) of an image pixel. */
    fun unproject(x: Double, y: Double): Vec3 = Vec3((x - cx) / focalPx, -(y - cy) / focalPx, -1.0).normalized()
}

/** A catalog star as a candidate for matching: its direction in the world frame and magnitude. */
data class CatalogStar(val world: Vec3, val magnitude: Float, val index: Int)

data class PlateSolution(
    /** World→camera rotation (rows: camera right, up, back in world coordinates). */
    val rotation: Mat3,
    /** Pairs of (detected index, catalog index) that agree with the solution. */
    val matches: List<Pair<Int, Int>>,
    /** RMS residual of the matched stars, in pixels. */
    val rmsPx: Double,
)

/**
 * Star detection and sensor-assisted plate solving for StarSense.
 *
 * The phone's orientation sensors give a first guess of where the camera points, typically good to a few
 * degrees. The solver finds the bright stars in the frame, then searches small rotations around that guess
 * for the one that lines the catalog up with what the camera actually sees (a Hough-style vote over roll
 * and image offset), and finally refines it by Gauss-Newton on the matched pairs. The result is accurate to
 * a fraction of a degree, independent of compass errors.
 */
object PlateSolver {
    /**
     * Finds point-like bright spots in an 8-bit luminance image. [stride] is the row stride in bytes.
     * Returns at most [maxStars], brightest first.
     */
    fun detect(lum: ByteArray, width: Int, height: Int, stride: Int, maxStars: Int = 40): List<DetectedStar> {
        // Background level and noise from a sparse sample.
        var n = 0
        var sum = 0.0
        var sum2 = 0.0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val v = (lum[y * stride + x].toInt() and 0xFF).toDouble()
                sum += v; sum2 += v * v; n++
                x += 7
            }
            y += 7
        }
        val mean = sum / n
        val sd = sqrt((sum2 / n - mean * mean).coerceAtLeast(1.0))
        // A night sky is dark and flat; a bright frame (daylight, a lamp) cannot be solved.
        if (mean > 110) return emptyList()
        val threshold = (mean + maxOf(5 * sd, 22.0)).coerceAtMost(250.0)
        val r = 3
        val out = ArrayList<DetectedStar>()
        for (yy in r + 1 until height - r - 1) {
            val row = yy * stride
            var xx = r + 1
            while (xx < width - r - 1) {
                val v = lum[row + xx].toInt() and 0xFF
                if (v >= threshold) {
                    var isMax = true
                    loop@ for (dy in -r..r) for (dx in -r..r) {
                        if (dx == 0 && dy == 0) continue
                        val w = lum[(yy + dy) * stride + xx + dx].toInt() and 0xFF
                        if (w > v || (w == v && (dy < 0 || (dy == 0 && dx < 0)))) {
                            isMax = false; break@loop
                        }
                    }
                    if (isMax) {
                        // Intensity-weighted centroid in a 5×5 box, background subtracted.
                        var fx = 0.0
                        var fy = 0.0
                        var f = 0.0
                        var bright = 0
                        for (dy in -2..2) for (dx in -2..2) {
                            val w = (lum[(yy + dy) * stride + xx + dx].toInt() and 0xFF) - mean
                            if (w > 0) {
                                fx += w * (xx + dx); fy += w * (yy + dy); f += w
                                if (w > (threshold - mean) * 0.6) bright++
                            }
                        }
                        // Stars are compact: reject extended blobs (lit clouds, the Moon, buildings).
                        if (f > 0 && bright <= 14) out += DetectedStar((fx / f).toFloat(), (fy / f).toFloat(), f.toFloat())
                    }
                }
                xx++
            }
        }
        return out.sortedByDescending { it.flux }.take(maxStars)
    }

    private fun rotationVector(ax: Double, ay: Double, az: Double): Mat3 = Mat3.rotZ(az) * Mat3.rotY(ay) * Mat3.rotX(ax)

    /**
     * Solves the camera rotation. [prior] is the world→camera rotation from the sensors; [candidates] the
     * catalog stars near the field (brightest first). Returns null when fewer than [minMatches] agree.
     */
    fun solve(
        detected: List<DetectedStar>,
        candidates: List<CatalogStar>,
        prior: Mat3,
        camera: CameraModel,
        maxRollDeg: Int = 12,
        binPx: Double = 6.0,
        minMatches: Int = 5,
    ): PlateSolution? {
        if (detected.size < minMatches) return null
        val det = detected.take(30)
        // Project candidates with the prior; keep those that land on or near the frame.
        val margin = camera.width * 0.35
        val proj = ArrayList<Pair<Int, DoubleArray>>()
        for ((ci, c) in candidates.withIndex()) {
            val p = camera.project(prior * c.world) ?: continue
            if (p[0] < -margin || p[0] > camera.width + margin || p[1] < -margin || p[1] > camera.height + margin) continue
            proj += ci to p
            if (proj.size >= 90) break
        }
        if (proj.size < minMatches) return null

        // Vote over roll and image translation.
        var bestVotes = 0
        var bestRoll = 0.0
        var bestDx = 0.0
        var bestDy = 0.0
        val votes = HashMap<Long, Int>()
        for (rollDeg in -maxRollDeg..maxRollDeg) {
            votes.clear()
            val a = rollDeg * DEG
            val ca = cos(a)
            val sa = sin(a)
            for (d in det) {
                val ux = d.x - camera.cx
                val uy = d.y - camera.cy
                val rx = camera.cx + ux * ca - uy * sa
                val ry = camera.cy + ux * sa + uy * ca
                for ((_, p) in proj) {
                    val bx = ((p[0] - rx) / binPx).roundToInt()
                    val by = ((p[1] - ry) / binPx).roundToInt()
                    val key = (bx.toLong() shl 32) or (by.toLong() and 0xffffffffL)
                    val v = (votes[key] ?: 0) + 1
                    votes[key] = v
                    if (v > bestVotes) {
                        bestVotes = v
                        bestRoll = a
                        bestDx = bx * binPx
                        bestDy = by * binPx
                    }
                }
            }
        }
        if (bestVotes < minMatches) return null

        // Correspondences under the voted transform.
        fun matchesFor(tx: (DetectedStar) -> DoubleArray, tol: Double): List<Pair<Int, Int>> {
            val used = HashSet<Int>()
            val out = ArrayList<Pair<Int, Int>>()
            for ((di, d) in det.withIndex()) {
                val q = tx(d)
                var best = -1
                var bestD = tol
                for ((ci, p) in proj) {
                    val dd = kotlin.math.hypot(p[0] - q[0], p[1] - q[1])
                    if (dd < bestD && ci !in used) {
                        bestD = dd; best = ci
                    }
                }
                if (best >= 0) {
                    used += best; out += di to best
                }
            }
            return out
        }
        val ca = cos(bestRoll)
        val sa = sin(bestRoll)
        var matches = matchesFor({ d ->
            val ux = d.x - camera.cx
            val uy = d.y - camera.cy
            doubleArrayOf(camera.cx + ux * ca - uy * sa + bestDx, camera.cy + ux * sa + uy * ca + bestDy)
        }, binPx * 1.6)
        if (matches.size < minMatches) return null

        // Gauss-Newton on a small camera-frame rotation, correspondences fixed.
        var rot = prior
        repeat(2) { pass ->
            var params = doubleArrayOf(0.0, 0.0, 0.0)
            fun residuals(pr: DoubleArray): DoubleArray? {
                val r = rotationVector(pr[0], pr[1], pr[2]) * rot
                val out = DoubleArray(matches.size * 2)
                for ((k, m) in matches.withIndex()) {
                    val p = camera.project(r * candidates[m.second].world) ?: return null
                    out[k * 2] = p[0] - det[m.first].x
                    out[k * 2 + 1] = p[1] - det[m.first].y
                }
                return out
            }
            repeat(8) {
                val r0 = residuals(params) ?: return@repeat
                val h = 1e-5
                val jac = Array(3) { j ->
                    val p2 = params.copyOf().also { it[j] += h }
                    val r1 = residuals(p2) ?: r0
                    DoubleArray(r0.size) { (r1[it] - r0[it]) / h }
                }
                // Normal equations (3×3).
                val a = Array(3) { DoubleArray(3) }
                val b = DoubleArray(3)
                for (i in 0..2) {
                    for (j in 0..2) for (k in r0.indices) a[i][j] += jac[i][k] * jac[j][k]
                    for (k in r0.indices) b[i] -= jac[i][k] * r0[k]
                }
                val delta = solve3(a, b) ?: return@repeat
                for (i in 0..2) params[i] += delta[i]
                if (abs(delta[0]) + abs(delta[1]) + abs(delta[2]) < 1e-7) return@repeat
            }
            rot = rotationVector(params[0], params[1], params[2]) * rot
            if (pass == 0) {
                // Re-match tightly with the refined rotation, which may add stars the vote missed.
                val refined = ArrayList<Pair<Int, Int>>()
                val used = HashSet<Int>()
                for ((di, d) in det.withIndex()) {
                    var best = -1
                    var bestD = 4.0
                    for ((ci, c) in candidates.withIndex()) {
                        if (ci in used) continue
                        val p = camera.project(rot * c.world) ?: continue
                        val dd = kotlin.math.hypot(p[0] - d.x, p[1] - d.y)
                        if (dd < bestD) {
                            bestD = dd; best = ci
                        }
                    }
                    if (best >= 0) {
                        used += best; refined += di to best
                    }
                }
                if (refined.size >= minMatches) matches = refined
            }
        }
        var ss = 0.0
        for (m in matches) {
            val p = camera.project(rot * candidates[m.second].world) ?: continue
            ss += (p[0] - det[m.first].x).let { it * it } + (p[1] - det[m.first].y).let { it * it }
        }
        val rms = sqrt(ss / matches.size)
        if (rms > 6.0) return null
        return PlateSolution(rot, matches, rms)
    }

    private fun solve3(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val det = a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) -
            a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0]) +
            a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0])
        if (abs(det) < 1e-18) return null
        fun replaced(col: Int): Double {
            val m = Array(3) { i -> DoubleArray(3) { j -> if (j == col) b[i] else a[i][j] } }
            return m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) -
                m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
                m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0])
        }
        return doubleArrayOf(replaced(0) / det, replaced(1) / det, replaced(2) / det)
    }
}

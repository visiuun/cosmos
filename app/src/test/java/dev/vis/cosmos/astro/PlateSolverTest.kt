package dev.vis.cosmos.astro

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.acos
import kotlin.random.Random

class PlateSolverTest {
    /** A field of random "stars" on the sphere, brightest first. */
    private fun field(seed: Int, count: Int = 4000): List<CatalogStar> {
        val r = Random(seed)
        return List(count) { i ->
            val z = r.nextDouble(-1.0, 1.0)
            val a = r.nextDouble(0.0, TWO_PI)
            val s = kotlin.math.sqrt(1 - z * z)
            CatalogStar(Vec3(s * kotlin.math.cos(a), s * kotlin.math.sin(a), z), (i / 600f), i)
        }
    }

    private fun lookRotation(az: Double, alt: Double, roll: Double): Mat3 {
        val f = Coordinates.horizontalToEnu(Horizontal(alt, az))
        val right = (f cross Vec3(0.0, 0.0, 1.0)).normalized()
        val up = (right cross f).normalized()
        return Mat3.rotZ(roll * DEG) * Mat3.rows(right, up, -f)
    }

    private fun angleDeg(a: Mat3, b: Mat3): Double {
        val r = a * b.transposed()
        val tr = r.m[0] + r.m[4] + r.m[8]
        return acos(((tr - 1) / 2).coerceIn(-1.0, 1.0)) * RAD
    }

    @Test
    fun recoversTruePointingFromAnOffSensorGuess() {
        val stars = field(1)
        val cam = CameraModel(640, 480, 640 / 2 / kotlin.math.tan(30 * DEG))
        val truth = lookRotation(130.0, 45.0, 4.0)
        // Detected stars: where the truth projects them, with centroid noise, plus a couple of false spots.
        val rnd = Random(7)
        val detected = stars.mapNotNull { s ->
            cam.project(truth * s.world)?.takeIf { it[0] in 0.0..640.0 && it[1] in 0.0..480.0 }
                ?.let { DetectedStar((it[0] + rnd.nextDouble(-0.7, 0.7)).toFloat(), (it[1] + rnd.nextDouble(-0.7, 0.7)).toFloat(), 100f - s.magnitude * 10) }
        }.take(25) + listOf(DetectedStar(100f, 100f, 50f), DetectedStar(500f, 400f, 40f))
        // The sensors are wrong by a few degrees in every axis.
        val prior = Mat3.rotZ(-5 * DEG) * Mat3.rotX(3 * DEG) * Mat3.rotY(-4 * DEG) * truth
        assertTrue(angleDeg(prior, truth) > 5)
        val near = stars.filter { kotlin.math.acos((-(prior * it.world).z).coerceIn(-1.0, 1.0)) < 50 * DEG }
        val sol = PlateSolver.solve(detected.sortedByDescending { it.flux }, near, prior, cam)
        assertNotNull(sol)
        val err = angleDeg(sol!!.rotation, truth)
        assertTrue("error $err°, ${sol.matches.size} matches", err < 0.1)
        assertTrue(sol.matches.size >= 10)
    }

    @Test
    fun detectsCompactStarsAndIgnoresNoise() {
        val w = 160
        val h = 120
        val img = ByteArray(w * h) { 12 }
        val rnd = Random(3)
        for (i in img.indices) img[i] = (12 + rnd.nextInt(6)).toByte()
        fun star(x: Int, y: Int, peak: Int) {
            for (dy in -2..2) for (dx in -2..2) {
                val v = (peak * kotlin.math.exp(-(dx * dx + dy * dy) / 1.5)).toInt() + 12
                img[(y + dy) * w + x + dx] = v.coerceAtMost(255).toByte()
            }
        }
        star(40, 30, 200); star(100, 80, 150); star(130, 20, 90)
        val found = PlateSolver.detect(img, w, h, w)
        assertTrue("found ${found.size}", found.size == 3)
        assertTrue(kotlin.math.abs(found[0].x - 40) < 0.5 && kotlin.math.abs(found[0].y - 30) < 0.5)
    }
}

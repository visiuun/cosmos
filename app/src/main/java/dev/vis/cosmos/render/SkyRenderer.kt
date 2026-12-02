package dev.vis.cosmos.render

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.os.SystemClock
import dev.vis.cosmos.astro.AstroTime
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.DEG
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Horizontal
import dev.vis.cosmos.astro.Mat3
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.data.SimClock
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.satellites.SatelliteTracker
import dev.vis.cosmos.data.sensors.OrientationProvider
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * The sky: atmosphere and Milky Way, grids, constellation lines, deep-sky markers, ~10,000 stars,
 * every tracked satellite, the planets, the Moon at its true phase, and the Sun with a lens flare.
 *
 * World frame: East-North-Up at the observer. The camera sits at the origin and only rotates.
 */
class SkyRenderer(
    private val context: Context,
    private val controller: SkyController,
    private val clock: SimClock,
    private val catalog: SkyCatalog,
    private val orientation: OrientationProvider,
    private val satellites: SatelliteTracker,
    private val density: Float,
) : GLSurfaceView.Renderer {
    private lateinit var quad: QuadMesh
    private lateinit var stars: StarField
    private lateinit var skyShader: Shader
    private lateinit var dsoShader: Shader
    private lateinit var billboards: Billboards
    private lateinit var flare: LensFlare
    private lateinit var satPoints: SatellitePoints
    private lateinit var constellationLines: LineBatch
    private lateinit var altAzGrid: LineBatch
    private lateinit var horizonLine: LineBatch
    private lateinit var eqGrid: LineBatch
    private lateinit var eclipticLine: LineBatch
    private var milkyTex = 0
    private var moonTex = 0
    private var dsoVbo = 0
    private var dsoCount = 0

    private var width = 1
    private var height = 1
    private val startTime = SystemClock.elapsedRealtime()
    private val rot = DoubleArray(9)
    private val viewport = FloatArray(2)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        quad = QuadMesh()
        LineBatch.init()
        stars = StarField(catalog)
        skyShader = Shader(Shaders.SCREEN_VS, Shaders.SKY_FS)
        dsoShader = Shader(Shaders.DSO_VS, Shaders.DSO_FS)
        billboards = Billboards(quad)
        flare = LensFlare(quad)
        satPoints = SatellitePoints()
        milkyTex = Gl.texture(context, "textures/milky_way.jpg")
        moonTex = Gl.texture(context, "textures/moon.jpg")

        // Constellation figures, J2000.
        val segs = ArrayList<Float>()
        for (c in catalog.constellations) {
            var i = 0
            while (i + 1 < c.segments.size) {
                val a = c.segments[i]
                val b = c.segments[i + 1]
                for (j in 0..2) segs += catalog.starDirs[a * 3 + j]
                for (j in 0..2) segs += catalog.starDirs[b * 3 + j]
                i += 2
            }
        }
        constellationLines = LineBatch.build(segs.toFloatArray())
        altAzGrid = LineBatch.build(sphereGrid(15, 15))
        horizonLine = LineBatch.build(circle { a -> floatArrayOf(cos(a).toFloat(), sin(a).toFloat(), 0f) })
        eqGrid = LineBatch.build(sphereGrid(15, 15))
        val eps = Coordinates.OBLIQUITY_J2000
        eclipticLine = LineBatch.build(circle { a ->
            floatArrayOf(cos(a).toFloat(), (sin(a) * cos(eps)).toFloat(), (sin(a) * sin(eps)).toFloat())
        })

        // Deep-sky markers: direction, kind, magnitude.
        val dso = catalog.deepSky
        val data = FloatArray(dso.size * 5)
        dso.forEachIndexed { i, d ->
            data[i * 5] = d.direction.x.toFloat()
            data[i * 5 + 1] = d.direction.y.toFloat()
            data[i * 5 + 2] = d.direction.z.toFloat()
            data[i * 5 + 3] = when {
                d.type.startsWith("Galaxy") -> 0f
                d.type == "Open cluster" || d.type == "Star cloud" -> 1f
                d.type == "Globular cluster" -> 4f
                d.type == "Planetary nebula" -> 2f
                else -> 3f
            }
            data[i * 5 + 4] = d.magnitude.toFloat()
        }
        dsoVbo = Gl.arrayBuffer(data)
        dsoCount = dso.size

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(1, w)
        height = max(1, h)
        GLES30.glViewport(0, 0, width, height)
        viewport[0] = width.toFloat()
        viewport[1] = height.toFloat()
    }

    private fun circle(f: (Double) -> FloatArray): FloatArray {
        val n = 240
        val out = FloatArray(n * 6)
        for (i in 0 until n) {
            val a = f(2 * PI * i / n)
            val b = f(2 * PI * (i + 1) / n)
            System.arraycopy(a, 0, out, i * 6, 3)
            System.arraycopy(b, 0, out, i * 6 + 3, 3)
        }
        return out
    }

    /** Parallels every [latStep]° and meridians every [lonStep]° on a unit sphere (z = pole). */
    private fun sphereGrid(latStep: Int, lonStep: Int): FloatArray {
        val segs = ArrayList<Float>()
        fun p(lon: Double, lat: Double) = floatArrayOf((cos(lat) * cos(lon)).toFloat(), (cos(lat) * sin(lon)).toFloat(), sin(lat).toFloat())
        var lat = -90 + latStep
        while (lat < 90) {
            if (lat != 0) {
                for (i in 0 until 180) {
                    segs += p(2 * PI * i / 180, lat * DEG).toList()
                    segs += p(2 * PI * (i + 1) / 180, lat * DEG).toList()
                }
            }
            lat += latStep
        }
        var lon = 0
        while (lon < 360) {
            for (i in 0 until 60) {
                val a = -PI / 2 + PI * i / 60
                val b = -PI / 2 + PI * (i + 1) / 60
                if (abs(a) > 88 * DEG && abs(b) > 88 * DEG) continue
                segs += p(lon * DEG, a).toList()
                segs += p(lon * DEG, b).toList()
            }
            lon += lonStep
        }
        return segs.toFloatArray()
    }

    /** World→camera rotation (row-major) for the current mode. */
    private fun cameraRotation(): DoubleArray? {
        val useSensor = (controller.mode == SkyViewMode.SENSOR || controller.arCamera) && orientation.hasOrientation
        if (useSensor && orientation.rotation(rot)) {
            // Screen axes expressed in device coordinates, for the current display rotation.
            val (rx, ry, ux, uy) = when (controller.displayRotation) {
                1 -> listOf(0.0, 1.0, -1.0, 0.0)
                2 -> listOf(-1.0, 0.0, 0.0, -1.0)
                3 -> listOf(0.0, -1.0, 1.0, 0.0)
                else -> listOf(1.0, 0.0, 0.0, 1.0)
            }
            val right = Vec3(rot[0] * rx + rot[1] * ry, rot[3] * rx + rot[4] * ry, rot[6] * rx + rot[7] * ry)
            val up = Vec3(rot[0] * ux + rot[1] * uy, rot[3] * ux + rot[4] * uy, rot[6] * ux + rot[7] * uy)
            val back = Vec3(rot[2], rot[5], rot[8])
            return doubleArrayOf(right.x, right.y, right.z, up.x, up.y, up.z, back.x, back.y, back.z)
        }
        val f = Coordinates.horizontalToEnu(Horizontal(controller.touchAltitude, controller.touchAzimuth))
        var right = f cross Vec3(0.0, 0.0, 1.0)
        right = if (right.length < 1e-6) Vec3(1.0, 0.0, 0.0) else right.normalized()
        val up = (right cross f).normalized()
        return doubleArrayOf(right.x, right.y, right.z, up.x, up.y, up.z, -f.x, -f.y, -f.z)
    }

    override fun onDrawFrame(gl: GL10?) {
        val t = clock.now()
        val observer = controller.observer
        val layers = controller.layers
        val ar = controller.arCamera
        val night = controller.nightVision
        val aspect = width.toFloat() / height

        // ---- astronomy for this instant
        val centuries = AstroTime.centuriesTT(t)
        val lst = AstroTime.lst(t, observer.lonRad)
        val eqToEnu = Coordinates.equatorialToEnu(lst, observer.latRad)
        val j2000ToWorld = eqToEnu * Coordinates.precession(centuries)
        val j2000Gl = j2000ToWorld.toGl()
        val gmst = AstroTime.gmst(t)
        val temeToEnu = Coordinates.ecefToEnu(observer.latRad, observer.lonRad) * Mat3.rotZ(-gmst)
        val obsEnu = Coordinates.ecefToEnu(observer.latRad, observer.lonRad) * Coordinates.observerEcef(observer)

        val placed = ArrayList<PlacedBody>(Body.SKY.size)
        for (b in Body.SKY) {
            val p = Ephemeris.position(b, t, observer)
            placed += PlacedBody(p, Coordinates.horizontalToEnu(p.horizontal))
        }
        val sun = placed.first { it.position.body == Body.SUN }
        val sunAlt = sun.position.horizontal.altitude

        // ---- camera
        val camRot = cameraRotation() ?: return
        val fov = controller.effectiveFov.toFloat()
        val view = CameraFrame.rotationView(camRot)
        val proj = CameraFrame.perspective(fov, aspect, 0.01f, 10f)
        val frame = CameraFrame(view, proj, width, height, fov, t)
        val vp = frame.viewProj

        // ---- sky brightness
        val realistic = layers.realisticSky && !ar
        val dayAmount = if (realistic) smooth(-7.0, 6.0, sunAlt).toFloat() else 0f
        val twilight = if (realistic) (smooth(-18.0, -4.0, sunAlt) * (1 - smooth(3.0, 14.0, sunAlt))).toFloat() else 0f
        val zoomBonus = (2.2 * log10(60.0 / fov)).coerceIn(-0.5, 3.5)
        var magLimit = (layers.magnitudeLimit + zoomBonus).toFloat()
        if (realistic) magLimit = min(magLimit.toDouble(), mix(magLimit.toDouble(), -1.2, smooth(-16.0, -1.0, sunAlt))).toFloat()
        val starBrightness = if (realistic) (1f - 0.75f * dayAmount) else 1f
        val pointScale = density / 1.9f * (60f / fov).pow(0.15f)

        // ---- draw
        GLES30.glColorMask(true, true, true, true)
        GLES30.glClearColor(0f, 0f, 0f, if (ar) 0f else 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glColorMask(true, !night, !night, true)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Sky dome.
        skyShader.use()
        val camToWorld = Mat3(camRot).transposed().toGl()
        skyShader.mat3("uCamToWorld", camToWorld)
        val tanY = CameraFrame.tanHalf(fov)
        skyShader.set2("uTan", tanY * aspect, tanY)
        skyShader.set3("uSun", sun.world.x.toFloat(), sun.world.y.toFloat(), sun.world.z.toFloat())
        skyShader.set1("uDay", dayAmount)
        skyShader.set1("uTwilight", twilight)
        skyShader.texture("uMilky", 0, milkyTex)
        val worldToGal = (Coordinates.EQUATORIAL_TO_GALACTIC * j2000ToWorld.transposed()).toGl()
        skyShader.mat3("uWorldToGal", worldToGal)
        skyShader.set1("uMilkyAmt", if (layers.milkyWay && !ar) (0.7f * (1f - dayAmount)) else 0f)
        // Hide what is below the horizon only with an opaque ground; otherwise it is dimmed by a second ground pass.
        val cull = layers.horizon && !ar && !layers.seeBelow
        skyShader.set1("uGround", if (layers.horizon) (if (ar) 0.32f else 0.97f) else 0f)
        skyShader.set1("uAr", if (ar) 1f else 0f)
        val g = 0.25f + 0.75f * dayAmount
        skyShader.set3("uGroundColor", 0.045f * g * 4f, 0.055f * g * 4f, 0.05f * g * 4f)
        skyShader.set1("uSpace", 0f)
        quad.draw(skyShader)

        val identity = Mat3.IDENTITY.toGl()
        val lineA = if (ar) 1f else 0.85f
        if (layers.altAzGrid) altAzGrid.draw(vp, identity, viewport, 1.2f * density / 2.5f, 0xFF7FA6D9.toInt(), 0.22f * lineA, refract = false, horizon = false)
        if (layers.equatorialGrid) eqGrid.draw(vp, j2000Gl, viewport, 1.2f * density / 2.5f, 0xFF6FD3DC.toInt(), 0.22f * lineA, horizon = cull)
        if (layers.ecliptic) eclipticLine.draw(vp, j2000Gl, viewport, 1.6f * density / 2.5f, 0xFFFFC34D.toInt(), 0.5f * lineA, horizon = cull)
        if (layers.horizon) horizonLine.draw(vp, identity, viewport, 2f * density / 2.5f, 0xFF9FC3FF.toInt(), 0.55f, horizon = false)
        if (layers.constellationLines) {
            constellationLines.draw(
                vp, j2000Gl, viewport, 1.5f * density / 2.5f, 0xFF8FB4FF.toInt(), (if (ar) 0.75f else 0.5f) * (1f - 0.6f * dayAmount),
                gap = 6f * density / 2.5f, refract = true, horizon = cull,
            )
        }

        // Deep-sky markers.
        if (layers.deepSky && fov < 100) {
            dsoShader.use()
            dsoShader.mat4("uViewProj", vp)
            dsoShader.mat3("uModel", j2000Gl)
            dsoShader.set1("uMagLimit", (if (fov < 30) 10f else if (fov < 60) 7.5f else 5.5f) - dayAmount * 6f)
            val size = 16f * density / 2.5f
            dsoShader.set1("uSize", size)
            dsoShader.set1("uRefract", 1f)
            dsoShader.set3("uColor", 0.95f, 0.7f, 1f)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, dsoVbo)
            val aDir = dsoShader.a("aDir")
            val aKind = dsoShader.a("aKind")
            val aMag = dsoShader.a("aMag")
            for (l in intArrayOf(aDir, aKind, aMag)) GLES30.glEnableVertexAttribArray(l)
            GLES30.glVertexAttribPointer(aDir, 3, GLES30.GL_FLOAT, false, 20, 0)
            GLES30.glVertexAttribPointer(aKind, 1, GLES30.GL_FLOAT, false, 20, 12)
            GLES30.glVertexAttribPointer(aMag, 1, GLES30.GL_FLOAT, false, 20, 16)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, dsoCount)
            for (l in intArrayOf(aDir, aKind, aMag)) GLES30.glDisableVertexAttribArray(l)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        }

        // Stars (additive).
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        val elapsed = (SystemClock.elapsedRealtime() - startTime) / 1000f
        stars.draw(vp, j2000Gl, magLimit, pointScale, refract = true, horizon = cull, time = elapsed, twinkle = if (ar) 0f else 0.5f, brightness = starBrightness)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Satellites.
        if (layers.satellites) {
            val snap = satellites.snapshot
            satPoints.upload(snap)
            if (snap != null) {
                val dt = ((t - snap.time) / 1000.0).toFloat()
                satPoints.draw(
                    vp, temeToEnu.toGl(), floatArrayOf(obsEnu.x.toFloat(), obsEnu.y.toFloat(), obsEnu.z.toFloat()), 1f, dt,
                    layers.satelliteMask, dirMode = true, pointSize = 4.2f * density / 2.5f, horizon = cull,
                    brightOnly = layers.brightSatellitesOnly, refract = true, nightVision = night,
                )
            }
        }

        // Planets, Moon, Sun.
        val camRotM = Mat3(camRot)
        val sunView = camRotM * sun.world
        val lightView = floatArrayOf(sunView.x.toFloat(), sunView.y.toFloat(), sunView.z.toFloat())
        val northWorld = j2000ToWorld * Vec3(0.0, 0.0, 1.0)
        val pxPerDeg = height / fov
        if (layers.planets) {
            for (pb in placed) {
                val b = pb.position.body
                if (b == Body.SUN) continue
                val w = pb.world
                val below = w.z < -0.01 && cull
                if (below) continue
                val angRadiusPx = (pb.position.angularDiameter / 2 * pxPerDeg).toFloat()
                if (b == Body.MOON) {
                    val r = max(angRadiusPx, 7f * density / 2.5f)
                    billboards.drawGlow(vp, viewport, w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), r * 3.2f, 0xFFDDE6FF.toInt(), 0.35f * (1f - 0.7f * dayAmount), core = 0f)
                    billboards.drawDisc(vp, viewport, w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), r, moonTex, b.color, lightView, bodyFrame(camRotM, northWorld), 0.02f, 1f)
                } else {
                    val mag = pb.position.magnitude
                    val rel = (magLimit - mag).coerceAtLeast(0.0)
                    val dotPx = (density / 2.5f * (4.5f + 1.6f * rel.pow(0.85).toFloat())).coerceAtMost(32f)
                    val r = max(angRadiusPx, dotPx * 0.6f)
                    billboards.drawGlow(vp, viewport, w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), dotPx * 2.8f, b.color, 1.3f * starBrightness)
                    billboards.drawDisc(vp, viewport, w.x.toFloat(), w.y.toFloat(), w.z.toFloat(), r, 0, b.color, lightView, bodyFrame(camRotM, northWorld), 0.06f, 1f)
                }
            }
        }
        val sw = sun.world
        val sunVisible = !(cull && sw.z < -0.02)
        if (sunVisible) {
            val r = max((sun.position.angularDiameter / 2 * pxPerDeg).toFloat(), 9f * density / 2.5f)
            billboards.drawGlow(vp, viewport, sw.x.toFloat(), sw.y.toFloat(), sw.z.toFloat(), r * 9f, 0xFFFFD27A.toInt(), 0.85f)
            billboards.drawDisc(vp, viewport, sw.x.toFloat(), sw.y.toFloat(), sw.z.toFloat(), r, 0, 0xFFFFF4DA.toInt(), lightView, bodyFrame(camRotM, northWorld), 0f, 1f, selfLit = true)
        }

        // Translucent ground over everything below the horizon, so it reads as underground.
        if (layers.horizon && !ar && layers.seeBelow) {
            skyShader.use()
            skyShader.set1("uAr", 1f)
            skyShader.set1("uGround", 0.6f)
            quad.draw(skyShader)
        }

        // Lens flare when the Sun is in or near the frame.
        val sp = FloatArray(3)
        if (sunVisible && frame.project(sw.x.toFloat(), sw.y.toFloat(), sw.z.toFloat(), sp)) {
            val nx = sp[0] / width * 2f - 1f
            val ny = 1f - sp[1] / height * 2f
            val off = max(abs(nx), abs(ny))
            val onScreen = 1f - smooth(1.0, 1.6, off.toDouble()).toFloat()
            val horizonFade = if (layers.horizon && !ar) smooth(-1.0, 2.0, sunAlt).toFloat() else 1f
            flare.draw(nx, ny, aspect, 0.85f * onScreen * horizonFade)
        }

        GLES30.glColorMask(true, true, true, true)

        val f = Vec3(-camRot[6], -camRot[7], -camRot[8])
        val up = Vec3(camRot[3], camRot[4], camRot[5])
        controller.scene = SkyScene(
            frame, j2000ToWorld.m, temeToEnu.m, doubleArrayOf(obsEnu.x, obsEnu.y, obsEnu.z), placed, sunAlt,
            observer, t, magLimit, f, up,
        )
    }

    /** Texture frame for a billboarded body: sub-viewer point at the centre, celestial north up. */
    private fun bodyFrame(camRot: Mat3, northWorld: Vec3): FloatArray {
        val n = camRot * northWorld
        val len = kotlin.math.sqrt(n.x * n.x + n.y * n.y)
        val nx = if (len < 1e-6) 0.0 else n.x / len
        val ny = if (len < 1e-6) 1.0 else n.y / len
        // Rows: body x (toward viewer), body y (east on the sky = (ny, -nx)), body z (north).
        val m = doubleArrayOf(0.0, 0.0, 1.0, ny, -nx, 0.0, nx, ny, 0.0)
        return Mat3(m).toGl()
    }

    private fun smooth(e0: Double, e1: Double, x: Double): Double {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    private fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t

    @Suppress("unused")
    private fun tanDeg(d: Double) = tan(d * DEG)
}

package dev.vis.cosmos.render

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import dev.vis.cosmos.astro.AstroTime
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.DEG
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Mat3
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.data.SimClock
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.satellites.SatCategory
import dev.vis.cosmos.data.satellites.SatelliteTracker
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** UI ↔ GL state for the Earth view. Angles in degrees; distance in Earth radii from the centre. */
class GlobeController {
    @Volatile var targetLon = 0.0
    @Volatile var targetLat = 20.0
    @Volatile var targetDistance = 3.4
    @Volatile var selectedSatelliteId = -1
    @Volatile var followSelected = false
    @Volatile var categoryMask = SatCategory.entries.fold(0) { m, c -> m or (1 shl c.ordinal) }
    @Volatile var brightOnly = false
    @Volatile var showSatellites = true
    @Volatile var observer = Observer(51.4779, -0.0015)
    @Volatile var nightVision = false
    @Volatile var scene: GlobeScene? = null

    // Smoothed camera, owned by the GL thread but readable for gestures.
    @Volatile var lon = 0.0
    @Volatile var lat = 20.0
    @Volatile var distance = 3.4

    fun orbit(dLonDeg: Double, dLatDeg: Double) {
        followSelected = false
        targetLon += dLonDeg
        targetLat = (targetLat + dLatDeg).coerceIn(-85.0, 85.0)
    }

    fun zoom(factor: Double) {
        targetDistance = (targetDistance / factor).coerceIn(1.15, 14.0)
    }

    fun lookAt(latDeg: Double, lonDeg: Double, distance: Double? = null) {
        // Take the short way round.
        var d = lonDeg - targetLon
        while (d > 180) d -= 360
        while (d < -180) d += 360
        targetLon += d
        targetLat = latDeg.coerceIn(-85.0, 85.0)
        if (distance != null) targetDistance = distance
    }
}

class GlobeScene(
    val frame: CameraFrame,
    val gmst: Double,
    val time: Long,
    val camera: Vec3,
)

/**
 * The Earth: day map with ocean glint, city lights on the night side, drifting clouds with shadows,
 * atmospheric scattering at the limb, every satellite in orbit around it, the selected satellite's
 * orbit and ground track, and the Sun with a lens flare when it peeks past the limb.
 *
 * World frame: Earth-fixed (ECEF), Earth radius = 1.
 */
class GlobeRenderer(
    private val context: Context,
    private val controller: GlobeController,
    private val clock: SimClock,
    private val catalog: SkyCatalog,
    private val satellites: SatelliteTracker,
    private val density: Float,
) : GLSurfaceView.Renderer {
    private lateinit var quad: QuadMesh
    private lateinit var sphere: SphereMesh
    private lateinit var stars: StarField
    private lateinit var earthShader: Shader
    private lateinit var atmoShader: Shader
    private lateinit var skyShader: Shader
    private lateinit var billboards: Billboards
    private lateinit var flare: LensFlare
    private lateinit var satPoints: SatellitePoints
    private var texDay = 0
    private var texNight = 0
    private var texClouds = 0
    private var texOcean = 0
    private var texMilky = 0
    private var orbitLine: LineBatch? = null
    private var trackLine: LineBatch? = null
    private var orbitBuiltAt = 0L
    private var orbitSat = -1
    private var width = 1
    private var height = 1
    private val viewport = FloatArray(2)
    private var lastFrame = SystemClock.elapsedRealtime()
    private val buf = DoubleArray(6)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        quad = QuadMesh()
        sphere = SphereMesh(96, 192)
        LineBatch.init()
        stars = StarField(catalog)
        earthShader = Shader(Shaders.MESH_VS, Shaders.EARTH_FS)
        atmoShader = Shader(Shaders.MESH_VS, Shaders.ATMOSPHERE_FS)
        skyShader = Shader(Shaders.SCREEN_VS, Shaders.SKY_FS)
        billboards = Billboards(quad)
        flare = LensFlare(quad)
        satPoints = SatellitePoints()
        texDay = Gl.texture(context, "textures/earth_day.jpg")
        texNight = Gl.texture(context, "textures/earth_night.jpg")
        texClouds = Gl.texture(context, "textures/earth_clouds.jpg")
        texOcean = Gl.texture(context, "textures/earth_ocean.jpg")
        texMilky = Gl.texture(context, "textures/milky_way.jpg", maxSize = 2048)
        orbitLine = null
        trackLine = null
        orbitSat = -1
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = max(1, w)
        height = max(1, h)
        GLES30.glViewport(0, 0, width, height)
        viewport[0] = width.toFloat()
        viewport[1] = height.toFloat()
    }

    private fun stepCamera() {
        val now = SystemClock.elapsedRealtime()
        val dt = ((now - lastFrame) / 1000.0).coerceIn(0.0, 0.1)
        lastFrame = now
        val k = 1 - exp(-dt * 7.0)
        controller.lon += (controller.targetLon - controller.lon) * k
        controller.lat += (controller.targetLat - controller.lat) * k
        controller.distance += (controller.targetDistance - controller.distance) * k
    }

    override fun onDrawFrame(gl: GL10?) {
        val t = clock.now()
        val gmst = AstroTime.gmst(t)
        val night = controller.nightVision
        val aspect = width.toFloat() / height

        // Follow the selected satellite's sub-point.
        val sel = controller.selectedSatelliteId
        val selSat = if (sel >= 0) satellites.byId(sel) else null
        var selPos: Vec3? = null
        if (selSat != null && selSat.sgp4.propagateAt(t, buf)) {
            val ecef = Mat3.rotZ(-gmst) * Vec3(buf[0], buf[1], buf[2])
            selPos = ecef * (1 / 6378.137)
            if (controller.followSelected) {
                val (la, lo, _) = Coordinates.ecefToGeodetic(ecef)
                controller.lookAt(la, lo)
            }
        }
        stepCamera()

        val lat = controller.lat * DEG
        val lon = controller.lon * DEG
        val dist = controller.distance
        val cam = Vec3(dist * cos(lat) * cos(lon), dist * cos(lat) * sin(lon), dist * sin(lat))
        val view = FloatArray(16)
        Matrix.setLookAtM(view, 0, cam.x.toFloat(), cam.y.toFloat(), cam.z.toFloat(), 0f, 0f, 0f, 0f, 0f, 1f)
        val fov = 45f
        val proj = CameraFrame.perspective(fov, aspect, 0.01f, 400f)
        val frame = CameraFrame(view, proj, width, height, fov, t)
        val vp = frame.viewProj

        val centuries = AstroTime.centuriesTT(t)
        val j2000ToEcef = Mat3.rotZ(-gmst) * Coordinates.precession(centuries)
        val sunEcef = (Mat3.rotZ(-gmst) * Ephemeris.geocentricEquatorialDate(Body.SUN, t)).normalized()

        GLES30.glColorMask(true, true, true, true)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glColorMask(true, !night, !night, true)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Background: Milky Way + stars, rotation only.
        val rotView = view.copyOf().also { it[12] = 0f; it[13] = 0f; it[14] = 0f }
        val rotVp = FloatArray(16).also { Matrix.multiplyMM(it, 0, proj, 0, rotView, 0) }
        skyShader.use()
        val camToWorld = floatArrayOf(view[0], view[4], view[8], view[1], view[5], view[9], view[2], view[6], view[10])
        skyShader.mat3("uCamToWorld", camToWorld)
        val tanY = CameraFrame.tanHalf(fov)
        skyShader.set2("uTan", tanY * aspect, tanY)
        skyShader.set3("uSun", 0f, 0f, -1f)
        skyShader.set1("uDay", 0f)
        skyShader.set1("uTwilight", 0f)
        skyShader.texture("uMilky", 0, texMilky)
        skyShader.mat3("uWorldToGal", (Coordinates.EQUATORIAL_TO_GALACTIC * j2000ToEcef.transposed()).toGl())
        skyShader.set1("uMilkyAmt", 0.55f)
        skyShader.set1("uGround", 0f)
        skyShader.set1("uAr", 0f)
        skyShader.set3("uGroundColor", 0f, 0f, 0f)
        skyShader.set1("uSpace", 1f)
        // The sky shader paints a night gradient too; keep space black by drawing the Milky Way only.
        quad.draw(skyShader)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        stars.draw(rotVp, j2000ToEcef.toGl(), 6.2f, density / 2.6f, refract = false, horizon = false, time = 0f, twinkle = 0f, brightness = 0.9f)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Sun, far away along its direction.
        val sunFar = sunEcef * 150.0
        billboards.drawGlow(vp, viewport, sunFar.x.toFloat(), sunFar.y.toFloat(), sunFar.z.toFloat(), 120f * density / 2.5f, 0xFFFFD27A.toInt(), 1f, core = 2f)

        // Earth.
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        val model = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        earthShader.use()
        earthShader.mat4("uMVP", vp)
        earthShader.mat4("uModel", model)
        earthShader.texture("uDay", 0, texDay)
        earthShader.texture("uNight", 1, texNight)
        earthShader.texture("uClouds", 2, texClouds)
        earthShader.texture("uOcean", 3, texOcean)
        earthShader.set3("uSun", sunEcef.x.toFloat(), sunEcef.y.toFloat(), sunEcef.z.toFloat())
        earthShader.set3("uCam", cam.x.toFloat(), cam.y.toFloat(), cam.z.toFloat())
        earthShader.set1("uCloudShift", ((t / 86_400_000.0 * 0.015) % 1.0).toFloat())
        earthShader.set1("uLights", 1f)
        sphere.draw(earthShader)

        // Atmosphere halo: a larger shell, additive; front faces contribute nothing (see the shader).
        GLES30.glDepthMask(false)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        val shell = 1.06f
        val atmoModel = FloatArray(16).also { Matrix.setIdentityM(it, 0); Matrix.scaleM(it, 0, shell, shell, shell) }
        val atmoMvp = FloatArray(16).also { Matrix.multiplyMM(it, 0, vp, 0, atmoModel, 0) }
        atmoShader.use()
        atmoShader.mat4("uMVP", atmoMvp)
        atmoShader.mat4("uModel", atmoModel)
        atmoShader.set3("uSun", sunEcef.x.toFloat(), sunEcef.y.toFloat(), sunEcef.z.toFloat())
        atmoShader.set3("uCam", cam.x.toFloat(), cam.y.toFloat(), cam.z.toFloat())
        atmoShader.set3("uCenter", 0f, 0f, 0f)
        atmoShader.set1("uLimb", sqrt(1 - 1 / (shell * shell)))
        atmoShader.set3("uTint", 0.3f, 0.55f, 1.0f)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        sphere.draw(atmoShader)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Selected satellite: orbit and ground track (depth-tested against the Earth).
        if (selSat != null) {
            if (orbitSat != selSat.id || SystemClock.elapsedRealtime() - orbitBuiltAt > 1500 || abs(clock.state.value.rate) > 2) {
                rebuildOrbit(selSat.sgp4, t, gmst)
                orbitSat = selSat.id
                orbitBuiltAt = SystemClock.elapsedRealtime()
            }
            val identity = Mat3.IDENTITY.toGl()
            trackLine?.draw(vp, identity, viewport, 2f * density / 2.5f, 0xFFFFD54F.toInt(), 0.55f)
            orbitLine?.draw(vp, identity, viewport, 2.4f * density / 2.5f, selSat.category.color, 0.9f)
        } else if (orbitLine != null) {
            orbitLine?.delete(); trackLine?.delete()
            orbitLine = null; trackLine = null; orbitSat = -1
        }

        // Satellites.
        if (controller.showSatellites) {
            val snap = satellites.snapshot
            satPoints.upload(snap)
            if (snap != null) {
                GLES30.glDepthMask(false)
                val dt = ((t - snap.time) / 1000.0).toFloat()
                val size = (3.4f * density / 2.5f) * (3.4f / dist.toFloat()).coerceIn(0.6f, 1.6f)
                satPoints.draw(
                    vp, Mat3.rotZ(-gmst).toGl(), floatArrayOf(0f, 0f, 0f), (1 / 6378.137).toFloat(), dt,
                    controller.categoryMask, dirMode = false, pointSize = size, horizon = false,
                    brightOnly = controller.brightOnly, refract = false, nightVision = night,
                )
                GLES30.glDepthMask(true)
            }
        }

        // Observer pin and selection highlight.
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        val obs = Coordinates.observerEcef(controller.observer) * (1.0 / 6378.137)
        if (!occluded(cam, obs * 1.002)) {
            val pulse = 0.6f + 0.4f * sin(SystemClock.elapsedRealtime() / 300.0).toFloat()
            billboards.drawGlow(vp, viewport, obs.x.toFloat(), obs.y.toFloat(), obs.z.toFloat(), 16f * density / 2.5f * pulse, 0xFF6FD3DC.toInt(), 1f, core = 2.5f)
        }
        if (selPos != null && !occluded(cam, selPos)) {
            billboards.drawGlow(vp, viewport, selPos.x.toFloat(), selPos.y.toFloat(), selPos.z.toFloat(), 18f * density / 2.5f, selSat!!.category.color, 1.2f, core = 3f)
        }

        // Lens flare when the Sun is on screen and not hidden by the Earth.
        val sp = FloatArray(3)
        if (frame.project(sunFar.x.toFloat(), sunFar.y.toFloat(), sunFar.z.toFloat(), sp)) {
            val nx = sp[0] / width * 2f - 1f
            val ny = 1f - sp[1] / height * 2f
            val off = max(abs(nx), abs(ny))
            val onScreen = (1f - ((off - 1f) / 0.6f).coerceIn(0f, 1f))
            val vis = sunVisibility(cam, sunEcef)
            flare.draw(nx, ny, aspect, 0.9f * onScreen * vis)
        }

        GLES30.glColorMask(true, true, true, true)
        controller.scene = GlobeScene(frame, gmst, t, cam)
    }

    /** True when the segment from the camera to [p] passes through the Earth. */
    private fun occluded(cam: Vec3, p: Vec3): Boolean {
        val d = p - cam
        val len = d.length
        val dir = d * (1 / len)
        val b = cam dot dir
        val c = (cam dot cam) - 1.0
        val disc = b * b - c
        if (disc < 0) return false
        val tHit = -b - sqrt(disc)
        return tHit > 0 && tHit < len - 1e-3
    }

    /** 1 when the Sun is clear of the Earth's disc, fading to 0 as it sets behind the limb. */
    private fun sunVisibility(cam: Vec3, sunDir: Vec3): Float {
        val b = cam dot sunDir
        val closest = sqrt(max(0.0, (cam dot cam) - b * b))
        if (b > 0) return 1f
        val margin = closest - 1.0
        return ((margin + 0.02) / 0.06).coerceIn(0.0, 1.0).toFloat()
    }

    private fun rebuildOrbit(sgp: dev.vis.cosmos.astro.Sgp4, t: Long, gmst: Double) {
        val period = sgp.tle.periodMinutes
        val n = 240
        val orbit = FloatArray(n * 3)
        val track = FloatArray(n * 3)
        val rz = Mat3.rotZ(-gmst)
        var okOrbit = true
        for (i in 0 until n) {
            val ti = t + ((i.toDouble() / n) * period * 60_000.0).toLong()
            if (!sgp.propagateAt(ti, buf)) { okOrbit = false; break }
            val p = rz * Vec3(buf[0], buf[1], buf[2]) * (1 / 6378.137)
            orbit[i * 3] = p.x.toFloat(); orbit[i * 3 + 1] = p.y.toFloat(); orbit[i * 3 + 2] = p.z.toFloat()
            // Ground track over the next orbit: each point uses its own sidereal time.
            val g = Mat3.rotZ(-AstroTime.gmst(ti)) * Vec3(buf[0], buf[1], buf[2])
            val gn = g.normalized() * 1.003
            track[i * 3] = gn.x.toFloat(); track[i * 3 + 1] = gn.y.toFloat(); track[i * 3 + 2] = gn.z.toFloat()
        }
        orbitLine?.delete()
        trackLine?.delete()
        if (okOrbit) {
            orbitLine = LineBatch.polyline(orbit, closed = !sgp.deepSpace || period < 1500)
            trackLine = LineBatch.polyline(track, closed = false)
        } else {
            orbitLine = null
            trackLine = null
        }
    }

    @Suppress("unused")
    private fun bearing(a: Vec3) = atan2(a.y, a.x) + min(0.0, 0.0)
}

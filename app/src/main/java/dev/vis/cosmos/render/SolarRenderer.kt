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
import dev.vis.cosmos.astro.GalileanMoon
import dev.vis.cosmos.astro.Mat3
import dev.vis.cosmos.astro.TWO_PI
import dev.vis.cosmos.astro.Vec3
import dev.vis.cosmos.astro.norm360
import dev.vis.cosmos.data.SimClock
import dev.vis.cosmos.data.catalog.SkyCatalog
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** UI ↔ GL state for the solar-system explorer. */
class SolarController {
    /** The body the camera orbits; the Sun means the whole-system overview. */
    @Volatile var focus: Body = Body.SUN
    @Volatile var yaw = -60.0
    @Volatile var pitch = 28.0
    /** Distance as a multiple of the focus body's preferred viewing distance. */
    @Volatile var zoom = 1.0
    @Volatile var overview = true
    @Volatile var showOrbits = true
    @Volatile var nightVision = false
    @Volatile var scene: SolarScene? = null

    fun orbit(dYaw: Double, dPitch: Double) {
        yaw += dYaw
        pitch = (pitch + dPitch).coerceIn(-85.0, 85.0)
    }

    fun zoomBy(factor: Double) {
        zoom = (zoom / factor).coerceIn(0.35, 6.0)
    }

    fun focusOn(body: Body?) {
        if (body == null) {
            overview = true
            focus = Body.SUN
        } else {
            overview = false
            focus = body
        }
        zoom = 1.0
    }
}

/** A body as drawn: scene position and radius, for labels and taps. */
class PlacedScenePlanet(val body: Body?, val label: String, val position: Vec3, val radius: Double, val color: Int)

class SolarScene(val frame: CameraFrame, val planets: List<PlacedScenePlanet>, val time: Long)

/**
 * A navigable model of the Solar System. Positions come from the same ephemeris as the sky view;
 * distances are compressed (√r) and sizes exaggerated so every planet is visible at once, while
 * orbits, phases, axial tilts and rotation are real.
 *
 * World frame: heliocentric ecliptic J2000.
 */
class SolarRenderer(
    private val context: Context,
    private val controller: SolarController,
    private val clock: SimClock,
    private val catalog: SkyCatalog,
    private val density: Float,
) : GLSurfaceView.Renderer {
    private lateinit var quad: QuadMesh
    private lateinit var sphere: SphereMesh
    private lateinit var ring: Ring
    private lateinit var stars: StarField
    private lateinit var planetShader: Shader
    private lateinit var earthShader: Shader
    private lateinit var sunShader: Shader
    private lateinit var ringShader: Shader
    private lateinit var atmoShader: Shader
    private lateinit var skyShader: Shader
    private lateinit var billboards: Billboards
    private lateinit var flare: LensFlare
    private val orbits = HashMap<Body, LineBatch>()
    private val textures = HashMap<String, Int>()
    private var width = 1
    private var height = 1
    private val viewport = FloatArray(2)
    private var lastFrame = SystemClock.elapsedRealtime()
    private val start = SystemClock.elapsedRealtime()

    // Smoothed camera.
    private var camTarget = Vec3.ZERO
    private var camDistance = 110.0
    private var initialized = false

    companion object {
        const val SUN_RADIUS = 2.4

        /** Compressed heliocentric distance. */
        fun sceneDistance(au: Double): Double = 13.0 * sqrt(au)

        fun sceneRadius(body: Body): Double = when (body) {
            Body.SUN -> SUN_RADIUS
            Body.MOON -> 0.07
            else -> (0.17 * (body.radiusKm / 6371.0).pow(0.42)).coerceAtLeast(0.09)
        }

        fun scenePosition(helio: Vec3): Vec3 {
            val r = helio.length
            return if (r < 1e-9) Vec3.ZERO else helio * (sceneDistance(r) / r)
        }

        /** Preferred viewing distance when focused on [body]. */
        fun viewDistance(body: Body?, overview: Boolean): Double =
            if (overview || body == null) 120.0 else if (body == Body.SUN) 13.0 else sceneRadius(body) * 6.0 + if (body == Body.SATURN) 1.2 else 0.0
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        quad = QuadMesh()
        sphere = SphereMesh(48, 96)
        ring = Ring(1.24f, 2.27f, 128)
        LineBatch.init()
        stars = StarField(catalog)
        planetShader = Shader(Shaders.MESH_VS, Shaders.PLANET_FS)
        earthShader = Shader(Shaders.MESH_VS, Shaders.EARTH_FS)
        sunShader = Shader(Shaders.MESH_VS, Shaders.SUN_FS)
        ringShader = Shader(Shaders.RING_VS, Shaders.RING_FS)
        atmoShader = Shader(Shaders.MESH_VS, Shaders.ATMOSPHERE_FS)
        skyShader = Shader(Shaders.SCREEN_VS, Shaders.SKY_FS)
        billboards = Billboards(quad)
        flare = LensFlare(quad)
        textures.clear()
        for (name in listOf("sun", "mercury", "venus", "moon", "mars", "jupiter", "saturn", "uranus", "neptune")) {
            textures[name] = Gl.texture(context, "textures/$name.jpg", maxSize = if (name in setOf("jupiter", "saturn", "mars", "moon")) 2048 else 1024)
        }
        textures["earth_day"] = Gl.texture(context, "textures/earth_day.jpg", maxSize = 2048)
        textures["earth_night"] = Gl.texture(context, "textures/earth_night.jpg", maxSize = 2048)
        textures["earth_clouds"] = Gl.texture(context, "textures/earth_clouds.jpg", maxSize = 2048)
        textures["earth_ocean"] = Gl.texture(context, "textures/earth_ocean.jpg")
        textures["ring"] = Gl.texture(context, "textures/saturn_ring.png", repeatS = false)
        textures["milky"] = Gl.texture(context, "textures/milky_way.jpg", maxSize = 2048)

        orbits.clear()
        val t = AstroTime.centuriesTT(clock.now())
        for (b in Body.ORBITING_SUN) {
            val el = Ephemeris.elements(b, t)
            val n = 360
            val pts = FloatArray(n * 3)
            for (i in 0 until n) {
                val p = scenePosition(Ephemeris.orbitPoint(el, TWO_PI * i / n))
                pts[i * 3] = p.x.toFloat(); pts[i * 3 + 1] = p.y.toFloat(); pts[i * 3 + 2] = p.z.toFloat()
            }
            orbits[b] = LineBatch.polyline(pts, closed = true)
        }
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

    /** Body frame (rows = body x, y, z in ecliptic coordinates) from the IAU pole and prime meridian. */
    private fun bodyBasis(body: Body, daysTT: Double): Mat3 {
        val eqToEcl = Coordinates.ECLIPTIC_TO_EQUATORIAL_J2000.transposed()
        val pole = Vec3.fromSpherical(body.poleRa * DEG, body.poleDec * DEG)
        var node = Vec3(0.0, 0.0, 1.0) cross pole
        node = if (node.length < 1e-6) Vec3(1.0, 0.0, 0.0) else node.normalized()
        val q = (pole cross node).normalized()
        val w = norm360(body.w0 + body.wDot * daysTT) * DEG
        val x = node * cos(w) + q * sin(w)
        val y = pole cross x
        return Mat3.rows(eqToEcl * x, eqToEcl * y, eqToEcl * pole)
    }

    private fun modelMatrix(pos: Vec3, basis: Mat3, radius: Double): FloatArray {
        val m = basis.m
        val r = radius.toFloat()
        // Columns are the body axes in world space (rows of [basis]).
        return floatArrayOf(
            (m[0] * r).toFloat(), (m[1] * r).toFloat(), (m[2] * r).toFloat(), 0f,
            (m[3] * r).toFloat(), (m[4] * r).toFloat(), (m[5] * r).toFloat(), 0f,
            (m[6] * r).toFloat(), (m[7] * r).toFloat(), (m[8] * r).toFloat(), 0f,
            pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), 1f,
        )
    }

    override fun onDrawFrame(gl: GL10?) {
        val t = clock.now()
        val days = AstroTime.daysTT(t)
        val aspect = width.toFloat() / height
        val night = controller.nightVision

        // ---- scene positions
        val placed = ArrayList<PlacedScenePlanet>()
        placed += PlacedScenePlanet(Body.SUN, Body.SUN.displayName, Vec3.ZERO, SUN_RADIUS, Body.SUN.color)
        val positions = HashMap<Body, Vec3>()
        positions[Body.SUN] = Vec3.ZERO
        for (b in Body.ORBITING_SUN) {
            val p = scenePosition(Ephemeris.heliocentricEcliptic(b, t))
            positions[b] = p
            placed += PlacedScenePlanet(b, b.displayName, p, sceneRadius(b), b.color)
        }
        val earthPos = positions.getValue(Body.EARTH)
        val moonGeo = Ephemeris.heliocentricEcliptic(Body.MOON, t) - Ephemeris.heliocentricEcliptic(Body.EARTH, t)
        val moonPos = earthPos + moonGeo.normalized() * (sceneRadius(Body.EARTH) * 3.2)
        positions[Body.MOON] = moonPos
        placed += PlacedScenePlanet(Body.MOON, Body.MOON.displayName, moonPos, sceneRadius(Body.MOON), Body.MOON.color)
        val jupPos = positions.getValue(Body.JUPITER)
        val jupBasis = bodyBasis(Body.JUPITER, days)
        val jr = sceneRadius(Body.JUPITER)
        val galilean = GalileanMoon.entries.mapIndexed { i, m ->
            val a = jr * (1.8 + i * 0.75)
            val l = m.longitude(days)
            val local = Vec3(a * cos(l), a * sin(l), 0.0)
            val world = jupPos + jupBasis.transposed() * local
            PlacedScenePlanet(null, m.displayName, world, 0.035 + m.radiusKm / 2634.0 * 0.03, m.color)
        }
        placed += galilean

        // ---- camera
        val now = SystemClock.elapsedRealtime()
        val dt = ((now - lastFrame) / 1000.0).coerceIn(0.0, 0.1)
        lastFrame = now
        val focusPos = if (controller.overview) Vec3.ZERO else positions[controller.focus] ?: Vec3.ZERO
        val wantDistance = viewDistance(controller.focus, controller.overview) * controller.zoom
        if (!initialized) {
            camTarget = focusPos
            camDistance = wantDistance
            initialized = true
        }
        val k = 1 - exp(-dt * 3.2)
        camTarget = camTarget + (focusPos - camTarget) * k
        // Distance eases in log space so long flights feel even.
        camDistance = exp(Math.log(camDistance) + (Math.log(wantDistance) - Math.log(camDistance)) * k)
        val yaw = controller.yaw * DEG
        val pitch = controller.pitch * DEG
        val eye = camTarget + Vec3(cos(pitch) * cos(yaw), cos(pitch) * sin(yaw), sin(pitch)) * camDistance
        val view = FloatArray(16)
        Matrix.setLookAtM(view, 0, eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat(), camTarget.x.toFloat(), camTarget.y.toFloat(), camTarget.z.toFloat(), 0f, 0f, 1f)
        val fov = 50f
        val near = (camDistance * 0.004).coerceIn(0.002, 0.5).toFloat()
        val proj = CameraFrame.perspective(fov, aspect, near, 2000f)
        val frame = CameraFrame(view, proj, width, height, fov, t)
        val vp = frame.viewProj

        GLES30.glColorMask(true, true, true, true)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glColorMask(true, !night, !night, true)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Background.
        val eclToEqT = Coordinates.ECLIPTIC_TO_EQUATORIAL_J2000.transposed()
        val rotView = view.copyOf().also { it[12] = 0f; it[13] = 0f; it[14] = 0f }
        val rotVp = FloatArray(16).also { Matrix.multiplyMM(it, 0, proj, 0, rotView, 0) }
        skyShader.use()
        skyShader.mat3("uCamToWorld", floatArrayOf(view[0], view[4], view[8], view[1], view[5], view[9], view[2], view[6], view[10]))
        val tanY = CameraFrame.tanHalf(fov)
        skyShader.set2("uTan", tanY * aspect, tanY)
        skyShader.set3("uSun", 0f, 0f, -1f)
        skyShader.set1("uDay", 0f)
        skyShader.set1("uTwilight", 0f)
        skyShader.texture("uMilky", 0, textures.getValue("milky"))
        skyShader.mat3("uWorldToGal", (Coordinates.EQUATORIAL_TO_GALACTIC * Coordinates.ECLIPTIC_TO_EQUATORIAL_J2000).toGl())
        skyShader.set1("uMilkyAmt", 0.6f)
        skyShader.set1("uGround", 0f)
        skyShader.set1("uAr", 0f)
        skyShader.set1("uSpace", 1f)
        skyShader.set3("uGroundColor", 0f, 0f, 0f)
        quad.draw(skyShader)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        stars.draw(rotVp, eclToEqT.toGl(), 6.2f, density / 2.6f, refract = false, horizon = false, time = 0f, twinkle = 0f, brightness = 0.85f)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Orbits.
        if (controller.showOrbits) {
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(false)
            val identity = Mat3.IDENTITY.toGl()
            for ((b, line) in orbits) {
                val focused = !controller.overview && controller.focus == b
                line.draw(vp, identity, viewport, (if (focused) 2.6f else 1.6f) * density / 2.5f, b.color, if (focused) 0.8f else 0.32f)
            }
            GLES30.glDepthMask(true)
        }

        // Sun.
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        val elapsed = (now - start) / 1000f
        val sunModel = modelMatrix(Vec3.ZERO, bodyBasis(Body.SUN, days), SUN_RADIUS)
        drawMesh(sunShader, vp, sunModel) {
            sunShader.texture("uTex", 0, textures.getValue("sun"))
            sunShader.set3("uCam", eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat())
            sunShader.set1("uTime", elapsed)
        }

        // Planets.
        for (b in Body.ORBITING_SUN + Body.MOON) {
            val pos = positions.getValue(b)
            val r = sceneRadius(b)
            val basis = bodyBasis(b, days)
            val model = modelMatrix(pos, basis, r)
            if (b == Body.EARTH) {
                drawMesh(earthShader, vp, model) {
                    earthShader.texture("uDay", 0, textures.getValue("earth_day"))
                    earthShader.texture("uNight", 1, textures.getValue("earth_night"))
                    earthShader.texture("uClouds", 2, textures.getValue("earth_clouds"))
                    earthShader.texture("uOcean", 3, textures.getValue("earth_ocean"))
                    val l = (-pos).normalized()
                    earthShader.set3("uSun", l.x.toFloat(), l.y.toFloat(), l.z.toFloat())
                    earthShader.set3("uCam", eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat())
                    earthShader.set1("uCloudShift", ((t / 86_400_000.0 * 0.015) % 1.0).toFloat())
                    earthShader.set1("uLights", 1f)
                }
            } else {
                val tex = when (b) {
                    Body.PLUTO -> textures.getValue("moon")
                    else -> textures.getValue(b.name.lowercase())
                }
                drawMesh(planetShader, vp, model) {
                    planetShader.texture("uTex", 0, tex)
                    planetShader.set3("uCam", eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat())
                    planetShader.set3("uCenter", pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat())
                    planetShader.set1("uAmbient", 0.025f)
                    planetShader.set1("uSelf", 0f)
                    if (b == Body.SATURN) {
                        val n = Vec3(basis.m[6], basis.m[7], basis.m[8])
                        planetShader.set1("uRing", 1f)
                        planetShader.set3("uRingNormal", n.x.toFloat(), n.y.toFloat(), n.z.toFloat())
                        planetShader.set2("uRingRadii", (r * 1.24).toFloat(), (r * 2.27).toFloat())
                        planetShader.texture("uRingTex", 1, textures.getValue("ring"))
                    } else {
                        planetShader.set1("uRing", 0f)
                    }
                }
            }
        }
        // Galilean moons as small textured spheres.
        for (m in galilean) {
            val model = modelMatrix(m.position, Mat3.IDENTITY, m.radius)
            drawMesh(planetShader, vp, model) {
                planetShader.texture("uTex", 0, textures.getValue("moon"))
                planetShader.set3("uCam", eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat())
                planetShader.set3("uCenter", m.position.x.toFloat(), m.position.y.toFloat(), m.position.z.toFloat())
                planetShader.set1("uAmbient", 0.03f)
                planetShader.set1("uSelf", 0f)
                planetShader.set1("uRing", 0f)
            }
        }

        // Earth's atmosphere.
        run {
            val shell = 1.08
            val pos = earthPos
            val r = sceneRadius(Body.EARTH) * shell
            val model = modelMatrix(pos, Mat3.IDENTITY, r)
            GLES30.glDepthMask(false)
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            drawMesh(atmoShader, vp, model) {
                val l = (-pos).normalized()
                atmoShader.set3("uSun", l.x.toFloat(), l.y.toFloat(), l.z.toFloat())
                atmoShader.set3("uCam", eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat())
                atmoShader.set3("uCenter", pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat())
                atmoShader.set1("uLimb", sqrt(1 - 1 / (shell * shell)).toFloat())
                atmoShader.set3("uTint", 0.3f, 0.55f, 1f)
            }
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        }

        // Saturn's rings (transparent, after opaque geometry).
        run {
            val pos = positions.getValue(Body.SATURN)
            val r = sceneRadius(Body.SATURN)
            val model = modelMatrix(pos, bodyBasis(Body.SATURN, days), r)
            val mvp = FloatArray(16).also { Matrix.multiplyMM(it, 0, vp, 0, model, 0) }
            GLES30.glDepthMask(false)
            ringShader.use()
            ringShader.mat4("uMVP", mvp)
            ringShader.mat4("uModel", model)
            ringShader.texture("uRingTex", 0, textures.getValue("ring"))
            ringShader.set3("uCenter", pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat())
            ringShader.set1("uPlanetRadius", r.toFloat())
            ringShader.set3("uCam", eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat())
            ring.draw(ringShader)
            GLES30.glDepthMask(true)
        }

        // Sun glow and flare.
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        val glowPx = (SUN_RADIUS / camDistance * height / (2 * CameraFrame.tanHalf(fov)) * 3.2).toFloat().coerceIn(60f, 1400f)
        billboards.drawGlow(vp, viewport, 0f, 0f, 0f, glowPx, 0xFFFFC870.toInt(), 1.6f, core = 0.6f)
        val sp = FloatArray(3)
        if (frame.project(0f, 0f, 0f, sp)) {
            val nx = sp[0] / width * 2f - 1f
            val ny = 1f - sp[1] / height * 2f
            val off = max(abs(nx), abs(ny))
            val onScreen = 1f - ((off - 1f) / 0.6f).coerceIn(0f, 1f)
            // Fade the flare when a focused planet blocks the Sun.
            var vis = 1f
            if (!controller.overview) {
                val fp = positions[controller.focus]
                if (fp != null && controller.focus != Body.SUN) {
                    val toSun = (-eye).normalized()
                    val toPlanet = fp - eye
                    val along = toPlanet dot toSun
                    if (along > 0) {
                        val miss = (toPlanet - toSun * along).length
                        vis = ((miss - sceneRadius(controller.focus) * 0.9) / (sceneRadius(controller.focus) * 0.3)).coerceIn(0.0, 1.0).toFloat()
                    }
                }
            }
            val farFade = if (controller.overview) 0.45f else 1f
            flare.draw(nx, ny, aspect, 0.75f * onScreen * vis * farFade, ghosts = if (controller.overview) 0.35f else 1f)
        }

        GLES30.glColorMask(true, true, true, true)
        controller.scene = SolarScene(frame, placed, t)
    }

    private inline fun drawMesh(shader: Shader, vp: FloatArray, model: FloatArray, setup: () -> Unit) {
        val mvp = FloatArray(16)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        shader.use()
        shader.mat4("uMVP", mvp)
        shader.mat4("uModel", model)
        setup()
        sphere.draw(shader)
    }
}

/** A flat annulus in the xy plane; u runs from the inner to the outer edge. */
class Ring(inner: Float, outer: Float, segments: Int) {
    private val vbo: Int
    private val count: Int

    init {
        val v = FloatArray((segments + 1) * 2 * 5)
        var k = 0
        for (i in 0..segments) {
            val a = TWO_PI * i / segments
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            v[k++] = c * inner; v[k++] = s * inner; v[k++] = 0f; v[k++] = 0f; v[k++] = 0f
            v[k++] = c * outer; v[k++] = s * outer; v[k++] = 0f; v[k++] = 1f; v[k++] = 0f
        }
        vbo = Gl.arrayBuffer(v)
        count = (segments + 1) * 2
    }

    fun draw(shader: Shader) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val pos = shader.a("aPos")
        val uv = shader.a("aUv")
        GLES30.glEnableVertexAttribArray(pos)
        GLES30.glVertexAttribPointer(pos, 3, GLES30.GL_FLOAT, false, 20, 0)
        GLES30.glEnableVertexAttribArray(uv)
        GLES30.glVertexAttribPointer(uv, 2, GLES30.GL_FLOAT, false, 20, 12)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, count)
        GLES30.glDisableVertexAttribArray(pos)
        GLES30.glDisableVertexAttribArray(uv)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }
}

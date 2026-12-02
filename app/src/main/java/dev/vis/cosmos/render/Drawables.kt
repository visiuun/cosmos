package dev.vis.cosmos.render

import android.opengl.GLES30
import android.opengl.Matrix
import dev.vis.cosmos.data.catalog.SkyCatalog
import dev.vis.cosmos.data.satellites.SatCategory
import dev.vis.cosmos.data.satellites.SatelliteSnapshot
import kotlin.math.tan

/**
 * A camera for one frame: view and projection matrices (column-major, android.opengl.Matrix layout) and
 * the viewport. Published by renderers so the Compose overlay can place labels exactly where the GPU
 * drew the objects.
 */
class CameraFrame(
    val view: FloatArray,
    val proj: FloatArray,
    val width: Int,
    val height: Int,
    /** Vertical field of view in degrees. */
    val fovY: Float,
    val time: Long,
) {
    val viewProj = FloatArray(16).also { Matrix.multiplyMM(it, 0, proj, 0, view, 0) }

    /**
     * Projects a world point to screen pixels. Writes x, y, depth (NDC z) into [out]; returns false when
     * the point is behind the camera.
     */
    fun project(x: Float, y: Float, z: Float, out: FloatArray): Boolean {
        val m = viewProj
        val cx = m[0] * x + m[4] * y + m[8] * z + m[12]
        val cy = m[1] * x + m[5] * y + m[9] * z + m[13]
        val cz = m[2] * x + m[6] * y + m[10] * z + m[14]
        val cw = m[3] * x + m[7] * y + m[11] * z + m[15]
        if (cw <= 1e-5f) return false
        out[0] = (cx / cw * 0.5f + 0.5f) * width
        out[1] = (0.5f - cy / cw * 0.5f) * height
        out[2] = cz / cw
        return true
    }

    /** Ray direction in world space for a screen pixel (for cameras without translation). */
    fun rayDirection(sx: Float, sy: Float): FloatArray {
        val inv = FloatArray(16)
        Matrix.invertM(inv, 0, viewProj, 0)
        val nx = sx / width * 2f - 1f
        val ny = 1f - sy / height * 2f
        val near = FloatArray(4)
        val far = FloatArray(4)
        Matrix.multiplyMV(near, 0, inv, 0, floatArrayOf(nx, ny, -1f, 1f), 0)
        Matrix.multiplyMV(far, 0, inv, 0, floatArrayOf(nx, ny, 1f, 1f), 0)
        val out = FloatArray(6)
        for (i in 0..2) {
            out[i] = near[i] / near[3]
            out[3 + i] = far[i] / far[3] - out[i]
        }
        return out
    }

    companion object {
        fun perspective(fovY: Float, aspect: Float, near: Float, far: Float): FloatArray {
            val m = FloatArray(16)
            Matrix.perspectiveM(m, 0, fovY, aspect, near, far)
            return m
        }

        /** View matrix from a world→camera rotation (row-major 3×3), no translation. */
        fun rotationView(r: DoubleArray): FloatArray = floatArrayOf(
            r[0].toFloat(), r[3].toFloat(), r[6].toFloat(), 0f,
            r[1].toFloat(), r[4].toFloat(), r[7].toFloat(), 0f,
            r[2].toFloat(), r[5].toFloat(), r[8].toFloat(), 0f,
            0f, 0f, 0f, 1f,
        )

        fun tanHalf(fovDeg: Float): Float = tan(Math.toRadians(fovDeg / 2.0)).toFloat()
    }
}

/** All catalog stars in one static buffer, drawn as point sprites in a single call. */
class StarField(catalog: SkyCatalog) {
    private val shader = Shader(Shaders.STAR_VS, Shaders.STAR_FS)
    private val vbo: Int
    private val count = catalog.starCount

    init {
        val data = FloatArray(count * 7)
        for (i in 0 until count) {
            val o = i * 7
            data[o] = catalog.starDirs[i * 3]
            data[o + 1] = catalog.starDirs[i * 3 + 1]
            data[o + 2] = catalog.starDirs[i * 3 + 2]
            data[o + 3] = catalog.starMags[i]
            data[o + 4] = catalog.starColors[i * 3]
            data[o + 5] = catalog.starColors[i * 3 + 1]
            data[o + 6] = catalog.starColors[i * 3 + 2]
        }
        vbo = Gl.arrayBuffer(data)
    }

    fun draw(
        viewProj: FloatArray, model: FloatArray, magLimit: Float, pointScale: Float,
        refract: Boolean, horizon: Boolean, time: Float, twinkle: Float, brightness: Float,
    ) {
        shader.use()
        shader.mat4("uViewProj", viewProj)
        shader.mat3("uModel", model)
        shader.set1("uMagLimit", magLimit)
        shader.set1("uPointScale", pointScale)
        shader.set1("uRefract", if (refract) 1f else 0f)
        shader.set1("uHorizon", if (horizon) 1f else 0f)
        shader.set1("uTime", time)
        shader.set1("uTwinkle", twinkle)
        shader.set1("uBrightness", brightness)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val aDir = shader.a("aDir")
        val aMag = shader.a("aMag")
        val aColor = shader.a("aColor")
        GLES30.glEnableVertexAttribArray(aDir)
        GLES30.glEnableVertexAttribArray(aMag)
        GLES30.glEnableVertexAttribArray(aColor)
        GLES30.glVertexAttribPointer(aDir, 3, GLES30.GL_FLOAT, false, 28, 0)
        GLES30.glVertexAttribPointer(aMag, 1, GLES30.GL_FLOAT, false, 28, 12)
        GLES30.glVertexAttribPointer(aColor, 3, GLES30.GL_FLOAT, false, 28, 16)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
        GLES30.glDisableVertexAttribArray(aDir)
        GLES30.glDisableVertexAttribArray(aMag)
        GLES30.glDisableVertexAttribArray(aColor)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }
}

/**
 * Line segments drawn as screen-space quads with a one-pixel anti-aliased edge, so lines have a real
 * width on every GPU (glLineWidth is capped at 1 on most phones).
 */
class LineBatch private constructor(private val vbo: Int, private val ibo: Int, private val indexCount: Int) {
    fun draw(
        mvp: FloatArray, model: FloatArray, viewport: FloatArray, width: Float, argb: Int, alpha: Float,
        gap: Float = 0f, refract: Boolean = false, horizon: Boolean = false,
    ) {
        if (indexCount == 0) return
        val s = shader!!
        s.use()
        s.mat4("uMVP", mvp)
        s.mat3("uModel", model)
        s.set2("uViewport", viewport[0], viewport[1])
        s.set1("uWidth", width)
        s.set1("uGap", gap)
        s.set1("uRefract", if (refract) 1f else 0f)
        s.set1("uHorizon", if (horizon) 1f else 0f)
        s.color("uColor", argb, alpha)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val a = s.a("aA")
        val b = s.a("aB")
        val side = s.a("aSide")
        val end = s.a("aEnd")
        for (l in intArrayOf(a, b, side, end)) GLES30.glEnableVertexAttribArray(l)
        GLES30.glVertexAttribPointer(a, 3, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glVertexAttribPointer(b, 3, GLES30.GL_FLOAT, false, 32, 12)
        GLES30.glVertexAttribPointer(side, 1, GLES30.GL_FLOAT, false, 32, 24)
        GLES30.glVertexAttribPointer(end, 1, GLES30.GL_FLOAT, false, 32, 28)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        for (l in intArrayOf(a, b, side, end)) GLES30.glDisableVertexAttribArray(l)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    fun delete() {
        GLES30.glDeleteBuffers(2, intArrayOf(vbo, ibo), 0)
    }

    companion object {
        private var shader: Shader? = null

        /** Call once per GL context before building batches. */
        fun init() {
            shader = Shader(Shaders.LINE_VS, Shaders.LINE_FS)
        }

        /** [segments]: x1,y1,z1,x2,y2,z2 per segment. */
        fun build(segments: FloatArray): LineBatch {
            val n = segments.size / 6
            val v = FloatArray(n * 4 * 8)
            val idx = IntArray(n * 6)
            var k = 0
            for (s in 0 until n) {
                val o = s * 6
                for (corner in 0 until 4) {
                    for (j in 0 until 6) v[k++] = segments[o + j]
                    v[k++] = if (corner % 2 == 0) -1f else 1f
                    v[k++] = if (corner < 2) 0f else 1f
                }
                val base = s * 4
                val io = s * 6
                idx[io] = base; idx[io + 1] = base + 1; idx[io + 2] = base + 2
                idx[io + 3] = base + 2; idx[io + 4] = base + 1; idx[io + 5] = base + 3
            }
            return LineBatch(if (n > 0) Gl.arrayBuffer(v) else 0, if (n > 0) Gl.indexBuffer(idx) else 0, n * 6)
        }

        /** A polyline through [points] (x, y, z each); closes the loop when [closed]. */
        fun polyline(points: FloatArray, closed: Boolean): LineBatch {
            val n = points.size / 3
            val segs = ArrayList<Float>((n + 1) * 6)
            val last = if (closed) n else n - 1
            for (i in 0 until last) {
                val a = i % n
                val b = (i + 1) % n
                for (j in 0..2) segs += points[a * 3 + j]
                for (j in 0..2) segs += points[b * 3 + j]
            }
            return build(segs.toFloatArray())
        }
    }
}

/** Satellites as point sprites, positions extrapolated on the GPU from the tracker's last snapshot. */
class SatellitePoints {
    private val shader = Shader(Shaders.SAT_VS, Shaders.SAT_FS)
    private val vbo = Gl.genBuffer()
    private var capacity = 0
    private var uploadedVersion = -1
    private var count = 0
    private val colors = FloatArray(32).also { c ->
        SatCategory.entries.forEachIndexed { i, cat ->
            c[i * 4] = ((cat.color shr 16) and 0xFF) / 255f
            c[i * 4 + 1] = ((cat.color shr 8) and 0xFF) / 255f
            c[i * 4 + 2] = (cat.color and 0xFF) / 255f
            c[i * 4 + 3] = 1f
        }
    }

    /** Uploads [snap] if it is newer than what the GPU has. */
    fun upload(snap: SatelliteSnapshot?) {
        if (snap == null || snap.version == uploadedVersion) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val bytes = snap.data.size * 4
        if (bytes > capacity) {
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, bytes, Gl.floats(snap.data), GLES30.GL_DYNAMIC_DRAW)
            capacity = bytes
        } else {
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, bytes, Gl.floats(snap.data))
        }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        count = snap.count
        uploadedVersion = snap.version
    }

    fun draw(
        viewProj: FloatArray, temeToWorld: FloatArray, offset: FloatArray, scale: Float, dtSeconds: Float,
        mask: Int, dirMode: Boolean, pointSize: Float, horizon: Boolean, brightOnly: Boolean, refract: Boolean,
        nightVision: Boolean = false,
    ) {
        if (count == 0) return
        shader.use()
        shader.mat4("uViewProj", viewProj)
        shader.mat3("uTemeToWorld", temeToWorld)
        shader.set3("uOffset", offset[0], offset[1], offset[2])
        shader.set1("uScale", scale)
        shader.set1("uDt", dtSeconds)
        shader.set1i("uMask", mask)
        shader.set1("uDirMode", if (dirMode) 1f else 0f)
        shader.set1("uPointSize", pointSize)
        shader.set1("uHorizon", if (horizon) 1f else 0f)
        shader.set1("uBrightOnly", if (brightOnly) 1f else 0f)
        shader.set1("uRefract", if (refract) 1f else 0f)
        GLES30.glUniform4fv(shader.u("uCatColors"), 8, if (nightVision) NIGHT_COLORS else colors, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val stride = SatelliteSnapshot.STRIDE * 4
        val aPos = shader.a("aPos")
        val aVel = shader.a("aVel")
        val aCat = shader.a("aCat")
        val aFlags = shader.a("aFlags")
        for (l in intArrayOf(aPos, aVel, aCat, aFlags)) GLES30.glEnableVertexAttribArray(l)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glVertexAttribPointer(aVel, 3, GLES30.GL_FLOAT, false, stride, 12)
        GLES30.glVertexAttribPointer(aCat, 1, GLES30.GL_FLOAT, false, stride, 24)
        GLES30.glVertexAttribPointer(aFlags, 1, GLES30.GL_FLOAT, false, stride, 28)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
        for (l in intArrayOf(aPos, aVel, aCat, aFlags)) GLES30.glDisableVertexAttribArray(l)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private companion object {
        val NIGHT_COLORS = FloatArray(32) { if (it % 4 == 0 || it % 4 == 3) 1f else 0f }
    }
}

/** Single-pass lens flare over the whole screen. */
class LensFlare(private val quad: QuadMesh) {
    private val shader = Shader(Shaders.SCREEN_VS, Shaders.FLARE_FS)

    /** [ndcX], [ndcY]: the light's position in normalised device coordinates. */
    fun draw(ndcX: Float, ndcY: Float, aspect: Float, intensity: Float, ghosts: Float = 1f) {
        if (intensity <= 0.003f) return
        shader.use()
        shader.set2("uSun", ndcX, ndcY)
        shader.set1("uAspect", aspect)
        shader.set1("uIntensity", intensity)
        shader.set1("uGhosts", ghosts)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        quad.draw(shader)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    }
}

/** Billboards: glows and lit discs at a world position, sized in pixels. */
class Billboards(private val quad: QuadMesh) {
    val glow = Shader(Shaders.BILLBOARD_VS, Shaders.GLOW_FS)
    val disc = Shader(Shaders.BILLBOARD_VS, Shaders.DISC_FS)

    fun drawGlow(viewProj: FloatArray, viewport: FloatArray, x: Float, y: Float, z: Float, radiusPx: Float, argb: Int, intensity: Float, core: Float = 1f) {
        glow.use()
        glow.mat4("uViewProj", viewProj)
        glow.set3("uCenter", x, y, z)
        glow.set2("uViewport", viewport[0], viewport[1])
        glow.set1("uRadiusPx", radiusPx)
        glow.set3("uColor", ((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f)
        glow.set1("uIntensity", intensity)
        glow.set1("uCore", core)
        quad.draw(glow)
    }

    /** Draws a lit sphere. [lightView]: sun direction in view space; [viewToBody] maps view → texture frame. */
    fun drawDisc(
        viewProj: FloatArray, viewport: FloatArray, x: Float, y: Float, z: Float, radiusPx: Float,
        texture: Int, argb: Int, lightView: FloatArray, viewToBody: FloatArray, ambient: Float, alpha: Float, selfLit: Boolean = false,
    ) {
        disc.use()
        disc.mat4("uViewProj", viewProj)
        disc.set3("uCenter", x, y, z)
        disc.set2("uViewport", viewport[0], viewport[1])
        disc.set1("uRadiusPx", radiusPx)
        if (texture != 0) disc.texture("uTex", 0, texture)
        disc.set1("uHasTex", if (texture != 0) 1f else 0f)
        disc.set3("uColor", ((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f)
        disc.set3("uLight", lightView[0], lightView[1], lightView[2])
        disc.mat3("uViewToBody", viewToBody)
        disc.set1("uAmbient", ambient)
        disc.set1("uAlpha", alpha)
        disc.set1("uSelfLit", if (selfLit) 1f else 0f)
        quad.draw(disc)
    }
}

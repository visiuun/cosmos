package dev.vis.cosmos.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Small helpers over raw GLES 3.0. Everything here must be called on the GL thread. */
object Gl {
    private const val TAG = "CosmosGL"

    fun floats(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(data)
            position(0)
        }

    fun ints(data: IntArray): IntBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().apply {
            put(data)
            position(0)
        }

    fun genBuffer(): Int {
        val id = IntArray(1)
        GLES30.glGenBuffers(1, id, 0)
        return id[0]
    }

    fun arrayBuffer(data: FloatArray, usage: Int = GLES30.GL_STATIC_DRAW): Int {
        val id = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, id)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, floats(data), usage)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return id
    }

    fun indexBuffer(data: IntArray): Int {
        val id = genBuffer()
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, id)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, data.size * 4, ints(data), GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        return id
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(s)
            GLES30.glDeleteShader(s)
            throw IllegalStateException("Shader compile failed: $log\n$src")
        }
        return s
    }

    fun program(vs: String, fs: String): Int {
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, compile(GLES30.GL_VERTEX_SHADER, vs))
        GLES30.glAttachShader(p, compile(GLES30.GL_FRAGMENT_SHADER, fs))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw IllegalStateException("Program link failed: ${GLES30.glGetProgramInfoLog(p)}")
        return p
    }

    /**
     * Loads a texture from assets with mipmaps and anisotropic filtering when available. Large textures
     * are downsampled to the device's maximum texture size.
     */
    fun texture(context: Context, path: String, repeatS: Boolean = true, mipmap: Boolean = true, maxSize: Int = 8192): Int {
        val max = minOf(maxSize, IntArray(1).also { GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, it, 0) }[0].coerceAtLeast(2048))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > max) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bmp = context.assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalStateException("Cannot decode $path")
        return texture(bmp, repeatS, mipmap).also { bmp.recycle() }
    }

    fun texture(bmp: Bitmap, repeatS: Boolean = true, mipmap: Boolean = true): Int {
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0])
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, if (repeatS) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        if (mipmap) {
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
            if (anisotropy > 1f) GLES30.glTexParameterf(GLES30.GL_TEXTURE_2D, 0x84FE, anisotropy)
        } else {
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        }
        return id[0]
    }

    private val anisotropy: Float by lazy {
        val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
        if ("GL_EXT_texture_filter_anisotropic" in ext) {
            val v = FloatArray(1)
            GLES30.glGetFloatv(0x84FF, v, 0)
            v[0].coerceAtMost(8f)
        } else 1f
    }

    fun check(where: String) {
        val e = GLES30.glGetError()
        if (e != GLES30.GL_NO_ERROR) Log.w(TAG, "GL error 0x${Integer.toHexString(e)} at $where")
    }
}

/** A linked program with cached uniform locations. */
class Shader(vs: String, fs: String) {
    val id: Int = Gl.program(vs, fs)
    private val uniforms = HashMap<String, Int>()
    private val attribs = HashMap<String, Int>()

    fun use() = GLES30.glUseProgram(id)
    fun u(name: String): Int = uniforms.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
    fun a(name: String): Int = attribs.getOrPut(name) { GLES30.glGetAttribLocation(id, name) }

    fun set1(name: String, v: Float) = GLES30.glUniform1f(u(name), v)
    fun set1i(name: String, v: Int) = GLES30.glUniform1i(u(name), v)
    fun set2(name: String, x: Float, y: Float) = GLES30.glUniform2f(u(name), x, y)
    fun set3(name: String, x: Float, y: Float, z: Float) = GLES30.glUniform3f(u(name), x, y, z)
    fun set4(name: String, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(u(name), x, y, z, w)
    fun color(name: String, argb: Int, alpha: Float = 1f) = set4(
        name, ((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f, alpha,
    )
    fun mat3(name: String, m: FloatArray) = GLES30.glUniformMatrix3fv(u(name), 1, false, m, 0)
    fun mat4(name: String, m: FloatArray) = GLES30.glUniformMatrix4fv(u(name), 1, false, m, 0)
    fun texture(name: String, unit: Int, tex: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        set1i(name, unit)
    }
}

/** UV sphere of radius 1: position (= normal) and texture coordinates, u = (lon + π) / 2π, v = 0 at the north pole. */
class SphereMesh(lat: Int = 64, lon: Int = 128) {
    private val vbo: Int
    private val ibo: Int
    val indexCount: Int

    init {
        val verts = FloatArray((lat + 1) * (lon + 1) * 5)
        var k = 0
        for (i in 0..lat) {
            val phi = PI / 2 - PI * i / lat
            for (j in 0..lon) {
                val lam = -PI + 2 * PI * j / lon
                verts[k++] = (cos(phi) * cos(lam)).toFloat()
                verts[k++] = (cos(phi) * sin(lam)).toFloat()
                verts[k++] = sin(phi).toFloat()
                verts[k++] = j.toFloat() / lon
                verts[k++] = i.toFloat() / lat
            }
        }
        val idx = IntArray(lat * lon * 6)
        k = 0
        for (i in 0 until lat) for (j in 0 until lon) {
            val a = i * (lon + 1) + j
            val b = a + lon + 1
            idx[k++] = a; idx[k++] = b; idx[k++] = a + 1
            idx[k++] = a + 1; idx[k++] = b; idx[k++] = b + 1
        }
        vbo = Gl.arrayBuffer(verts)
        ibo = Gl.indexBuffer(idx)
        indexCount = idx.size
    }

    fun draw(shader: Shader) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val pos = shader.a("aPos")
        val uv = shader.a("aUv")
        GLES30.glEnableVertexAttribArray(pos)
        GLES30.glVertexAttribPointer(pos, 3, GLES30.GL_FLOAT, false, 20, 0)
        if (uv >= 0) {
            GLES30.glEnableVertexAttribArray(uv)
            GLES30.glVertexAttribPointer(uv, 2, GLES30.GL_FLOAT, false, 20, 12)
        }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glDisableVertexAttribArray(pos)
        if (uv >= 0) GLES30.glDisableVertexAttribArray(uv)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }
}

/** A unit quad (−1..1) used for full-screen passes and billboards. */
class QuadMesh {
    private val vbo = Gl.arrayBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))

    fun draw(shader: Shader) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val a = shader.a("aCorner")
        GLES30.glEnableVertexAttribArray(a)
        GLES30.glVertexAttribPointer(a, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(a)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }
}

/**
 * Picks an RGBA8888 config with a depth buffer and 4× MSAA when the GPU offers it, falling back to no
 * multisampling. Alpha is kept so the AR view can be composited over the camera preview.
 */
class CosmosConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val renderableEs3 = 0x40 // EGL_OPENGL_ES3_BIT_KHR
        fun attempt(samples: Int): EGLConfig? {
            val attribs = intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_RENDERABLE_TYPE, renderableEs3,
                EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0,
                EGL10.EGL_SAMPLES, samples,
                EGL10.EGL_NONE,
            )
            val num = IntArray(1)
            if (!egl.eglChooseConfig(display, attribs, null, 0, num) || num[0] <= 0) return null
            val configs = arrayOfNulls<EGLConfig>(num[0])
            egl.eglChooseConfig(display, attribs, configs, num[0], num)
            return configs.firstOrNull { c ->
                c != null && attr(egl, display, c, EGL10.EGL_RED_SIZE) == 8 && attr(egl, display, c, EGL10.EGL_ALPHA_SIZE) == 8
            } ?: configs.firstOrNull()
        }
        return attempt(4) ?: attempt(0) ?: throw IllegalStateException("No EGL config")
    }

    private fun attr(egl: EGL10, d: EGLDisplay, c: EGLConfig, a: Int): Int {
        val v = IntArray(1)
        return if (egl.eglGetConfigAttrib(d, c, a, v)) v[0] else 0
    }
}

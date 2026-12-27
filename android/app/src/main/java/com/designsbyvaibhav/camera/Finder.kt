package com.designsbyvaibhav.camera

import android.graphics.SurfaceTexture
import android.opengl.*
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val SCENE = 1080 // pixels across the photo square while painting

// Paints the camera picture with the film look on the graphics chip. All drawing happens on its own thread.
class Finder(private val onFirstFrame: () -> Unit) : TextureView.SurfaceTextureListener {
    // what to show; set from the main thread
    @Volatile var film = 0
    @Volatile var next = 0 // the film being swiped in
    @Volatile var from = 0f // between these two parts of the width the next film shows
    @Volatile var to = 0f
    @Volatile var zoom = 1f // only what the camera can't do itself
    @Volatile var paused = false
    @Volatile var still = false
    @Volatile var held = false // keeps showing the picture it shows now; the camera itself goes on

    private val thread = HandlerThread("finder").apply { start() }
    private val gl = Handler(thread.looper)
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private lateinit var config: EGLConfig
    private lateinit var context: EGLContext
    private lateinit var idle: EGLSurface // keeps things running while nothing is on screen
    private var window: EGLSurface? = null
    private var W = 0; private var H = 0

    private var input: SurfaceTexture? = null
    private var camTex = 0
    private var w = 0f; private var h = 0f; private var turn = 0 // the upright picture, and the turn of the screen
    private var ready = false; private var first = true
    private val st = FloatArray(16)

    private lateinit var camera: Program; private lateinit var shrink: Program; private lateinit var look: Program
    private val scene = Target(); private val low = Target(); private val small = Target(); private val dot = Target(); private val glow = Target(); private val spare = Target()
    private var noise = 0; private var table = 0; private var shiftX = 0f; private var shiftY = 0f; private var shiftAt = 0L
    private val quad = floats(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)

    init { gl.post { guard { setUp() } } }

    private inline fun guard(f: () -> Unit) = try { f() } catch (e: Exception) { Log.e("Finder", "drawing failed", e); Unit }

    private fun setUp() {
        val v = IntArray(2); EGL14.eglInitialize(display, v, 0, v, 1)
        val found = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, found, 0, 1, n, 0)
        config = checkNotNull(found[0])
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        idle = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        current(idle)
        camera = Program(Shaders.CAMERA); shrink = Program(Shaders.SHRINK); look = Program(Shaders.FILM)
        val t = IntArray(3); GLES20.glGenTextures(3, t, 0); camTex = t[0]; noise = t[1]; table = t[2]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, camTex); filter(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_CLAMP_TO_EDGE)
        val b = ByteBuffer.allocateDirect(512 * 512)
        repeat(512 * 512) { b.put(((Random.nextFloat() + Random.nextFloat() + Random.nextFloat()) / 3 * 255).toInt().toByte()) }
        b.position(0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, noise); filter(GLES20.GL_TEXTURE_2D, GLES20.GL_REPEAT)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE, 512, 512, 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, b)
        // only one film has a table; a second one would need its own texture
        FILMS.firstNotNullOfOrNull { it.table }?.let {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, table); filter(GLES20.GL_TEXTURE_2D, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB, STEPS * STEPS, STEPS, 0, GLES20.GL_RGB, GLES20.GL_UNSIGNED_BYTE, sideBySide(it))
        }
    }

    // from one square of red and green per step of blue below each other, to next to each other
    private fun sideBySide(t: ByteArray) = ByteBuffer.allocateDirect(t.size).apply {
        for (g in 0 until STEPS) for (b in 0 until STEPS) put(t, (b * STEPS + g) * STEPS * 3, STEPS * 3)
        position(0)
    }

    private fun current(s: EGLSurface) = check(EGL14.eglMakeCurrent(display, s, s, context)) { "EGL ${EGL14.eglGetError()}" }

    // A place for the camera to put its pictures. buffer: their size; across: the camera sits sideways in the phone
    fun open(bufferW: Int, bufferH: Int, sensor: Int, screen: Int, done: (Surface) -> Unit) = gl.post { guard {
        input?.run { setOnFrameAvailableListener(null); detachFromGLContext() }; input = null
        ready = false; first = true
        val t = SurfaceTexture(false).apply { attachToGLContext(camTex); setDefaultBufferSize(bufferW, bufferH) }
        val across = (sensor + screen) % 180 != 0
        w = (if (across) bufferH else bufferW).toFloat(); h = (if (across) bufferW else bufferH).toFloat(); turn = screen
        t.setOnFrameAvailableListener({ guard {
            if (input === t) { t.updateTexImage(); t.getTransformMatrix(st); ready = true; draw() }
        } }, gl)
        input = t
        done(Surface(t))
    } }
    fun close(s: Surface) { gl.post { s.release() } }

    fun redraw() { gl.post { guard { draw() } } }

    private fun camera(to: Target, size: Int, hh: Int, crop: Box, flip: Boolean) {
        to.use(size, hh); camera.use()
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, camTex)
        GLES20.glUniform1i(camera["tex"], 0); GLES20.glUniformMatrix4fv(camera["st"], 1, false, st, 0)
        val y = 1 - (crop.y + crop.h) / h; val ch = crop.h / h
        if (flip) GLES20.glUniform4f(camera["crop"], crop.x / w, y + ch, crop.w / w, -ch) else GLES20.glUniform4f(camera["crop"], crop.x / w, y, crop.w / w, ch)
        val a = Math.toRadians(turn.toDouble()); GLES20.glUniform2f(camera["turn"], cos(a).toFloat(), sin(a).toFloat())
        paint()
    }
    private fun shrink(from: Target, to: Target, ww: Int, hh: Int, squared: Float = 0f) {
        to.use(ww, hh); shrink.use(); from.bind(0); GLES20.glUniform1i(shrink["tex"], 0)
        GLES20.glUniform2f(shrink["px"], 1f / ww, 1f / hh); GLES20.glUniform1f(shrink["squared"], squared); paint()
    }

    private fun draw() {
        val out = window ?: return
        if (!ready || paused || held || W == 0) return
        val s = square(W.toFloat(), H.toFloat())
        fun size(across: Int) = max(1, (W * across / s.w).roundToInt()) to max(1, (H * across / s.w).roundToInt())
        val (sw, sh) = size(SCENE)
        camera(scene, sw, sh, seen(w, h, W.toFloat(), H.toFloat(), zoom), false)
        size(324).let { shrink(scene, low, it.first, it.second) }
        size(108).let { shrink(low, small, it.first, it.second) }
        size(27).let { shrink(small, dot, it.first, it.second, 1f) }
        size(108).let { shrink(dot, glow, it.first, it.second) }

        current(out)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glViewport(0, 0, W, H); look.use()
        scene.bind(0); glow.bind(1)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, noise)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, table)
        for ((i, k) in arrayOf("scene", "glow", "noise", "table").withIndex()) GLES20.glUniform1i(look[k], i)
        GLES20.glUniform4f(look["box"], s.x / W, s.y / H, s.w / W, s.h / H)
        val now = SystemClock.uptimeMillis()
        if (!still && now - shiftAt > GRAIN_MOVES) { shiftAt = now; shiftX = Random.nextFloat(); shiftY = Random.nextFloat() }
        GLES20.glUniform2f(look["shift"], shiftX, shiftY); GLES20.glUniform2f(look["split"], from, to)
        val two = arrayOf(FILMS[film], FILMS[next])
        fun colours(name: String, f: (Film) -> FloatArray) = GLES20.glUniform3fv(look[name], 2, FloatArray(6) { f(two[it / 3])[it % 3] / 255 }, 0)
        colours("blacks") { it.black }; colours("whites") { it.white }; colours("leaks") { it.leak }
        GLES20.glUniform4fv(look["look"], 2, two.flatMap { listOf(it.sat, it.edge, it.leakAlpha, it.curve) }.toFloatArray(), 0)
        GLES20.glUniform3fv(look["own"], 2, two.flatMap { listOf(if (it.table != null) 1f else 0f, it.glow, it.grain / 255) }.toFloatArray(), 0)
        GLES20.glUniform1f(look["grains"], GRAINS / 512f)
        paint()
        val shown = EGL14.eglSwapBuffers(display, out)
        current(idle)
        if (shown && first) { first = false; onFirstFrame() }
    }

    // The photo square as it is in the viewfinder right now, without film. Null if there is no picture.
    // Used when the phone is put away before the camera's own photo is ready.
    fun grab(done: (IntArray?) -> Unit) {
        val ok = gl.post {
            var px: IntArray? = null
            guard {
                if (ready && W > 0) {
                    camera(spare, SMALLEST, SMALLEST, shot(w, h, W.toFloat(), H.toFloat(), zoom), true)
                    val b = ByteBuffer.allocateDirect(SMALLEST * SMALLEST * 4).order(ByteOrder.BIG_ENDIAN)
                    GLES20.glReadPixels(0, 0, SMALLEST, SMALLEST, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b)
                    val v = IntArray(SMALLEST * SMALLEST); b.asIntBuffer().get(v)
                    for (i in v.indices) v[i] = v[i] ushr 8 or (255 shl 24)
                    px = v
                }
            }
            done(px)
        }
        if (!ok) done(null)
    }

    /* ---------- the view on screen ---------- */
    override fun onSurfaceTextureAvailable(t: SurfaceTexture, ww: Int, hh: Int) { gl.post { guard {
        window = EGL14.eglCreateWindowSurface(display, config, t, intArrayOf(EGL14.EGL_NONE), 0).takeIf { it != EGL14.EGL_NO_SURFACE }
        W = ww; H = hh; draw()
    } } }
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, ww: Int, hh: Int) { gl.post { W = ww; H = hh; guard { draw() } } }
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        gl.post { guard { window?.let { current(idle); EGL14.eglDestroySurface(display, it) } }; window = null; t.release() }
        return false
    }

    fun end() { gl.post {
        guard {
            input?.setOnFrameAvailableListener(null)
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            window?.let { EGL14.eglDestroySurface(display, it) }; window = null
            EGL14.eglDestroySurface(display, idle); EGL14.eglDestroyContext(display, context)
        }
        thread.quitSafely()
    } }

    /* ---------- small helpers ---------- */
    private fun paint() {
        GLES20.glEnableVertexAttribArray(0); GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }
    private fun floats(vararg f: Float) = ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(f); position(0) }
    private fun filter(kind: Int, wrap: Int) {
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR); GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_S, wrap); GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_T, wrap)
    }

    private inner class Target {
        private var tex = 0; private var buffer = 0; private var tw = 0; private var th = 0
        fun use(ww: Int, hh: Int) {
            if (tex == 0) {
                val a = IntArray(1); GLES20.glGenTextures(1, a, 0); tex = a[0]; GLES20.glGenFramebuffers(1, a, 0); buffer = a[0]
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex); filter(GLES20.GL_TEXTURE_2D, GLES20.GL_CLAMP_TO_EDGE)
            }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, buffer)
            if (tw != ww || th != hh) {
                tw = ww; th = hh
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, ww, hh, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0)
            }
            GLES20.glViewport(0, 0, ww, hh)
        }
        fun bind(unit: Int) { GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex) }
    }

    private class Program(fragment: String) {
        private val id = GLES20.glCreateProgram(); private val at = HashMap<String, Int>()
        init {
            for ((kind, code) in listOf(GLES20.GL_VERTEX_SHADER to Shaders.VERTEX, GLES20.GL_FRAGMENT_SHADER to fragment)) {
                val s = GLES20.glCreateShader(kind); GLES20.glShaderSource(s, code.trim()); GLES20.glCompileShader(s)
                val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
                check(ok[0] != 0) { GLES20.glGetShaderInfoLog(s) }
                GLES20.glAttachShader(id, s)
            }
            GLES20.glBindAttribLocation(id, 0, "at"); GLES20.glLinkProgram(id)
        }
        fun use() = GLES20.glUseProgram(id)
        operator fun get(name: String) = at.getOrPut(name) { GLES20.glGetUniformLocation(id, name) }
    }
}

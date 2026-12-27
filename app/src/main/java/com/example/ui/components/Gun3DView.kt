package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Small OpenGL viewer for assets/models/<name>.bin + .jpg on a transparent TextureView.
 * The .bin holds: vertex count, index count, then position/normal/uv floats and 16-bit indices.
 * It draws only when the angle, zoom or size changes.
 */
class Gun3DView(context: Context, private val model: String) :
    TextureView(context), TextureView.SurfaceTextureListener {

    @Volatile private var yaw = 0f
    @Volatile private var pitch = 0f
    @Volatile private var zoom = 1f
    private var renderer: Renderer? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun setPose(yaw: Float, pitch: Float, zoom: Float) {
        this.yaw = yaw
        this.pitch = pitch
        this.zoom = zoom
        renderer?.requestDraw()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        renderer = Renderer(surface, width, height).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderer?.resize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val old = renderer ?: return true
        renderer = null
        old.stop() // releases the surface on the GL thread
        return false
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private inner class Renderer(
        private val surface: SurfaceTexture,
        @Volatile private var width: Int,
        @Volatile private var height: Int
    ) {
        private val thread = HandlerThread("gun3d")
        private lateinit var handler: Handler
        private val pending = AtomicBoolean(false)

        private var display = EGL14.EGL_NO_DISPLAY
        private var eglContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface = EGL14.EGL_NO_SURFACE
        private var program = 0
        private var indexCount = 0
        private var radius = 1.25f
        private var tall = 1f
        private var ready = false

        fun start() {
            thread.start()
            handler = Handler(thread.looper)
            // A broken GPU driver should leave an empty box, not crash the game.
            handler.post { ready = runCatching { setUp() }.isSuccess }
            requestDraw()
        }

        fun resize(w: Int, h: Int) {
            width = w
            height = h
            requestDraw()
        }

        fun requestDraw() {
            if (pending.compareAndSet(false, true)) {
                handler.post {
                    pending.set(false)
                    if (ready) draw()
                }
            }
        }

        fun stop() {
            handler.post {
                ready = false
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
                    // Destroying the context also frees its buffers, texture and program.
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
                }
                surface.release()
                thread.quitSafely()
            }
        }

        private fun chooseConfig(samples: Int): EGLConfig? {
            val wanted = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0,
                EGL14.EGL_SAMPLES, samples,
                EGL14.EGL_NONE
            )
            val found = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, count, 0)
            return if (count[0] > 0) found[0] else null
        }

        private fun setUp() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1))
            val config = chooseConfig(4) ?: checkNotNull(chooseConfig(0))
            eglContext = EGL14.eglCreateContext(
                display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
            )
            eglSurface = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext))

            program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, compile(GLES20.GL_VERTEX_SHADER, VERTEX))
            GLES20.glAttachShader(program, compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT))
            GLES20.glLinkProgram(program)
            val linked = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
            check(linked[0] != 0)
            GLES20.glUseProgram(program)
            loadMesh()
            loadTexture()
        }

        private fun compile(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { GLES20.glGetShaderInfoLog(shader) }
            return shader
        }

        private fun loadMesh() {
            val bytes = context.assets.open("models/$model.bin").use { it.readBytes() }
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val vertexCount = data.int
            indexCount = data.int
            val vertexBytes = vertexCount * STRIDE
            // Furthest point from the centre, and the tallest it can look at the steepest tilt.
            var far = 0f
            var up = 0f
            for (i in 0 until vertexCount) {
                val at = 8 + i * STRIDE
                val x = data.getFloat(at)
                val y = data.getFloat(at + 4)
                val z = data.getFloat(at + 8)
                far = maxOf(far, kotlin.math.sqrt(x * x + y * y + z * z))
                up = maxOf(up, kotlin.math.abs(y) * 0.92f + kotlin.math.sqrt(x * x + z * z) * 0.39f)
            }
            radius = far
            tall = up
            val buffers = IntArray(2)
            GLES20.glGenBuffers(2, buffers, 0)

            fun upload(target: Int, buffer: Int, offset: Int, size: Int) {
                val part = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
                part.put(bytes, offset, size).position(0)
                GLES20.glBindBuffer(target, buffer)
                GLES20.glBufferData(target, size, part, GLES20.GL_STATIC_DRAW)
            }
            upload(GLES20.GL_ARRAY_BUFFER, buffers[0], 8, vertexBytes)
            upload(GLES20.GL_ELEMENT_ARRAY_BUFFER, buffers[1], 8 + vertexBytes, indexCount * 2)

            fun attribute(name: String, size: Int, offset: Int) {
                val location = GLES20.glGetAttribLocation(program, name)
                GLES20.glEnableVertexAttribArray(location)
                GLES20.glVertexAttribPointer(location, size, GLES20.GL_FLOAT, false, STRIDE, offset)
            }
            attribute("position", 3, 0)
            attribute("normal", 3, 12)
            attribute("uv", 2, 24)
        }

        private fun loadTexture() {
            val bitmap = context.assets.open("models/$model.jpg").use { BitmapFactory.decodeStream(it)!! }
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            bitmap.recycle()
        }

        private fun draw() {
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return
            val aspect = w.toFloat() / h
            GLES20.glViewport(0, 0, w, h)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            // The turned model reaches about 1.25 from its centre; this keeps it inside the view.
            // Same size for every gun, shrunk only if it could be cut off at full zoom (1.1).
            val scale = minOf(1f, 0.92f / (tall * 1.1f), 0.92f * aspect / (radius * 1.1f)) * zoom
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "yaw"), yaw)
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "pitch"), pitch)
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "scale"), scale / aspect, scale)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
            EGL14.eglSwapBuffers(display, eglSurface)
        }
    }

    private companion object {
        const val STRIDE = 32

        const val VERTEX = """
            attribute vec3 position;
            attribute vec3 normal;
            attribute vec2 uv;
            uniform float yaw;
            uniform float pitch;
            uniform vec2 scale;
            varying vec3 vNormal;
            varying vec2 vUv;
            vec3 turn(vec3 v) {
                float c = cos(yaw), s = sin(yaw);
                v = vec3(c * v.x + s * v.z, v.y, -s * v.x + c * v.z);
                c = cos(pitch); s = sin(pitch);
                return vec3(v.x, c * v.y - s * v.z, s * v.y + c * v.z);
            }
            void main() {
                vec3 p = turn(position);
                vNormal = turn(normal);
                vUv = uv;
                gl_Position = vec4(p.xy * scale, -p.z * 0.5, 1.0);
            }
        """

        const val FRAGMENT = """
            precision mediump float;
            uniform sampler2D skin;
            varying vec3 vNormal;
            varying vec2 vUv;
            void main() {
                vec3 n = normalize(vNormal);
                float light = abs(dot(n, normalize(vec3(0.4, 0.6, 0.7))));
                float rim = pow(1.0 - abs(n.z), 3.0);
                vec3 colour = texture2D(skin, vUv).rgb * (0.75 + 1.1 * light)
                    + vec3(pow(light, 16.0) * 0.35)
                    + rim * vec3(0.16, 0.47, 0.63);
                gl_FragColor = vec4(colour, 1.0);
            }
        """
    }
}

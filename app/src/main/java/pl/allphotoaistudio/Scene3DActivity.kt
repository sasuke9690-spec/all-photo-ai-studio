package pl.allphotoaistudio

import android.app.Activity
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Native OpenGL ES 2.0 primitive scene viewer and orbit editor. */
class Scene3DActivity : Activity() {
    private lateinit var surface: GLSurfaceView
    private lateinit var renderer: PrimitiveRenderer
    private var lastX = 0f
    private var lastY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderer = PrimitiveRenderer()
        surface = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> { lastX = event.x; lastY = event.y; true }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.x - lastX
                        val dy = event.y - lastY
                        lastX = event.x; lastY = event.y
                        renderer.rotate(dx * 0.6f, dy * 0.6f)
                        requestRender()
                        true
                    }
                    else -> true
                }
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF10141D.toInt())
            setPadding(12, 12, 12, 12)
        }
        root.addView(TextView(this).apply {
            text = "SCENE 3D — EDYTOR OBIEKTÓW"
            textSize = 21f
            setTextColor(-1)
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Przeciągaj palcem, aby obracać obiekt. Renderowanie działa natywnie przez OpenGL ES na GPU."
            textSize = 13f
            setTextColor(0xFFCDD4E0.toInt())
            setPadding(0, 6, 0, 8)
        }, wrap())
        root.addView(surface, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(Button(this).apply {
            text = "Sześcian"; isAllCaps = false
            setOnClickListener { renderer.setShape(0); surface.requestRender() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(Button(this).apply {
            text = "Piramida"; isAllCaps = false
            setOnClickListener { renderer.setShape(1); surface.requestRender() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(controls, wrap())
        root.addView(Button(this).apply {
            text = "Resetuj widok"; isAllCaps = false
            setOnClickListener { renderer.reset(); surface.requestRender() }
        }, wrap())
        root.addView(Button(this).apply {
            text = "Obracaj automatycznie: włącz / wyłącz"; isAllCaps = false
            setOnClickListener {
                renderer.toggleAutoRotate()
                surface.renderMode = if (renderer.isAutoRotate()) GLSurfaceView.RENDERMODE_CONTINUOUSLY
                    else GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
        }, wrap())
        root.addView(TextView(this).apply {
            text = "Zakres tej wersji: podgląd i obracanie podstawowych brył 3D. Import modeli OBJ/FBX/GLB, materiały PBR, rigging, animacja szkieletowa i eksport 3D są osobnymi modułami."
            textSize = 11f
            setTextColor(0xFFADB8CA.toInt())
            setPadding(2, 8, 2, 0)
        }, wrap())
        setContentView(root)
    }

    private fun wrap() = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)

    override fun onResume() { super.onResume(); surface.onResume() }
    override fun onPause() { surface.onPause(); super.onPause() }

    private class PrimitiveRenderer : GLSurfaceView.Renderer {
        private var program = 0
        private var shape = 0
        private var angleX = 18f
        private var angleY = -25f
        private var autoRotate = false
        private var lastFrameNs = 0L
        private var cubeBuffer: FloatBuffer? = null
        private var pyramidBuffer: FloatBuffer? = null
        private val projection = FloatArray(16)
        private val view = FloatArray(16)
        private val model = FloatArray(16)
        private val mv = FloatArray(16)
        private val mvp = FloatArray(16)
        private var positionHandle = 0
        private var colorHandle = 0
        private var matrixHandle = 0
        private val vertexShader = """
            attribute vec3 aPosition;
            attribute vec3 aColor;
            uniform mat4 uMvp;
            varying vec3 vColor;
            void main() { gl_Position = uMvp * vec4(aPosition, 1.0); vColor = aColor; }
        """.trimIndent()
        private val fragmentShader = """
            precision mediump float;
            varying vec3 vColor;
            void main() { gl_FragColor = vec4(vColor, 1.0); }
        """.trimIndent()

        fun rotate(dx: Float, dy: Float) { angleY += dx; angleX = (angleX + dy).coerceIn(-89f, 89f) }
        fun reset() { angleX = 18f; angleY = -25f }
        fun setShape(value: Int) { shape = value }
        fun toggleAutoRotate() { autoRotate = !autoRotate }
        fun isAutoRotate() = autoRotate

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            GLES20.glClearColor(0.035f, 0.055f, 0.09f, 1f)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            program = createProgram(vertexShader, fragmentShader)
            positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
            colorHandle = GLES20.glGetAttribLocation(program, "aColor")
            matrixHandle = GLES20.glGetUniformLocation(program, "uMvp")
            cubeBuffer = buffer(cubeVertices())
            pyramidBuffer = buffer(pyramidVertices())
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            GLES20.glViewport(0, 0, width, height)
            val ratio = width.toFloat() / height.coerceAtLeast(1)
            Matrix.perspectiveM(projection, 0, 48f, ratio, 0.1f, 100f)
        }

        override fun onDrawFrame(gl: GL10?) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            if (autoRotate) {
                val now = System.nanoTime()
                if (lastFrameNs != 0L) angleY += ((now - lastFrameNs) / 1_000_000_000f) * 28f
                lastFrameNs = now
            } else lastFrameNs = 0L

            Matrix.setLookAtM(view, 0, 0f, 0f, 4.2f, 0f, 0f, 0f, 0f, 1f, 0f)
            Matrix.setIdentityM(model, 0)
            Matrix.rotateM(model, 0, angleX, 1f, 0f, 0f)
            Matrix.rotateM(model, 0, angleY, 0f, 1f, 0f)
            Matrix.multiplyMM(mv, 0, view, 0, model, 0)
            Matrix.multiplyMM(mvp, 0, projection, 0, mv, 0)

            GLES20.glUseProgram(program)
            GLES20.glUniformMatrix4fv(matrixHandle, 1, false, mvp, 0)
            val data = if (shape == 0) cubeBuffer else pyramidBuffer
            data?.position(0)
            GLES20.glEnableVertexAttribArray(positionHandle)
            GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 24, data)
            data?.position(3)
            GLES20.glEnableVertexAttribArray(colorHandle)
            GLES20.glVertexAttribPointer(colorHandle, 3, GLES20.GL_FLOAT, false, 24, data)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, if (shape == 0) 36 else 18)
            GLES20.glDisableVertexAttribArray(positionHandle)
            GLES20.glDisableVertexAttribArray(colorHandle)
        }

        private fun createProgram(vs: String, fs: String): Int {
            fun shader(type: Int, source: String): Int {
                val id = GLES20.glCreateShader(type)
                GLES20.glShaderSource(id, source)
                GLES20.glCompileShader(id)
                val ok = IntArray(1)
                GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, ok, 0)
                check(ok[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(id) }
                return id
            }
            val v = shader(GLES20.GL_VERTEX_SHADER, vs)
            val f = shader(GLES20.GL_FRAGMENT_SHADER, fs)
            val id = GLES20.glCreateProgram()
            GLES20.glAttachShader(id, v); GLES20.glAttachShader(id, f)
            GLES20.glLinkProgram(id)
            val ok = IntArray(1)
            GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, ok, 0)
            check(ok[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(id) }
            GLES20.glDeleteShader(v); GLES20.glDeleteShader(f)
            return id
        }

        private fun buffer(values: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(values); position(0)
            }

        private fun cubeVertices(): FloatArray {
            val out = ArrayList<Float>(36 * 6)
            fun face(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, color: FloatArray) {
                listOf(a,b,c,a,c,d).forEach { p -> p.forEach { out.add(it) }; color.forEach { out.add(it) } }
            }
            face(floatArrayOf(-1f,-1f,1f), floatArrayOf(1f,-1f,1f), floatArrayOf(1f,1f,1f), floatArrayOf(-1f,1f,1f), floatArrayOf(1f,.25f,.2f))
            face(floatArrayOf(1f,-1f,-1f), floatArrayOf(-1f,-1f,-1f), floatArrayOf(-1f,1f,-1f), floatArrayOf(1f,1f,-1f), floatArrayOf(.2f,.65f,1f))
            face(floatArrayOf(-1f,1f,1f), floatArrayOf(1f,1f,1f), floatArrayOf(1f,1f,-1f), floatArrayOf(-1f,1f,-1f), floatArrayOf(.3f,1f,.5f))
            face(floatArrayOf(-1f,-1f,-1f), floatArrayOf(1f,-1f,-1f), floatArrayOf(1f,-1f,1f), floatArrayOf(-1f,-1f,1f), floatArrayOf(1f,.75f,.2f))
            face(floatArrayOf(1f,-1f,1f), floatArrayOf(1f,-1f,-1f), floatArrayOf(1f,1f,-1f), floatArrayOf(1f,1f,1f), floatArrayOf(.8f,.3f,1f))
            face(floatArrayOf(-1f,-1f,-1f), floatArrayOf(-1f,-1f,1f), floatArrayOf(-1f,1f,1f), floatArrayOf(-1f,1f,-1f), floatArrayOf(.2f,.9f,.95f))
            return out.toFloatArray()
        }

        private fun pyramidVertices(): FloatArray {
            val out = ArrayList<Float>(18 * 6)
            val apex = floatArrayOf(0f, 1.35f, 0f)
            val a = floatArrayOf(-1f,-1f,1f)
            val b = floatArrayOf(1f,-1f,1f)
            val c = floatArrayOf(1f,-1f,-1f)
            val d = floatArrayOf(-1f,-1f,-1f)
            fun tri(p: FloatArray, q: FloatArray, r: FloatArray, color: FloatArray) {
                listOf(p,q,r).forEach { v -> v.forEach { out.add(it) }; color.forEach { out.add(it) } }
            }
            tri(a,b,apex,floatArrayOf(1f,.25f,.2f))
            tri(b,c,apex,floatArrayOf(.2f,.7f,1f))
            tri(c,d,apex,floatArrayOf(.3f,1f,.5f))
            tri(d,a,apex,floatArrayOf(1f,.75f,.2f))
            tri(a,d,c,floatArrayOf(.7f,.4f,1f))
            tri(a,c,b,floatArrayOf(.7f,.4f,1f))
            return out.toFloatArray()
        }
    }
}

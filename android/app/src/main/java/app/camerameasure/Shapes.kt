package app.camerameasure

import android.opengl.GLES11Ext
import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal fun floatBuffer(size: Int): FloatBuffer =
    ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

internal fun buildProgram(vertex: String, fragment: String): Int {
    val program = GLES20.glCreateProgram()
    for ((type, source) in listOf(GLES20.GL_VERTEX_SHADER to vertex, GLES20.GL_FRAGMENT_SHADER to fragment)) {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { "Shader failed: ${GLES20.glGetShaderInfoLog(shader)}" }
        GLES20.glAttachShader(program, shader)
    }
    GLES20.glLinkProgram(program)
    return program
}

/** Draws the camera image behind everything else. */
class CameraBackground {
    val textureId: Int
    private val program = buildProgram(
        "attribute vec2 p; attribute vec2 t; varying vec2 v; void main() { gl_Position = vec4(p, 0.0, 1.0); v = t; }",
        "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 v; " +
            "uniform samplerExternalOES s; void main() { gl_FragColor = texture2D(s, v); }",
    )
    private val position = GLES20.glGetAttribLocation(program, "p")
    private val texture = GLES20.glGetAttribLocation(program, "t")

    val corners: FloatBuffer = floatBuffer(8).apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).rewind()
    }
    val textureCorners: FloatBuffer = floatBuffer(8)

    init {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        textureId = ids[0]
        val target = GLES11Ext.GL_TEXTURE_EXTERNAL_OES
        GLES20.glBindTexture(target, textureId)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
    }

    fun draw() {
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, corners.rewind())
        GLES20.glVertexAttribPointer(texture, 2, GLES20.GL_FLOAT, false, 0, textureCorners.rewind())
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glEnableVertexAttribArray(texture)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
        GLES20.glDisableVertexAttribArray(texture)
    }
}

/** Draws flat lines and rings, positioned in screen pixels. */
class ShapeRenderer {
    private val program = buildProgram(
        "attribute vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }",
        "precision mediump float; uniform vec4 c; void main() { gl_FragColor = c; }",
    )
    private val position = GLES20.glGetAttribLocation(program, "p")
    private val color = GLES20.glGetUniformLocation(program, "c")
    private val vertices = floatBuffer((SEGMENTS + 1) * 4)
    private var width = 1f
    private var height = 1f

    fun begin(width: Int, height: Int) {
        this.width = width.toFloat()
        this.height = height.toFloat()
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(position)
        vertices.clear()
    }

    fun end() = GLES20.glDisableVertexAttribArray(position)

    fun line(line: ScreenLine, thickness: Float, rgba: FloatArray) {
        val (a, b) = line
        val length = hypot(b.x - a.x, b.y - a.y)
        if (length < 0.5f) return
        val nx = -(b.y - a.y) / length * thickness / 2f
        val ny = (b.x - a.x) / length * thickness / 2f
        add(a.x + nx, a.y + ny)
        add(a.x - nx, a.y - ny)
        add(b.x + nx, b.y + ny)
        add(b.x - nx, b.y - ny)
        flush(rgba)
    }

    /** A solid disc when [inner] is 0. */
    fun ring(center: ScreenPoint, inner: Float, outer: Float, rgba: FloatArray) {
        for (i in 0..SEGMENTS) {
            val angle = i * 2.0 * Math.PI / SEGMENTS
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            add(center.x + dx * outer, center.y + dy * outer)
            add(center.x + dx * inner, center.y + dy * inner)
        }
        flush(rgba)
    }

    private fun add(x: Float, y: Float) {
        vertices.put(x / width * 2f - 1f)
        vertices.put(1f - y / height * 2f)
    }

    private fun flush(rgba: FloatArray) {
        val count = vertices.position() / 2
        vertices.flip()
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, vertices)
        GLES20.glUniform4fv(color, 1, rgba, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, count)
        vertices.clear()
    }

    private companion object {
        const val SEGMENTS = 40
    }
}

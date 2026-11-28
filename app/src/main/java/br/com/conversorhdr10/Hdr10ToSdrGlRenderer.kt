package br.com.conversorhdr10

import android.opengl.GLES11Ext
import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Draws one decoder-provided external OES texture through the HDR10 → SDR shader.
 *
 * All methods must be called on the thread where the caller's EGL context is current.
 * This class does not create an EGL context, decoder SurfaceTexture, encoder surface,
 * or muxer. The caller must also verify that the sampled texture really contains
 * PQ-encoded Rec.2020 RGB; Android may perform color conversion on the Surface path.
 */
class Hdr10ToSdrGlRenderer : AutoCloseable {
    private val program = Hdr10ToSdrShader.createProgram()
    private val positionBuffer = floatBuffer(
        floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    )
    private val textureBuffer = floatBuffer(
        floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
    )

    private val positionLocation = GLES20.glGetAttribLocation(program, "aPosition")
    private val texCoordLocation = GLES20.glGetAttribLocation(program, "aTexCoord")
    private val textureLocation = GLES20.glGetUniformLocation(program, "uTexture")
    private val textureMatrixLocation = GLES20.glGetUniformLocation(program, "uTextureMatrix")
    private val sdrWhiteLocation = GLES20.glGetUniformLocation(program, "uSdrWhiteNits")
    private val hdrWhiteLocation = GLES20.glGetUniformLocation(program, "uHdrWhiteNits")
    private var released = false

    init {
        check(positionLocation >= 0 && texCoordLocation >= 0) {
            "Atributos de vértice do shader não encontrados."
        }
        check(
            textureLocation >= 0 && textureMatrixLocation >= 0 &&
                sdrWhiteLocation >= 0 && hdrWhiteLocation >= 0
        ) { "Uniformes do shader HDR10 → SDR não encontrados." }
    }

    /**
     * Renders one frame into the currently bound EGL draw surface.
     * textureTransform must be the 4x4 matrix supplied by SurfaceTexture.
     */
    fun draw(
        externalTextureId: Int,
        textureTransform: FloatArray,
        outputWidth: Int,
        outputHeight: Int,
        sdrWhiteNits: Float = 100f,
        hdrWhiteNits: Float = 1000f
    ) {
        check(!released) { "Renderer já foi liberado." }
        require(externalTextureId > 0) { "ID de textura externa inválido." }
        require(textureTransform.size == 16) { "A matriz de textura deve conter 16 valores." }
        require(outputWidth > 0 && outputHeight > 0) { "Dimensões de saída inválidas." }
        require(sdrWhiteNits > 0f && hdrWhiteNits > 0f) { "Luminância de referência inválida." }

        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(program)

        positionBuffer.position(0)
        textureBuffer.position(0)
        GLES20.glEnableVertexAttribArray(positionLocation)
        GLES20.glEnableVertexAttribArray(texCoordLocation)
        GLES20.glVertexAttribPointer(
            positionLocation, 2, GLES20.GL_FLOAT, false, 0, positionBuffer
        )
        GLES20.glVertexAttribPointer(
            texCoordLocation, 2, GLES20.GL_FLOAT, false, 0, textureBuffer
        )

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, externalTextureId)
        GLES20.glUniform1i(textureLocation, 0)
        GLES20.glUniformMatrix4fv(textureMatrixLocation, 1, false, textureTransform, 0)
        GLES20.glUniform1f(sdrWhiteLocation, sdrWhiteNits)
        GLES20.glUniform1f(hdrWhiteLocation, hdrWhiteNits)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(positionLocation)
        GLES20.glDisableVertexAttribArray(texCoordLocation)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
        GLES20.glUseProgram(0)
    }

    override fun close() {
        if (!released) {
            GLES20.glDeleteProgram(program)
            released = true
        }
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(values); position(0) }
}

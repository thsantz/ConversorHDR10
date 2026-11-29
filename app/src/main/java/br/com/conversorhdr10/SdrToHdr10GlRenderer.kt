package br.com.conversorhdr10

import android.opengl.GLES11Ext
import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Draws one BT.709 SDR decoder OES frame as PQ/Rec.2020 into the current EGL surface.
 * Must be used and closed on the thread owning the current GL context.
 */
class SdrToHdr10GlRenderer : AutoCloseable {
    private val program = SdrToHdr10Shader.createProgram()
    private val positionBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val textureBuffer = floatBuffer(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
    private val positionLocation = GLES20.glGetAttribLocation(program, "aPosition")
    private val texCoordLocation = GLES20.glGetAttribLocation(program, "aTexCoord")
    private val textureLocation = GLES20.glGetUniformLocation(program, "uTexture")
    private val matrixLocation = GLES20.glGetUniformLocation(program, "uTextureMatrix")
    private val whiteLocation = GLES20.glGetUniformLocation(program, "uSdrWhiteNits")
    private var released = false

    init {
        check(positionLocation >= 0 && texCoordLocation >= 0) { "Atributos do shader SDR → HDR10 não encontrados." }
        check(textureLocation >= 0 && matrixLocation >= 0 && whiteLocation >= 0) {
            "Uniformes do shader SDR → HDR10 não encontrados."
        }
    }

    fun draw(
        externalTextureId: Int,
        textureTransform: FloatArray,
        outputWidth: Int,
        outputHeight: Int,
        sdrWhiteNits: Float = 203f
    ) {
        check(!released) { "Renderer já foi liberado." }
        require(externalTextureId > 0) { "ID de textura externa inválido." }
        require(textureTransform.size == 16) { "A matriz de textura deve conter 16 valores." }
        require(outputWidth > 0 && outputHeight > 0) { "Dimensões de saída inválidas." }
        require(sdrWhiteNits in 1f..10000f) { "Branco SDR deve estar entre 1 e 10000 nits." }

        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUseProgram(program)
        positionBuffer.position(0)
        textureBuffer.position(0)
        GLES20.glEnableVertexAttribArray(positionLocation)
        GLES20.glEnableVertexAttribArray(texCoordLocation)
        GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, positionBuffer)
        GLES20.glVertexAttribPointer(texCoordLocation, 2, GLES20.GL_FLOAT, false, 0, textureBuffer)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, externalTextureId)
        GLES20.glUniform1i(textureLocation, 0)
        GLES20.glUniformMatrix4fv(matrixLocation, 1, false, textureTransform, 0)
        GLES20.glUniform1f(whiteLocation, sdrWhiteNits)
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

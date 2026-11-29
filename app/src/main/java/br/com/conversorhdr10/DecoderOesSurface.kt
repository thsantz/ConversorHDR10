package br.com.conversorhdr10

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.view.Surface
import android.os.Handler
import android.os.Build
import java.util.concurrent.atomic.AtomicBoolean

/**
 * External OES texture and SurfaceTexture bridge for a MediaCodec decoder.
 * Construct on the GL thread with a current EGL context. Configure the decoder
 * with decoderSurface, then latch frames on the GL thread before rendering.
 * Pass a Handler bound to the GL thread when registering the frame listener.
 */
class DecoderOesSurface(width: Int, height: Int) : AutoCloseable {
    val textureId: Int
    val surfaceTexture: SurfaceTexture
    val decoderSurface: Surface
    private val released = AtomicBoolean(false)

    /**
     * Dataspace reported by SurfaceTexture for the most recently latched frame.
     * Available on Android 13 (API 33) and newer; null on older versions.
     *
     * This is diagnostic metadata, not proof that the decoder preserved the
     * original bit depth or that the RGB texture is still in the source encoding.
     */
    var lastDataSpace: Int? = null
        private set

    init {
        require(width > 0 && height > 0) { "Dimensões do decoder inválidas." }
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        check(textures[0] != 0) { "Não foi possível criar a textura OES." }
        textureId = textures[0]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        surfaceTexture = try {
            SurfaceTexture(textureId).apply { setDefaultBufferSize(width, height) }
        } catch (error: Throwable) {
            GLES20.glDeleteTextures(1, textures, 0)
            throw error
        }
        decoderSurface = Surface(surfaceTexture)
    }

    fun setOnFrameAvailableListener(
        listener: SurfaceTexture.OnFrameAvailableListener?,
        handler: Handler? = null
    ) {
        check(!released.get()) { "SurfaceTexture já foi liberada." }
        surfaceTexture.setOnFrameAvailableListener(listener, handler)
    }

    /** Latch the newest decoded frame and populate the SurfaceTexture sampling matrix. */
    fun updateTexImage(matrix: FloatArray): Long {
        check(!released.get()) { "SurfaceTexture já foi liberada." }
        require(matrix.size == 16) { "A matriz de transformação deve conter 16 valores." }
        surfaceTexture.updateTexImage()
        surfaceTexture.getTransformMatrix(matrix)
        lastDataSpace = if (Build.VERSION.SDK_INT >= 33) {
            surfaceTexture.getDataSpace()
        } else {
            null
        }
        return surfaceTexture.timestamp
    }

    /** Must be called on the GL thread while the owning EGL context is current. */
    override fun close() {
        if (released.compareAndSet(false, true)) {
            decoderSurface.release()
            surfaceTexture.release()
            GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
        }
    }
}

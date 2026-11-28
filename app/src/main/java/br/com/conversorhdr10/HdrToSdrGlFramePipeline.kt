package br.com.conversorhdr10

/**
 * Connects the decoder OES texture, HDR10 → SDR renderer and encoder EGL surface
 * for one already-decoded frame at a time.
 *
 * This is a GL frame bridge, not a complete transcoder: MediaExtractor/MediaCodec
 * feeding, encoder draining, audio muxing, EOS, cancellation and output validation
 * remain the responsibility of a future orchestration layer.
 *
 * Construct and call on one dedicated GL thread. The decoder texture must have
 * been created while the encoder EGL context is current (after makeCurrent()).
 */
class HdrToSdrGlFramePipeline(
    private val decoder: DecoderOesSurface,
    private val encoderEgl: EncoderEglSurface,
    private val renderer: Hdr10ToSdrGlRenderer,
    private val outputWidth: Int,
    private val outputHeight: Int,
    private val sdrWhiteNits: Float = 100f,
    private val hdrWhiteNits: Float = 1000f
) {
    private val textureMatrix = FloatArray(16)

    init {
        require(outputWidth > 0 && outputHeight > 0) { "Dimensões de saída inválidas." }
        require(sdrWhiteNits > 0f && hdrWhiteNits > 0f) { "Luminância de referência inválida." }
    }

    /**
     * Latches the most recently delivered decoder frame, renders it and swaps the
     * encoder input surface. Call only after the decoder released an output buffer
     * with render=true and SurfaceTexture signaled frame availability.
     *
     * Returns the source presentation timestamp in nanoseconds.
     */
    fun renderLatestFrame(): Long {
        encoderEgl.makeCurrent()
        val presentationTimeNs = decoder.updateTexImage(textureMatrix)
        renderer.draw(
            externalTextureId = decoder.textureId,
            textureTransform = textureMatrix,
            outputWidth = outputWidth,
            outputHeight = outputHeight,
            sdrWhiteNits = sdrWhiteNits,
            hdrWhiteNits = hdrWhiteNits
        )
        encoderEgl.setPresentationTime(presentationTimeNs)
        check(encoderEgl.swapBuffers()) { "Não foi possível enviar o quadro ao encoder." }
        return presentationTimeNs
    }
}

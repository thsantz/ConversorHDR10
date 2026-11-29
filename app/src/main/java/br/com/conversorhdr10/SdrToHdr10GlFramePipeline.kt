package br.com.conversorhdr10

/**
 * One-frame SDR BT.709 -> HDR10 PQ/Rec.2020 GPU bridge.
 *
 * The caller feeds decoded frames to DecoderOesSurface, waits for frame
 * availability, invokes renderLatestFrame(), and drains Hdr10HevcEncoder.
 * This is not yet a complete file transcoder: extraction/decoder orchestration,
 * audio passthrough, muxing, cancellation and output verification remain external.
 *
 * Construct and call on the dedicated GL thread.
 */
class SdrToHdr10GlFramePipeline(
    private val decoder: DecoderOesSurface,
    private val encoderEgl: EncoderEglSurface,
    private val renderer: SdrToHdr10GlRenderer,
    private val outputWidth: Int,
    private val outputHeight: Int,
    private val sdrWhiteNits: Float = 203f
) {
    private val textureMatrix = FloatArray(16)

    init {
        require(outputWidth > 0 && outputHeight > 0) { "Dimensões de saída inválidas." }
        require(sdrWhiteNits in 1f..10000f) { "Branco SDR deve estar entre 1 e 10000 nits." }
    }

    /**
     * Latches latest decoder frame, transforms to PQ and submits to encoder Surface.
     * Returns source presentation timestamp in nanoseconds.
     */
    fun renderLatestFrame(): Long {
        encoderEgl.makeCurrent()
        val timestampNs = decoder.updateTexImage(textureMatrix)
        renderer.draw(
            externalTextureId = decoder.textureId,
            textureTransform = textureMatrix,
            outputWidth = outputWidth,
            outputHeight = outputHeight,
            sdrWhiteNits = sdrWhiteNits
        )
        encoderEgl.setPresentationTime(timestampNs)
        check(encoderEgl.swapBuffers()) { "Não foi possível enviar o quadro HDR10 ao encoder." }
        return timestampNs
    }
}

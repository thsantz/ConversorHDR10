package br.com.conversorhdr10

import android.media.MediaCodec

/**
 * Releases decoded output buffers to a decoder Surface without copying pixel data
 * to CPU memory. The SurfaceTexture callback and GL latching are handled by the
 * caller; this helper releases at most one output buffer per call.
 *
 * Call on the decoder's worker thread and keep draining while feeding input.
 */
class DecoderSurfaceOutputDrainer(
    private val decoder: MediaCodec
) {
    sealed interface DrainResult {
        data object TryAgain : DrainResult
        data class FormatChanged(val format: android.media.MediaFormat) : DrainResult
        data class FrameReleased(
            val presentationTimeUs: Long,
            val endOfStreamAfterFrame: Boolean
        ) : DrainResult
        data object EndOfStream : DrainResult
    }

    private var outputEosSeen = false

    fun drainOneOutput(timeoutUs: Long = 0L): DrainResult {
        if (outputEosSeen) return DrainResult.EndOfStream
        require(timeoutUs >= 0L) { "Timeout inválido." }

        val info = MediaCodec.BufferInfo()
        return when (val index = decoder.dequeueOutputBuffer(info, timeoutUs)) {
            MediaCodec.INFO_TRY_AGAIN_LATER,
            MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> DrainResult.TryAgain

            MediaCodec.INFO_OUTPUT_FORMAT_CHANGED ->
                DrainResult.FormatChanged(decoder.outputFormat)

            else -> {
                check(index >= 0) { "Código inesperado do decoder: $index" }
                val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val hasFrame = info.size > 0
                decoder.releaseOutputBuffer(index, hasFrame)

                if (eos) outputEosSeen = true
                if (hasFrame) {
                    DrainResult.FrameReleased(
                        presentationTimeUs = info.presentationTimeUs,
                        endOfStreamAfterFrame = eos
                    )
                } else if (eos) {
                    DrainResult.EndOfStream
                } else {
                    DrainResult.TryAgain
                }
            }
        }
    }

    val isEndOfStreamSeen: Boolean
        get() = outputEosSeen
}

package br.com.conversorhdr10

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.view.Surface
import java.nio.ByteBuffer

/**
 * Surface-input AVC encoder for SDR output.
 *
 * All methods must be called from one dedicated worker thread. The caller owns
 * muxing and must release every Output.Buffer with releaseOutputBuffer after
 * consuming its data. This class does not perform tone mapping or write a file.
 */
class SdrAvcEncoder private constructor(
    private val codec: MediaCodec,
    val inputSurface: Surface
) : AutoCloseable {
    private var released = false
    private var inputEosSignaled = false

    sealed interface Output {
        data object TryAgain : Output
        data class FormatChanged(val format: MediaFormat) : Output
        data class Buffer(
            val index: Int,
            val info: BufferInfo,
            val data: ByteBuffer?
        ) : Output
    }

    data class BufferInfo(
        val offset: Int,
        val size: Int,
        val presentationTimeUs: Long,
        val flags: Int
    ) {
        val isCodecConfig: Boolean
            get() = flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
        val isEndOfStream: Boolean
            get() = flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0

        /** Creates the platform metadata object expected by MediaMuxer.writeSampleData. */
        fun toMediaCodecBufferInfo(): MediaCodec.BufferInfo =
            MediaCodec.BufferInfo().apply {
                set(offset, size, presentationTimeUs, flags)
            }
    }

    /** Dequeue one encoder event. Release returned buffers after muxing. */
    fun dequeueOutput(timeoutUs: Long = 10_000L): Output {
        check(!released) { "Encoder já foi liberado." }
        require(timeoutUs >= 0L) { "Timeout inválido." }
        val info = MediaCodec.BufferInfo()
        return when (val index = codec.dequeueOutputBuffer(info, timeoutUs)) {
            MediaCodec.INFO_TRY_AGAIN_LATER -> Output.TryAgain
            MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Output.FormatChanged(codec.outputFormat)
            MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Output.TryAgain
            else -> {
                check(index >= 0) { "Código inesperado do MediaCodec: $index" }
                val source = codec.getOutputBuffer(index)
                val data = source?.duplicate()?.apply {
                    position(info.offset)
                    limit(info.offset + info.size)
                }?.slice()
                val copiedInfo = BufferInfo(
                    offset = 0,
                    size = info.size,
                    presentationTimeUs = info.presentationTimeUs,
                    flags = info.flags
                )
                Output.Buffer(index, copiedInfo, data)
            }
        }
    }

    fun releaseOutputBuffer(index: Int) {
        check(!released) { "Encoder já foi liberado." }
        codec.releaseOutputBuffer(index, false)
    }

    fun signalEndOfInputStream() {
        check(!released) { "Encoder já foi liberado." }
        check(!inputEosSignaled) { "Fim do fluxo de entrada já foi sinalizado." }
        codec.signalEndOfInputStream()
        inputEosSignaled = true
    }

    override fun close() {
        if (released) return
        released = true
        runCatching { codec.stop() }
        runCatching { inputSurface.release() }
        codec.release()
    }

    companion object {
        /**
         * Finds an AVC encoder advertising surface input and the requested
         * dimensions/frame rate, then configures and starts it.
         */
        fun create(
            width: Int,
            height: Int,
            frameRate: Int,
            bitRate: Int,
            iFrameIntervalSeconds: Int = 2
        ): SdrAvcEncoder {
            val format = SdrEncoderFormat.create(
                width, height, frameRate, bitRate, iFrameIntervalSeconds
            )
            val codecInfo = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .firstOrNull { info ->
                    if (!info.isEncoder ||
                        !info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
                    ) return@firstOrNull false

                    val caps = runCatching {
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    }.getOrNull() ?: return@firstOrNull false

                    val surfaceInput = caps.colorFormats.contains(
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                    )
                    val sizeAndRate = runCatching {
                        caps.videoCapabilities?.let {
                            it.areSizeAndRateSupported(width, height, frameRate.toDouble()) ||
                                it.areSizeAndRateSupported(height, width, frameRate.toDouble())
                        } ?: false
                    }.getOrDefault(false)
                    surfaceInput && sizeAndRate
                } ?: throw IllegalStateException(
                    "Nenhum encoder AVC com entrada Surface suporta ${width}x${height} a ${frameRate} fps."
                )

            val codec = MediaCodec.createByCodecName(codecInfo.name)
            var surface: Surface? = null
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = codec.createInputSurface()
                codec.start()
                return SdrAvcEncoder(codec, surface)
            } catch (failure: Throwable) {
                runCatching { codec.stop() }
                surface?.release()
                codec.release()
                throw failure
            }
        }
    }
}

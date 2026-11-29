package br.com.conversorhdr10

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.view.Surface
import java.nio.ByteBuffer

/**
 * Surface-input HEVC Main 10 encoder wrapper.
 *
 * This configures the codec only. The caller must feed frames through a
 * correctly negotiated 10-bit/PQ EGL surface, drain every output buffer,
 * mux the resulting track, and validate the final bitstream and metadata.
 * All methods must run on one dedicated worker thread.
 */
class Hdr10HevcEncoder private constructor(
    private val codec: MediaCodec,
    val inputSurface: Surface,
    val codecName: String
) : AutoCloseable {
    private var released = false
    private var inputEosSignaled = false

    sealed interface Output {
        data object TryAgain : Output
        data class FormatChanged(val format: MediaFormat) : Output
        data class Buffer(
            val index: Int,
            val info: MediaCodec.BufferInfo,
            val data: ByteBuffer?
        ) : Output
    }

    fun dequeueOutput(timeoutUs: Long = 10_000L): Output {
        check(!released) { "Encoder HEVC já foi liberado." }
        require(timeoutUs >= 0L) { "Timeout inválido." }
        val info = MediaCodec.BufferInfo()
        return when (val index = codec.dequeueOutputBuffer(info, timeoutUs)) {
            MediaCodec.INFO_TRY_AGAIN_LATER,
            MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Output.TryAgain
            MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Output.FormatChanged(codec.outputFormat)
            else -> {
                check(index >= 0) { "Código inesperado do MediaCodec: $index" }
                val source = codec.getOutputBuffer(index)
                val data = source?.duplicate()?.apply {
                    position(info.offset)
                    limit(info.offset + info.size)
                }?.slice()
                val copiedInfo = MediaCodec.BufferInfo().apply {
                    set(0, info.size, info.presentationTimeUs, info.flags)
                }
                Output.Buffer(index, copiedInfo, data)
            }
        }
    }

    fun releaseOutputBuffer(index: Int) {
        check(!released) { "Encoder HEVC já foi liberado." }
        codec.releaseOutputBuffer(index, false)
    }

    fun signalEndOfInputStream() {
        check(!released) { "Encoder HEVC já foi liberado." }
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
        fun create(
            width: Int,
            height: Int,
            frameRate: Int,
            bitRate: Int,
            iFrameIntervalSeconds: Int = 2
        ): Hdr10HevcEncoder {
            val format = Hdr10HevcEncoderFormat.create(
                width, height, frameRate, bitRate, iFrameIntervalSeconds
            )
            val codecInfo = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .firstOrNull { info ->
                    if (!info.isEncoder ||
                        !info.supportedTypes.any {
                            it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
                        }
                    ) return@firstOrNull false

                    val caps = runCatching {
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC)
                    }.getOrNull() ?: return@firstOrNull false
                    val hasMain10 = caps.profileLevels.any {
                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                    }
                    val surfaceInput = caps.colorFormats.contains(
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                    )
                    val sizeAndRate = runCatching {
                        caps.videoCapabilities?.let {
                            it.areSizeAndRateSupported(width, height, frameRate.toDouble()) ||
                                it.areSizeAndRateSupported(height, width, frameRate.toDouble())
                        } ?: false
                    }.getOrDefault(false)
                    hasMain10 && surfaceInput && sizeAndRate
                } ?: throw IllegalStateException(
                    "Nenhum encoder HEVC Main 10 com entrada Surface suporta " +
                        "${width}x${height} a ${frameRate} fps."
                )

            val codec = MediaCodec.createByCodecName(codecInfo.name)
            var surface: Surface? = null
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = codec.createInputSurface()
                codec.start()
                return Hdr10HevcEncoder(codec, surface, codecInfo.name)
            } catch (failure: Throwable) {
                runCatching { codec.stop() }
                surface?.release()
                codec.release()
                throw failure
            }
        }
    }
}

package br.com.conversorhdr10

import android.media.MediaFormat

/**
 * Connects HEVC Main 10 encoder output events to an MP4 muxer.
 *
 * An optional audio track is registered before video output format arrives.
 * The video track is added on INFO_OUTPUT_FORMAT_CHANGED; the muxer starts
 * only after all expected tracks have been registered. Encoded buffers are
 * written unless empty or codec-config, and are always released.
 *
 * Call every method on the same dedicated worker thread as the encoder/muxer.
 * This bridge does not feed GPU frames, copy audio, or validate HDR10 output.
 */
class Hdr10HevcMuxerBridge(
    private val encoder: Hdr10HevcEncoder,
    private val muxer: Mp4MuxerSession,
    audioFormat: MediaFormat? = null
) {
    sealed interface DrainResult {
        data object TryAgain : DrainResult
        data object MuxerStarted : DrainResult
        data object SampleWritten : DrainResult
        data object BufferSkipped : DrainResult
        data object EndOfStream : DrainResult
    }

    private val gate = MuxerStartGate(expectsAudio = audioFormat != null)
    private var videoTrackIndex: Int? = null
    private var audioTrackIndex: Int? = null
    private var outputEosSeen = false

    init {
        if (audioFormat != null) {
            audioTrackIndex = muxer.addTrack(audioFormat)
            gate.registerAudioFormat()
        }
    }

    /** Audio passthrough may use this index after [isMuxerStarted] is true. */
    val registeredAudioTrackIndex: Int?
        get() = audioTrackIndex

    val isMuxerStarted: Boolean
        get() = gate.state == MuxerStartGate.State.STARTED

    val isEndOfStreamSeen: Boolean
        get() = outputEosSeen

    /** Drains one HEVC output event and writes/releases any returned buffer. */
    fun drainOneOutput(timeoutUs: Long = 10_000L): DrainResult {
        check(!outputEosSeen) { "O encoder HEVC já sinalizou fim do fluxo." }

        return when (val output = encoder.dequeueOutput(timeoutUs)) {
            Hdr10HevcEncoder.Output.TryAgain -> DrainResult.TryAgain

            is Hdr10HevcEncoder.Output.FormatChanged -> {
                check(videoTrackIndex == null) {
                    "O encoder HEVC anunciou mudança de formato mais de uma vez."
                }
                videoTrackIndex = muxer.addTrack(output.format)
                gate.registerVideoFormat()
                check(gate.isReadyToStart) {
                    "O muxer ainda aguarda o registro de todas as faixas."
                }
                muxer.start()
                gate.markStarted()
                DrainResult.MuxerStarted
            }

            is Hdr10HevcEncoder.Output.Buffer -> {
                try {
                    val info = output.info
                    val shouldWrite = info.size > 0 &&
                        info.flags and android.media.MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                    if (shouldWrite) {
                        check(isMuxerStarted) {
                            "O encoder HEVC entregou amostra antes do início do muxer."
                        }
                        val trackIndex = checkNotNull(videoTrackIndex)
                        val data = checkNotNull(output.data) {
                            "O encoder HEVC retornou dados nulos para uma amostra não vazia."
                        }
                        muxer.writeSample(trackIndex, data, info)
                    }
                    if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputEosSeen = true
                    }

                    when {
                        outputEosSeen -> DrainResult.EndOfStream
                        shouldWrite -> DrainResult.SampleWritten
                        else -> DrainResult.BufferSkipped
                    }
                } finally {
                    encoder.releaseOutputBuffer(output.index)
                }
            }
        }
    }
}

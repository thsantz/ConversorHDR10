package br.com.conversorhdr10

import android.media.MediaFormat

/**
 * Connects AVC encoder output events to an MP4 muxer.
 *
 * An optional audio track is registered immediately. The video track is
 * registered when the encoder announces INFO_OUTPUT_FORMAT_CHANGED; only then
 * is the muxer started. Each encoded output buffer is written (unless it is
 * codec-config/empty) and released in a finally block.
 *
 * Call on one worker thread. Audio samples may be copied only after the muxer
 * has started. This bridge does not feed frames to the encoder or copy audio.
 */
class SdrAvcMuxerBridge(
    private val encoder: SdrAvcEncoder,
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

    /** The audio copier may use this index after [isMuxerStarted] becomes true. */
    val registeredAudioTrackIndex: Int?
        get() = audioTrackIndex

    val isMuxerStarted: Boolean
        get() = gate.state == MuxerStartGate.State.STARTED

    val isEndOfStreamSeen: Boolean
        get() = outputEosSeen

    /**
     * Drains one encoder event and handles muxer registration/writing.
     * Every returned encoder buffer is released before this method returns.
     */
    fun drainOneOutput(timeoutUs: Long = 10_000L): DrainResult {
        check(!outputEosSeen) { "O encoder já sinalizou fim do fluxo." }

        return when (val output = encoder.dequeueOutput(timeoutUs)) {
            SdrAvcEncoder.Output.TryAgain -> DrainResult.TryAgain

            is SdrAvcEncoder.Output.FormatChanged -> {
                check(videoTrackIndex == null) {
                    "O encoder anunciou mudança de formato de vídeo mais de uma vez."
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

            is SdrAvcEncoder.Output.Buffer -> {
                try {
                    val info = output.info
                    val shouldWrite = info.size > 0 && !info.isCodecConfig
                    if (shouldWrite) {
                        check(isMuxerStarted) {
                            "O encoder entregou amostra antes do registro do formato de saída."
                        }
                        val trackIndex = checkNotNull(videoTrackIndex)
                        val data = checkNotNull(output.data) {
                            "O encoder retornou dados nulos para uma amostra não vazia."
                        }
                        muxer.writeSample(trackIndex, data, info.toMediaCodecBufferInfo())
                    }
                    if (info.isEndOfStream) outputEosSeen = true

                    when {
                        info.isEndOfStream -> DrainResult.EndOfStream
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

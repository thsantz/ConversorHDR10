package br.com.conversorhdr10

/**
 * Pure state gate for the MediaMuxer track-registration phase.
 *
 * The audio format can normally be obtained from MediaExtractor before encoding.
 * The video format becomes available when the encoder reports
 * INFO_OUTPUT_FORMAT_CHANGED. The muxer may start only after both expected
 * formats have been registered. This class does not add tracks or start a muxer;
 * the worker thread owning MediaMuxer must perform those operations.
 */
class MuxerStartGate(
    private val expectsAudio: Boolean
) {
    enum class State {
        WAITING_FOR_FORMATS,
        READY_TO_START,
        STARTED
    }

    private var videoFormatRegistered = false
    private var audioFormatRegistered = false
    private var started = false

    @Synchronized
    fun registerVideoFormat(): State {
        check(!started) { "A faixa de vídeo não pode ser registrada após iniciar o muxer." }
        check(!videoFormatRegistered) { "O formato de vídeo já foi registrado." }
        videoFormatRegistered = true
        return state
    }

    @Synchronized
    fun registerAudioFormat(): State {
        check(expectsAudio) { "Esta conversão foi configurada sem faixa de áudio." }
        check(!started) { "A faixa de áudio não pode ser registrada após iniciar o muxer." }
        check(!audioFormatRegistered) { "O formato de áudio já foi registrado." }
        audioFormatRegistered = true
        return state
    }

    /**
     * Marks the external MediaMuxer.start() call as completed.
     * Call only after registering the tracks indicated by this gate.
     */
    @Synchronized
    fun markStarted(): State {
        check(!started) { "O muxer já foi marcado como iniciado." }
        check(state == State.READY_TO_START) {
            "O muxer não pode iniciar antes do registro de todos os formatos esperados."
        }
        started = true
        return state
    }

    @get:Synchronized
    val state: State
        get() = when {
            started -> State.STARTED
            videoFormatRegistered && (!expectsAudio || audioFormatRegistered) ->
                State.READY_TO_START
            else -> State.WAITING_FOR_FORMATS
        }

    @get:Synchronized
    val isReadyToStart: Boolean
        get() = state == State.READY_TO_START
}

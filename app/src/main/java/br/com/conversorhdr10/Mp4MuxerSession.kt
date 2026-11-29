package br.com.conversorhdr10

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.nio.ByteBuffer
import java.io.FileDescriptor

/**
 * Small, thread-confined MP4 muxer session.
 *
 * Register every output track before start(), then write encoded samples using
 * the track index returned by addTrack(). The caller is responsible for feeding
 * audio/video samples in timestamp order and for preserving each track's format.
 *
 * This class does not decode, encode, copy audio, or create an output destination.
 */
class Mp4MuxerSession private constructor(private val muxer: MediaMuxer) : AutoCloseable {
    /** Creates an MP4 muxer at a filesystem path. */
    constructor(outputPath: String) : this(createPathMuxer(outputPath))

    /**
     * Creates an MP4 muxer for a SAF/content-resolver destination descriptor.
     * The caller must keep the descriptor open until this session is finished.
     */
    constructor(outputFileDescriptor: FileDescriptor) : this(
        MediaMuxer(outputFileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    )
    private var started = false
    private var released = false
    private var stopped = false
    private val trackIndices = mutableSetOf<Int>()


    /** Add a track before start(); returns the index required by writeSample(). */
    fun addTrack(format: MediaFormat): Int {
        checkUsable()
        check(!started) { "Não é possível adicionar faixas depois de iniciar o muxer." }
        val index = muxer.addTrack(format)
        check(trackIndices.add(index)) { "O MediaMuxer retornou um índice de faixa duplicado." }
        return index
    }

    /** Starts the MP4 container after all desired tracks have been registered. */
    fun start() {
        checkUsable()
        check(!started) { "O muxer já foi iniciado." }
        check(trackIndices.isNotEmpty()) { "Adicione ao menos uma faixa antes de iniciar." }
        muxer.start()
        started = true
    }

    /**
     * Writes one encoded sample. The buffer's current position/limit must cover
     * the sample described by BufferInfo. Codec-config buffers should be skipped
     * by the caller; empty buffers are ignored.
     */
    fun writeSample(trackIndex: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        checkUsable()
        check(started) { "O muxer ainda não foi iniciado." }
        check(trackIndex in trackIndices) { "Índice de faixa não registrado: $trackIndex" }
        require(info.offset >= 0 && info.size >= 0) { "Metadados de amostra inválidos." }
        if (info.size == 0 || info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) return

        val sample = data.duplicate()
        require(info.offset <= sample.limit() && info.size <= sample.limit() - info.offset) {
            "A amostra excede os limites do buffer."
        }
        sample.position(info.offset)
        sample.limit(info.offset + info.size)
        muxer.writeSampleData(trackIndex, sample, MediaCodec.BufferInfo().apply {
            set(0, info.size, info.presentationTimeUs, info.flags)
        })
    }

    /** Stops and releases the MP4 writer. Safe to call more than once. */
    fun finish() {
        if (released) return
        try {
            if (started && !stopped) {
                muxer.stop()
                stopped = true
            }
        } finally {
            muxer.release()
            released = true
        }
    }

    override fun close() = finish()

    private fun checkUsable() {
        check(!released) { "A sessão do muxer já foi liberada." }
    }

    companion object {
        private fun createPathMuxer(outputPath: String): MediaMuxer {
            require(outputPath.isNotBlank()) { "O caminho de saída não pode estar vazio." }
            return MediaMuxer(outputPath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
    }
}

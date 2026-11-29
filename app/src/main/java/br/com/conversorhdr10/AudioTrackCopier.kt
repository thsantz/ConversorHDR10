package br.com.conversorhdr10

import android.media.MediaCodec
import android.media.MediaExtractor
import java.nio.ByteBuffer

/**
 * Copies one clear compressed audio sample at a time from a separately positioned
 * MediaExtractor into an already-started MP4 muxer session.
 *
 * The caller must select the audio track, add its MediaFormat to Mp4MuxerSession,
 * start the muxer after registering all output tracks, then call copyNextSample()
 * until EndOfStream. Audio is passed through without decoding or re-encoding.
 * The extractor is owned by the caller. Encrypted/DRM samples are rejected.
 */
class AudioTrackCopier(
    private val extractor: MediaExtractor,
    private val muxer: Mp4MuxerSession,
    private val muxerTrackIndex: Int,
    private val initialBufferBytes: Int = DEFAULT_BUFFER_BYTES
) {
    sealed interface CopyResult {
        data object SampleWritten : CopyResult
        data object EndOfStream : CopyResult
    }

    private var endOfStream = false
    private val sampleBuffer: ByteBuffer

    init {
        require(muxerTrackIndex >= 0) { "Índice da faixa de áudio inválido." }
        require(initialBufferBytes >= MIN_BUFFER_BYTES) { "Buffer inicial muito pequeno." }
        val currentTrack = extractor.sampleTrackIndex
        check(currentTrack >= 0) {
            "O extractor não está posicionado em uma amostra de áudio."
        }
        val currentMime = extractor.getTrackFormat(currentTrack).getString(android.media.MediaFormat.KEY_MIME)
        check(currentMime?.startsWith("audio/", ignoreCase = true) == true) {
            "O extractor deve estar selecionado e posicionado em uma faixa de áudio."
        }
        sampleBuffer = ByteBuffer.allocateDirect(initialBufferBytes)
    }

    /** Copies at most one sample. Call only after muxer.start(). */
    fun copyNextSample(): CopyResult {
        if (endOfStream) return CopyResult.EndOfStream

        val sampleFlags = extractor.sampleFlags
        check(sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) {
            "A faixa de áudio contém amostras criptografadas/DRM; cópia protegida não suportada."
        }

        sampleBuffer.clear()
        val sampleSize = extractor.readSampleData(sampleBuffer, 0)
        if (sampleSize < 0) {
            endOfStream = true
            return CopyResult.EndOfStream
        }
        check(sampleSize <= sampleBuffer.capacity()) {
            "A amostra de áudio excede o buffer (" + sampleSize + " bytes). Aumente initialBufferBytes."
        }

        val presentationTimeUs = extractor.sampleTime
        check(presentationTimeUs >= 0L) { "Timestamp de áudio inválido." }
        sampleBuffer.position(0)
        sampleBuffer.limit(sampleSize)

        val codecFlags = if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
            MediaCodec.BUFFER_FLAG_KEY_FRAME
        } else 0
        val info = MediaCodec.BufferInfo().apply { set(0, sampleSize, presentationTimeUs, codecFlags) }
        muxer.writeSample(muxerTrackIndex, sampleBuffer, info)
        extractor.advance()
        return CopyResult.SampleWritten
    }

    val isEndOfStream: Boolean
        get() = endOfStream

    companion object {
        const val DEFAULT_BUFFER_BYTES = 2 * 1024 * 1024
        const val MIN_BUFFER_BYTES = 64 * 1024
    }
}

package br.com.conversorhdr10

import android.media.MediaCodec
import android.media.MediaExtractor
import android.os.Build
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
    initialBufferBytes: Int = DEFAULT_BUFFER_BYTES,
    private val maxBufferBytes: Int = MAX_BUFFER_BYTES
) {
    sealed interface CopyResult {
        data object SampleWritten : CopyResult
        data object EndOfStream : CopyResult
    }

    private var endOfStream = false
    private var sampleBuffer: ByteBuffer

    init {
        require(muxerTrackIndex >= 0) { "Índice da faixa de áudio inválido." }
        require(initialBufferBytes >= MIN_BUFFER_BYTES) { "Buffer inicial muito pequeno." }
        require(maxBufferBytes >= initialBufferBytes) {
            "O limite máximo do buffer não pode ser menor que o buffer inicial."
        }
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

        ensureCapacityForCurrentSample()
        sampleBuffer.clear()
        val sampleSize = extractor.readSampleData(sampleBuffer, 0)
        if (sampleSize < 0) {
            endOfStream = true
            return CopyResult.EndOfStream
        }
        check(sampleSize <= sampleBuffer.capacity()) {
            "A amostra de áudio excede o limite do buffer. Aumente maxBufferBytes se necessário."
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

    /**
     * On API 28+, MediaExtractor exposes the pending sample size, allowing the
     * direct buffer to grow before readSampleData(). Older Android versions keep
     * the configured initial capacity because the sample size is not queryable.
     */
    private fun ensureCapacityForCurrentSample() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return

        val sampleSize = extractor.sampleSize
        if (sampleSize < 0L) return
        require(sampleSize <= maxBufferBytes.toLong()) {
            "A amostra de áudio tem $sampleSize bytes e excede o limite configurado de $maxBufferBytes bytes."
        }
        if (sampleSize > sampleBuffer.capacity().toLong()) {
            sampleBuffer = ByteBuffer.allocateDirect(sampleSize.toInt())
        }
    }

    val isEndOfStream: Boolean
        get() = endOfStream

    companion object {
        const val DEFAULT_BUFFER_BYTES = 2 * 1024 * 1024
        const val MIN_BUFFER_BYTES = 64 * 1024
        const val MAX_BUFFER_BYTES = 32 * 1024 * 1024
    }
}

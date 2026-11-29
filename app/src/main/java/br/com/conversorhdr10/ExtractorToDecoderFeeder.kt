package br.com.conversorhdr10

import android.media.MediaCodec
import android.media.MediaExtractor

/**
 * Feeds compressed samples from one selected MediaExtractor track into a decoder.
 *
 * This helper is deliberately one-sample-at-a-time so a worker can alternate
 * decoder input feeding with output draining without blocking on a full codec.
 * All calls must happen on the same worker thread that owns the extractor/decoder.
 *
 * The caller must select the track on the extractor before constructing this
 * helper, and must not advance or read that extractor elsewhere while it is used.
 */
class ExtractorToDecoderFeeder(
    private val extractor: MediaExtractor,
    private val decoder: MediaCodec
) {
    sealed interface FeedResult {
        /** One compressed sample was queued and the extractor advanced. */
        data object SampleQueued : FeedResult

        /** Decoder currently has no free input buffer; retry after draining output. */
        data object DecoderInputUnavailable : FeedResult

        /** End-of-stream was queued exactly once. */
        data object EndOfStreamQueued : FeedResult

        /** End-of-stream had already been queued by an earlier call. */
        data object EndOfStreamAlreadyQueued : FeedResult
    }

    private var eosQueued = false

    /**
     * Queues at most one compressed sample. A null extractor sample signals EOS.
     * Call repeatedly while also draining decoder output to avoid codec deadlocks.
     */
    fun feedOneSample(): FeedResult {
        if (eosQueued) return FeedResult.EndOfStreamAlreadyQueued

        // MediaExtractor exposes encrypted samples separately from their payload.
        // This feeder intentionally supports clear samples only: never queue DRM
        // bytes as if they were ordinary compressed video.
        val pendingFlags = extractor.sampleFlags
        check(pendingFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) {
            "A faixa contém amostras criptografadas/DRM; este pipeline ainda não oferece suporte a conteúdo protegido."
        }

        val inputIndex = decoder.dequeueInputBuffer(0L)
        if (inputIndex < 0) return FeedResult.DecoderInputUnavailable

        val inputBuffer = checkNotNull(decoder.getInputBuffer(inputIndex)) {
            "O decoder retornou um buffer de entrada nulo."
        }
        inputBuffer.clear()

        val sampleSize = extractor.readSampleData(inputBuffer, 0)
        if (sampleSize < 0) {
            decoder.queueInputBuffer(
                inputIndex,
                0,
                0,
                0L,
                MediaCodec.BUFFER_FLAG_END_OF_STREAM
            )
            eosQueued = true
            return FeedResult.EndOfStreamQueued
        }

        val presentationTimeUs = extractor.sampleTime
        // A valid extractor sample normally has a non-negative timestamp. Keep
        // the codec input queue balanced even on unusual providers that report -1.
        val safePresentationTimeUs = presentationTimeUs.coerceAtLeast(0L)
        val sampleFlags = extractor.sampleFlags
        val codecFlags =
            (if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else {
                0
            }) or
            (if (sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0) {
                MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
            } else {
                0
            })

        decoder.queueInputBuffer(
            inputIndex,
            0,
            sampleSize,
            safePresentationTimeUs,
            codecFlags
        )
        extractor.advance()
        return FeedResult.SampleQueued
    }

    val isEndOfStreamQueued: Boolean
        get() = eosQueued
}

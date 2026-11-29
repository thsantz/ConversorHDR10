package br.com.conversorhdr10

import android.media.MediaCodecInfo
import android.media.MediaFormat

/**
 * Creates an HEVC Main 10 output format with HDR10 colorimetry signaling.
 *
 * This is a format request, not proof that a codec can encode it. The caller
 * must select an encoder advertising HEVC Main 10, validate its size/rate and
 * surface-input support, configure it successfully, and inspect the resulting
 * output format and file. Mastering-display and content-light metadata are
 * deliberately omitted unless measured/authoritatively supplied by the source.
 */
object Hdr10HevcEncoderFormat {
    fun create(
        width: Int,
        height: Int,
        frameRate: Int,
        bitRate: Int,
        iFrameIntervalSeconds: Int = 2
    ): MediaFormat {
        require(width > 0 && width % 2 == 0) {
            "A largura de saída deve ser positiva e par."
        }
        require(height > 0 && height % 2 == 0) {
            "A altura de saída deve ser positiva e par."
        }
        require(frameRate in 1..240) { "Taxa de quadros fora do intervalo suportado." }
        require(bitRate >= 500_000) { "Bitrate HEVC Main 10 muito baixo." }
        require(iFrameIntervalSeconds >= 1) { "Intervalo de keyframe inválido." }

        return MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            )
            setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iFrameIntervalSeconds)

            // HDR10 signaling: BT.2020 primaries, ST 2084 PQ transfer, limited range.
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT2020)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_ST2084)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
    }
}

package br.com.conversorhdr10

import android.media.MediaCodecInfo
import android.media.MediaFormat

/**
 * Builds the output format for an 8-bit SDR video encoder.
 *
 * This only describes the encoder output. It does not perform HDR tone mapping,
 * select a codec, start MediaCodec, or guarantee that a device supports the
 * requested dimensions and frame rate. Check the selected encoder's capabilities
 * before configuring it.
 */
object SdrEncoderFormat {
    /**
     * Creates a surface-input SDR format using AVC-compatible colorimetry.
     *
     * @param width output width in pixels; must be positive and even.
     * @param height output height in pixels; must be positive and even.
     * @param frameRate target frame rate in frames per second.
     * @param bitRate target video bitrate in bits per second.
     * @param iFrameIntervalSeconds interval between key frames.
     */
    fun create(
        width: Int,
        height: Int,
        frameRate: Int,
        bitRate: Int,
        iFrameIntervalSeconds: Int = 2
    ): MediaFormat {
        require(width > 0 && width % 2 == 0) { "A largura de saída deve ser positiva e par." }
        require(height > 0 && height % 2 == 0) { "A altura de saída deve ser positiva e par." }
        require(frameRate in 1..240) { "Taxa de quadros fora do intervalo suportado." }
        require(bitRate >= 100_000) { "Bitrate de saída muito baixo." }
        require(iFrameIntervalSeconds >= 1) { "Intervalo de keyframe inválido." }

        return MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            )
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, iFrameIntervalSeconds)

            // Explicit SDR output signaling: Rec.709 primaries, SDR transfer, limited range.
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        }
    }
}

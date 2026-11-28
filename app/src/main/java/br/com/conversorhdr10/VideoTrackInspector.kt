package br.com.conversorhdr10

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri

data class VideoTrackInfo(
    val mime: String,
    val width: Int?,
    val height: Int?,
    val frameRate: Int?,
    val profile: Int?,
    val colorStandard: Int?,
    val colorTransfer: Int?,
    val colorRange: Int?,
    val hasHdrStaticInfo: Boolean
) {
    val isHevcMain10: Boolean
        get() = mime.equals("video/hevc", ignoreCase = true) &&
            profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10

    val transferLabel: String
        get() = when (colorTransfer) {
            MediaFormat.COLOR_TRANSFER_ST2084 -> "PQ / ST 2084 (HDR)"
            MediaFormat.COLOR_TRANSFER_HLG -> "HLG"
            MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR"
            else -> "Não informado / desconhecido"
        }

    val standardLabel: String
        get() = when (colorStandard) {
            MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
            MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"
            MediaFormat.COLOR_STANDARD_BT601_PAL -> "BT.601 PAL"
            MediaFormat.COLOR_STANDARD_BT601_NTSC -> "BT.601 NTSC"
            else -> "Não informado / desconhecido"
        }

    val hdrAssessment: String
        get() = when (colorTransfer) {
            MediaFormat.COLOR_TRANSFER_ST2084 ->
                if (isHevcMain10 && colorStandard == MediaFormat.COLOR_STANDARD_BT2020)
                    "Compatível com sinalização HDR10 (PQ/BT.2020 + HEVC Main10)"
                else
                    "PQ detectado; perfil Main10 ou BT.2020 não confirmado"
            MediaFormat.COLOR_TRANSFER_HLG -> "Sinal HLG detectado (não é HDR10)"
            MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "Sinalização SDR detectada"
            else -> "Sinalização HDR/SDR inconclusiva"
        }
}

object VideoTrackInspector {
    fun inspect(context: Context, uri: Uri): List<VideoTrackInfo> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val tracks = mutableListOf<VideoTrackInfo>()
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/", ignoreCase = true)) continue

                fun intOrNull(key: String): Int? =
                    if (format.containsKey(key)) runCatching { format.getInteger(key) }.getOrNull()
                    else null

                tracks += VideoTrackInfo(
                    mime = mime,
                    width = intOrNull(MediaFormat.KEY_WIDTH),
                    height = intOrNull(MediaFormat.KEY_HEIGHT),
                    frameRate = intOrNull(MediaFormat.KEY_FRAME_RATE),
                    profile = intOrNull(MediaFormat.KEY_PROFILE),
                    colorStandard = intOrNull(MediaFormat.KEY_COLOR_STANDARD),
                    colorTransfer = intOrNull(MediaFormat.KEY_COLOR_TRANSFER),
                    colorRange = intOrNull(MediaFormat.KEY_COLOR_RANGE),
                    hasHdrStaticInfo = format.containsKey(MediaFormat.KEY_HDR_STATIC_INFO)
                )
            }
            return tracks
        } finally {
            extractor.release()
        }
    }
}

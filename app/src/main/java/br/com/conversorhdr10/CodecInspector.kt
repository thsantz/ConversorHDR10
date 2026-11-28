package br.com.conversorhdr10

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

data class CodecReport(
    val hevcMain10EncoderNames: List<String>,
    val hevcDecoderNames: List<String>,
    val hdr10PlatformConstantsAvailable: Boolean
) {
    val canEncodeMain10: Boolean get() = hevcMain10EncoderNames.isNotEmpty()
    val canDecodeHevc: Boolean get() = hevcDecoderNames.isNotEmpty()
}

object CodecInspector {
    fun inspect(): CodecReport {
        val encoders = mutableListOf<String>()
        val decoders = mutableListOf<String>()

        val codecInfos = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        for (info in codecInfos) {
            val hevcType = info.supportedTypes.firstOrNull {
                it.equals("video/hevc", ignoreCase = true)
            } ?: continue

            val capabilities = runCatching {
                info.getCapabilitiesForType(hevcType)
            }.getOrNull() ?: continue

            if (info.isEncoder) {
                val hasMain10 = capabilities.profileLevels.any {
                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                }
                if (hasMain10) encoders += info.name
            } else {
                decoders += info.name
            }
        }

        return CodecReport(
            hevcMain10EncoderNames = encoders.distinct(),
            hevcDecoderNames = decoders.distinct(),
            hdr10PlatformConstantsAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        )
    }
}

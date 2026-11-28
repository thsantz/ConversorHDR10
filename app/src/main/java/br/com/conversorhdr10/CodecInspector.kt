package br.com.conversorhdr10

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

data class CodecReport(
    val hevcMain10EncoderNames: List<String>,
    val hevcDecoderNames: List<String>,
    val hevcMain10DecoderNames: List<String>,
    val p010EncoderNames: List<String>,
    val hdr10PlatformConstantsAvailable: Boolean
) {
    val canEncodeMain10: Boolean get() = hevcMain10EncoderNames.isNotEmpty()
    val canDecodeHevc: Boolean get() = hevcDecoderNames.isNotEmpty()
    val canDecodeMain10: Boolean get() = hevcMain10DecoderNames.isNotEmpty()
    val canProcessP010OnEncoder: Boolean get() = p010EncoderNames.isNotEmpty()
}

object CodecInspector {
    fun inspect(): CodecReport {
        val encoders = mutableListOf<String>()
        val decoders = mutableListOf<String>()
        val main10Decoders = mutableListOf<String>()
        val p010Encoders = mutableListOf<String>()

        val codecInfos = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        for (info in codecInfos) {
            val hevcType = info.supportedTypes.firstOrNull {
                it.equals("video/hevc", ignoreCase = true)
            } ?: continue

            val capabilities = runCatching {
                info.getCapabilitiesForType(hevcType)
            }.getOrNull() ?: continue

            val hasMain10 = capabilities.profileLevels.any {
                it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
            }

            if (info.isEncoder) {
                if (hasMain10) encoders += info.name
                if (Build.VERSION.SDK_INT >= 31 &&
                    capabilities.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010)
                ) {
                    p010Encoders += info.name
                }
            } else {
                decoders += info.name
                if (hasMain10) main10Decoders += info.name
            }
        }

        return CodecReport(
            hevcMain10EncoderNames = encoders.distinct(),
            hevcDecoderNames = decoders.distinct(),
            hevcMain10DecoderNames = main10Decoders.distinct(),
            p010EncoderNames = p010Encoders.distinct(),
            hdr10PlatformConstantsAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
        )
    }
}

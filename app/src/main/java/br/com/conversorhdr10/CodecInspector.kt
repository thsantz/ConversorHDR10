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

data class VideoCodecCompatibility(
    val hevcDecoders: List<String>,
    val hevcMain10Decoders: List<String>,
    val avcDecoders: List<String>,
    val hevcMain10Encoders: List<String>,
    val avcEncoders: List<String>,
    val sizeAndRateChecked: Boolean
) {
    val canDecodeHevcInput: Boolean get() = hevcDecoders.isNotEmpty()
    val canDecodeMain10Input: Boolean get() = hevcMain10Decoders.isNotEmpty()
    val canDecodeAvcInput: Boolean get() = avcDecoders.isNotEmpty()
    val canEncodeHdr10Output: Boolean get() = hevcMain10Encoders.isNotEmpty()
    val canEncodeSdrOutput: Boolean get() = avcEncoders.isNotEmpty()
}

object CodecInspector {
    fun inspect(): CodecReport {
        val encoders = mutableListOf<String>()
        val decoders = mutableListOf<String>()
        val main10Decoders = mutableListOf<String>()
        val p010Encoders = mutableListOf<String>()

        for (info in MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos) {
            val hevcType = info.supportedTypes.firstOrNull {
                it.equals("video/hevc", ignoreCase = true)
            } ?: continue
            val capabilities = runCatching { info.getCapabilitiesForType(hevcType) }.getOrNull() ?: continue
            val hasMain10 = capabilities.profileLevels.any {
                it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
            }
            if (info.isEncoder) {
                if (hasMain10) encoders += info.name
                if (Build.VERSION.SDK_INT >= 31 &&
                    capabilities.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010)
                ) p010Encoders += info.name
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

    /**
     * Capability preflight for the selected dimensions and frame rate.
     * Advertised support is not a guarantee of a successful end-to-end transcode.
     */
    fun inspectForVideo(width: Int, height: Int, frameRate: Int?): VideoCodecCompatibility {
        val hevcDecoders = mutableListOf<String>()
        val main10Decoders = mutableListOf<String>()
        val avcDecoders = mutableListOf<String>()
        val main10Encoders = mutableListOf<String>()
        val avcEncoders = mutableListOf<String>()
        if (width <= 0 || height <= 0) {
            return VideoCodecCompatibility(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), false)
        }
        val fps = (frameRate ?: 30).coerceIn(1, 240).toDouble()

        for (info in MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos) {
            for (type in info.supportedTypes) {
                val isHevc = type.equals("video/hevc", ignoreCase = true)
                val isAvc = type.equals("video/avc", ignoreCase = true)
                if (!isHevc && !isAvc) continue
                val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull() ?: continue
                val supportsSize = runCatching {
                    val video = caps.videoCapabilities ?: return@runCatching false
                    video.areSizeAndRateSupported(width, height, fps) ||
                        video.areSizeAndRateSupported(height, width, fps)
                }.getOrDefault(false)
                if (!supportsSize) continue

                if (!info.isEncoder) {
                    if (isHevc) {
                        hevcDecoders += info.name
                        if (caps.profileLevels.any {
                                it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                            }) main10Decoders += info.name
                    } else if (isAvc) avcDecoders += info.name
                } else if (isHevc) {
                    if (caps.profileLevels.any {
                            it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                        }) main10Encoders += info.name
                } else if (isAvc && caps.colorFormats.contains(
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                    )) {
                    // The current SDR GPU path feeds the encoder through an EGL input Surface.
                    avcEncoders += info.name
                }
            }
        }
        return VideoCodecCompatibility(
            hevcDecoders.distinct(),
            main10Decoders.distinct(),
            avcDecoders.distinct(),
            main10Encoders.distinct(),
            avcEncoders.distinct(),
            true
        )
    }
}

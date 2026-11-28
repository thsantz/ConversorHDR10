package br.com.conversorhdr10

import kotlin.math.max
import kotlin.math.pow

/**
 * Small, platform-independent color-science primitives for the future frame pipeline.
 * RGB values are not implicitly clamped: gamut conversion can legitimately produce
 * out-of-range components that must be handled by a later gamut-mapping stage.
 */
data class Rgb(val r: Double, val g: Double, val b: Double)

object ColorScience {
    private const val PQ_M1 = 2610.0 / 16384.0
    private const val PQ_M2 = 2523.0 / 32.0
    private const val PQ_C1 = 3424.0 / 4096.0
    private const val PQ_C2 = 2413.0 / 128.0
    private const val PQ_C3 = 2392.0 / 128.0

    /** ST 2084 EOTF. Input is normalized PQ code (0..1); output is absolute nits (0..10000). */
    fun pqToNits(code: Double): Double {
        val v = code.coerceIn(0.0, 1.0).pow(1.0 / PQ_M2)
        val numerator = max(v - PQ_C1, 0.0)
        val denominator = PQ_C2 - PQ_C3 * v
        if (denominator <= 0.0) return 10000.0
        return 10000.0 * (numerator / denominator).pow(1.0 / PQ_M1)
    }

    /** ST 2084 inverse EOTF. Input is absolute nits; output is normalized PQ code. */
    fun nitsToPq(nits: Double): Double {
        val l = (nits.coerceIn(0.0, 10000.0) / 10000.0).pow(PQ_M1)
        return ((PQ_C1 + PQ_C2 * l) / (1.0 + PQ_C3 * l)).pow(PQ_M2)
    }

    /** BT.709 inverse OETF: nonlinear video code to linear-light component. */
    fun bt709ToLinear(code: Double): Double {
        val v = code.coerceIn(0.0, 1.0)
        return if (v < 0.081) v / 4.5 else ((v + 0.099) / 1.099).pow(1.0 / 0.45)
    }

    /** BT.709 OETF: linear-light component to nonlinear video code. */
    fun linearToBt709(linear: Double): Double {
        val v = max(linear, 0.0)
        return if (v < 0.018) 4.5 * v else 1.099 * v.pow(0.45) - 0.099
    }

    /** Convert linear-light Rec.709 RGB primaries to linear-light Rec.2020. */
    fun rec709ToRec2020(rgb: Rgb): Rgb = Rgb(
        0.6274040 * rgb.r + 0.3292820 * rgb.g + 0.0433136 * rgb.b,
        0.0690970 * rgb.r + 0.9195400 * rgb.g + 0.0113612 * rgb.b,
        0.0163916 * rgb.r + 0.0880132 * rgb.g + 0.8955950 * rgb.b
    )

    /** Convert linear-light Rec.2020 RGB primaries to linear-light Rec.709. */
    fun rec2020ToRec709(rgb: Rgb): Rgb = Rgb(
        1.6604910 * rgb.r - 0.5876411 * rgb.g - 0.0728499 * rgb.b,
        -0.1245505 * rgb.r + 1.1328999 * rgb.g - 0.0083494 * rgb.b,
        -0.0181508 * rgb.r - 0.1005789 * rgb.g + 1.1187297 * rgb.b
    )

    /** Rec.2020 relative luminance for linear-light RGB. */
    fun rec2020Luminance(rgb: Rgb): Double =
        0.2627 * rgb.r + 0.6780 * rgb.g + 0.0593 * rgb.b

    /**
     * Simple luminance-preserving Reinhard tone map.
     * Input RGB is linear Rec.2020 in nits; output is linear Rec.709-relative SDR
     * where 1.0 represents sdrWhiteNits. This is a baseline operator, not a
     * production-grade creative tone mapper or gamut mapper.
     */
    fun toneMapHdrToSdr(
        linear2020Nits: Rgb,
        sdrWhiteNits: Double = 100.0,
        hdrWhiteNits: Double = 1000.0
    ): Rgb {
        require(sdrWhiteNits > 0.0) { "SDR white must be positive" }
        require(hdrWhiteNits > 0.0) { "HDR white must be positive" }
        val yNits = max(rec2020Luminance(linear2020Nits), 0.0)
        if (yNits <= 1e-9) return Rgb(0.0, 0.0, 0.0)
        val x = yNits / sdrWhiteNits
        val white = hdrWhiteNits / sdrWhiteNits
        val mapped = (x * (1.0 + x / (white * white)) / (1.0 + x)).coerceIn(0.0, 1.0)
        val scale = mapped / x
        val mapped2020 = Rgb(
            linear2020Nits.r / sdrWhiteNits * scale,
            linear2020Nits.g / sdrWhiteNits * scale,
            linear2020Nits.b / sdrWhiteNits * scale
        )
        val mapped709 = rec2020ToRec709(mapped2020)
        return Rgb(
            mapped709.r.coerceIn(0.0, 1.0),
            mapped709.g.coerceIn(0.0, 1.0),
            mapped709.b.coerceIn(0.0, 1.0)
        )
    }
}

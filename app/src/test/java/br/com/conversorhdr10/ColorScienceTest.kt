package br.com.conversorhdr10

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColorScienceTest {
    @Test
    fun pqRoundTripsRepresentativeLuminanceValues() {
        listOf(0.0, 0.1, 1.0, 10.0, 100.0, 203.0, 1000.0, 4000.0, 10000.0).forEach { nits ->
            assertEquals(nits, ColorScience.pqToNits(ColorScience.nitsToPq(nits)), 0.02)
        }
    }

    @Test
    fun bt709TransferFunctionsRoundTrip() {
        listOf(0.0, 0.01, 0.05, 0.18, 0.5, 0.75, 1.0).forEach { code ->
            assertEquals(code, ColorScience.linearToBt709(ColorScience.bt709ToLinear(code)), 1e-9)
        }
    }

    @Test
    fun rec709AndRec2020MatricesApproximatelyInvertEachOther() {
        val samples = listOf(
            Rgb(1.0, 0.0, 0.0),
            Rgb(0.0, 1.0, 0.0),
            Rgb(0.0, 0.0, 1.0),
            Rgb(0.18, 0.42, 0.73)
        )
        samples.forEach { source ->
            val roundTrip = ColorScience.rec2020ToRec709(ColorScience.rec709ToRec2020(source))
            assertEquals(source.r, roundTrip.r, 0.0001)
            assertEquals(source.g, roundTrip.g, 0.0001)
            assertEquals(source.b, roundTrip.b, 0.0001)
        }
    }

    @Test
    fun sdrWhiteMapsToConfiguredAbsolutePqLuminance() {
        val mapped = ColorScience.sdr709ToHdr10Pq(Rgb(1.0, 1.0, 1.0), 203.0)
        listOf(mapped.r, mapped.g, mapped.b).forEach { pq ->
            assertEquals(203.0, ColorScience.pqToNits(pq), 0.02)
        }
    }

    @Test
    fun sdrBlackMapsToPqBlackAndOutputStaysNormalized() {
        val black = ColorScience.sdr709ToHdr10Pq(Rgb(0.0, 0.0, 0.0))
        assertEquals(0.0, ColorScience.pqToNits(black.r), 0.001)
        val mapped = ColorScience.sdr709ToHdr10Pq(Rgb(0.18, 0.5, 0.9))
        listOf(mapped.r, mapped.g, mapped.b).forEach { assertTrue(it in 0.0..1.0) }
    }

    @Test
    fun toneMappingKeepsOutputWithinSdrRange() {
        val mapped = ColorScience.toneMapHdrToSdr(Rgb(1000.0, 500.0, 100.0))
        listOf(mapped.r, mapped.g, mapped.b).forEach {
            assertTrue(it in 0.0..1.0)
            assertTrue(abs(it).isFinite())
        }
    }
}

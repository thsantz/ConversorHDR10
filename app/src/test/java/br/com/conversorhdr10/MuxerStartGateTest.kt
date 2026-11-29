package br.com.conversorhdr10

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MuxerStartGateTest {
    @Test
    fun waitsForVideoAndAudioFormatsWhenAudioIsExpected() {
        val gate = MuxerStartGate(expectsAudio = true)

        assertEquals(MuxerStartGate.State.WAITING_FOR_FORMATS, gate.state)
        assertEquals(MuxerStartGate.State.WAITING_FOR_FORMATS, gate.registerAudioFormat())
        assertFalse(gate.isReadyToStart)
        assertEquals(MuxerStartGate.State.READY_TO_START, gate.registerVideoFormat())
        assertTrue(gate.isReadyToStart)
        assertEquals(MuxerStartGate.State.STARTED, gate.markStarted())
    }

    @Test
    fun videoOnlyConversionCanStartAfterVideoFormat() {
        val gate = MuxerStartGate(expectsAudio = false)

        assertEquals(MuxerStartGate.State.READY_TO_START, gate.registerVideoFormat())
        assertTrue(gate.isReadyToStart)
        gate.markStarted()
        assertEquals(MuxerStartGate.State.STARTED, gate.state)
    }

    @Test(expected = IllegalStateException::class)
    fun cannotStartBeforeRequiredFormatsAreRegistered() {
        MuxerStartGate(expectsAudio = true).markStarted()
    }

    @Test(expected = IllegalStateException::class)
    fun cannotRegisterAudioFormatTwice() {
        val gate = MuxerStartGate(expectsAudio = true)
        gate.registerAudioFormat()
        gate.registerAudioFormat()
    }

    @Test(expected = IllegalStateException::class)
    fun cannotRegisterVideoFormatAfterStart() {
        val gate = MuxerStartGate(expectsAudio = false)
        gate.registerVideoFormat()
        gate.markStarted()
        gate.registerVideoFormat()
    }

    @Test(expected = IllegalStateException::class)
    fun cannotMarkStartedTwice() {
        val gate = MuxerStartGate(expectsAudio = false)
        gate.registerVideoFormat()
        gate.markStarted()
        gate.markStarted()
    }

    @Test(expected = IllegalStateException::class)
    fun cannotRegisterUnexpectedAudioTrack() {
        MuxerStartGate(expectsAudio = false).registerAudioFormat()
    }
}

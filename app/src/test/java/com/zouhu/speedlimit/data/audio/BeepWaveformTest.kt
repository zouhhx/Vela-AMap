package com.zouhu.speedlimit.data.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeepWaveformTest {

    @Test
    fun `synthesizes bounded 340ms dual-chime PCM with silent lead-in, gap, and tail`() {
        val pcm = BeepWaveform.generate()
        assertEquals(BeepWaveform.msToSamples(BeepWaveform.TOTAL_MS), pcm.size)

        val leadEnd = BeepWaveform.msToSamples(BeepWaveform.LEAD_IN_MS)
        val firstEnd = leadEnd + BeepWaveform.msToSamples(BeepWaveform.FIRST_TONE_MS)
        val gapEnd = firstEnd + BeepWaveform.msToSamples(BeepWaveform.GAP_MS)
        val secondEnd = gapEnd + BeepWaveform.msToSamples(BeepWaveform.SECOND_TONE_MS)

        // Lead-in, inter-chime gap, and trailing margin must be strictly silent (zero pop).
        assertEquals(0, maxAbs(pcm, 0, leadEnd))
        assertEquals(0, maxAbs(pcm, firstEnd, gapEnd))
        assertEquals(0, maxAbs(pcm, secondEnd, pcm.size))

        // Both chimes must carry strong audible energy without clipping.
        val firstPeak = maxAbs(pcm, leadEnd, firstEnd)
        val secondPeak = maxAbs(pcm, gapEnd, secondEnd)
        assertTrue("first chime peak too quiet: $firstPeak", firstPeak > 20_000)
        assertTrue("second chime peak too quiet: $secondPeak", secondPeak > 20_000)
        assertTrue(firstPeak <= Short.MAX_VALUE)
        assertTrue(secondPeak <= Short.MAX_VALUE)
    }

    @Test
    fun `encodes valid 44-byte RIFF PCM WAV header and exact sample payload`() {
        val pcm = BeepWaveform.generate()
        val wav = BeepWaveform.generateWavBytes(pcm)

        assertEquals(BeepWaveform.WAV_HEADER_BYTES + pcm.size * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        val sampleRate = (wav[24].toInt() and 0xFF) or
            ((wav[25].toInt() and 0xFF) shl 8) or
            ((wav[26].toInt() and 0xFF) shl 16) or
            ((wav[27].toInt() and 0xFF) shl 24)
        assertEquals(BeepWaveform.SAMPLE_RATE_HZ, sampleRate)
    }

    private fun maxAbs(samples: ShortArray, from: Int, to: Int): Int {
        var peak = 0
        for (i in from until to) {
            val v = abs(samples[i].toInt())
            if (v > peak) peak = v
        }
        return peak
    }
}

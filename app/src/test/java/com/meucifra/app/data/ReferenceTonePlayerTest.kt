package com.meucifra.app.data

import com.meucifra.app.model.GuitarTuning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReferenceTonePlayerTest {

    @Test
    fun generatePluckedPcm_hasExpectedLengthAndNonSilentBoundedSamples() {
        val sampleRate = 44100
        val durationSec = 2.5
        val pcm = generatePluckedPcm(frequencyHz = 110.0, durationSec = durationSec, sampleRate = sampleRate)

        assertEquals((durationSec * sampleRate).toInt(), pcm.size)

        var maxAbs = 0
        for (sample in pcm) {
            val value = abs(sample.toInt())
            if (value > maxAbs) maxAbs = value
            assertTrue(sample in Short.MIN_VALUE..Short.MAX_VALUE)
        }
        assertTrue("Generated PCM should not be silent", maxAbs > 1000)
        assertTrue("Generated PCM should not clip", maxAbs <= (0.85 * Short.MAX_VALUE).toInt())
    }

    @Test
    fun guitarTuning_allPresetsHaveSixStringsAndPositiveFrequencies() {
        GuitarTuning.entries.forEach { tuning ->
            assertEquals(6, tuning.stringNotes.size)
            assertEquals(6, tuning.stringFrequenciesHz.size)
            assertTrue(tuning.stringFrequenciesHz.all { it > 0.0 })
        }
    }
}

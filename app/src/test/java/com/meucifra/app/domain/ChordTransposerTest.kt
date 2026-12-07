package com.meucifra.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ChordTransposerTest {

    @Test
    fun transpose_tetrads_preservesQuality() {
        assertEquals("Dmaj7", ChordTransposer.transpose("Cmaj7", 2))
        assertEquals("G#m7b5", ChordTransposer.transpose("F#m7b5", 2))
        assertEquals("A7(b9)", ChordTransposer.transpose("G7(b9)", 2))
        assertEquals("Eb7M", ChordTransposer.transpose("Db7M", 2, useFlats = true))
        assertEquals("Adim7", ChordTransposer.transpose("F#dim7", 3))
    }

    @Test
    fun transpose_invertedBass_transposesRootAndBass() {
        assertEquals("Em7(9)/D", ChordTransposer.transpose("Dm7(9)/C", 2))
        assertEquals("Cm7(9)/Bb", ChordTransposer.transpose("Dm7(9)/C", -2, useFlats = true))
        assertEquals("Cm7(9)/A#", ChordTransposer.transpose("Dm7(9)/C", -2, useFlats = false))
        assertEquals("D/F#", ChordTransposer.transpose("C/E", 2))
    }

    @Test
    fun transpose_negativeSemitones_wrapsAroundOctave() {
        assertEquals("B", ChordTransposer.transpose("C", -1))
        assertEquals("Bb", ChordTransposer.transpose("C", -2, useFlats = true))
        assertEquals("A#", ChordTransposer.transpose("C", -2, useFlats = false))
        assertEquals("C", ChordTransposer.transpose("C", -12))
        assertEquals("A", ChordTransposer.transpose("C", -15))
    }

    @Test
    fun transpose_enharmonics_handlesSharpsAndFlats() {
        assertEquals("C#", ChordTransposer.transpose("C", 1, useFlats = false))
        assertEquals("Db", ChordTransposer.transpose("C", 1, useFlats = true))
        assertEquals("F#", ChordTransposer.transpose("Gb", 0, useFlats = false))
        assertEquals("Gb", ChordTransposer.transpose("F#", 0, useFlats = true))
        assertEquals("C#", ChordTransposer.transpose("B#", 1, useFlats = false))
        assertEquals("B", ChordTransposer.transpose("Cb", 0, useFlats = false))
        assertEquals("F", ChordTransposer.transpose("E#", 0, useFlats = false))
        assertEquals("E", ChordTransposer.transpose("Fb", 0, useFlats = true))
    }

    @Test
    fun transpose_noChord_returnsUnchanged() {
        assertEquals("N", ChordTransposer.transpose("N", 2))
        assertEquals("N", ChordTransposer.transpose("N", -5, useFlats = true))
        assertEquals("N", ChordTransposer.transpose("N", 0))
    }
}

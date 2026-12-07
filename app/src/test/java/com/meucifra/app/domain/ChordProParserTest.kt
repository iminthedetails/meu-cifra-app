package com.meucifra.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ChordProParserTest {

    @Test
    fun parseToAlignedLine_plainLyricsWithoutChords_returnsEmptyChordsLine() {
        val result = ChordProParser.parseToAlignedLine("Olha que coisa mais linda")
        assertEquals("", result.chordsLine)
        assertEquals("Olha que coisa mais linda", result.lyricsLine)
        assertEquals(emptyList<String>(), result.chordsInLine)
    }

    @Test
    fun parseToAlignedLine_emptyLine_returnsEmptyFields() {
        val result = ChordProParser.parseToAlignedLine("")
        assertEquals("", result.chordsLine)
        assertEquals("", result.lyricsLine)
        assertEquals(emptyList<String>(), result.chordsInLine)
    }

    @Test
    fun parseToAlignedLine_emptyAndBlankBrackets_areIgnored() {
        val emptyTag = ChordProParser.parseToAlignedLine("Olha []que [   ]linda")
        assertEquals("", emptyTag.chordsLine)
        assertEquals("Olha que linda", emptyTag.lyricsLine)
        assertEquals(emptyList<String>(), emptyTag.chordsInLine)
    }

    @Test
    fun parseToAlignedLine_chordsAtStartAndMiddle_alignsColumns() {
        val result = ChordProParser.parseToAlignedLine("[C]Olha que [G7]coisa mais linda")
        assertEquals("C        G7", result.chordsLine)
        assertEquals("Olha que coisa mais linda", result.lyricsLine)
        assertEquals(listOf("C", "G7"), result.chordsInLine)
    }

    @Test
    fun parseToAlignedLine_adjacentOrCloseChords_preventsOverlapWithSpace() {
        val result = ChordProParser.parseToAlignedLine("[F7M][G7]Oi")
        assertEquals("F7M G7", result.chordsLine)
        assertEquals("Oi", result.lyricsLine)
        assertEquals(listOf("F7M", "G7"), result.chordsInLine)
    }

    @Test
    fun parseToAlignedLine_longCloseChordsInMiddleOfWords_preventsFusion() {
        val result = ChordProParser.parseToAlignedLine("pa[Dm7(9)/C]la[G7(b13)]vra")
        assertEquals("  Dm7(9)/C G7(b13)", result.chordsLine)
        assertEquals("palavra", result.lyricsLine)
        assertEquals(listOf("Dm7(9)/C", "G7(b13)"), result.chordsInLine)
    }

    @Test
    fun parseToAlignedLine_zeroSemitones_preservesOriginalSpelling() {
        val result = ChordProParser.parseToAlignedLine(
            chordProLine = "[Db7M]Tom [F#m7]original",
            semitones = 0,
            useFlats = false
        )
        assertEquals("Db7M F#m7", result.chordsLine)
        assertEquals("Tom original", result.lyricsLine)
        assertEquals(listOf("Db7M", "F#m7"), result.chordsInLine)
    }

    @Test
    fun parseToAlignedLine_transposesComplexChord() {
        val result = ChordProParser.parseToAlignedLine(
            chordProLine = "No [Dm7(9)/C]tom certo",
            semitones = 2,
            useFlats = false
        )
        assertEquals("   Em7(9)/D", result.chordsLine)
        assertEquals("No tom certo", result.lyricsLine)
        assertEquals(listOf("Em7(9)/D"), result.chordsInLine)
    }
}

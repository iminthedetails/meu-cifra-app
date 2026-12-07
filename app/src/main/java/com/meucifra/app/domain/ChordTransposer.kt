package com.meucifra.app.domain

object ChordTransposer {
    private val sharps = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val flats  = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
    private val noteToIndex = mapOf(
        "C" to 0, "B#" to 0, "C#" to 1, "Db" to 1, "D" to 2, "D#" to 3, "Eb" to 3,
        "E" to 4, "Fb" to 4, "F" to 5, "E#" to 5, "F#" to 6, "Gb" to 6, "G" to 7,
        "G#" to 8, "Ab" to 8, "A" to 9, "A#" to 10, "Bb" to 10, "B" to 11, "Cb" to 11
    )
    private val chordRegex = Regex("^([A-G][#b]?)(.*?)(?:/([A-G][#b]?))?$")

    fun transpose(chord: String, semitones: Int, useFlats: Boolean = false): String {
        val trimmed = chord.trim()
        val match = chordRegex.matchEntire(trimmed) ?: return chord
        val root = match.groupValues[1]
        val quality = match.groupValues[2]
        val bass = match.groupValues[3]
        val newRoot = shiftNote(root, semitones, useFlats)
        val newBass = if (bass.isNotEmpty()) "/${shiftNote(bass, semitones, useFlats)}" else ""
        return "$newRoot$quality$newBass"
    }

    private fun shiftNote(note: String, semitones: Int, useFlats: Boolean): String {
        val currentIndex = noteToIndex[note] ?: return note
        val newIndex = ((currentIndex + semitones) % 12 + 12) % 12
        return if (useFlats) flats[newIndex] else sharps[newIndex]
    }
}

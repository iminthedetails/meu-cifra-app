package com.meucifra.app.data

import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.ChordShape

object ChordDbLoader {
    private val shapes: Map<String, ChordShape> = mapOf(
        "C"    to ChordShape(frets = listOf(-1, 3, 2, 0, 1, 0), fingers = listOf(0, 3, 2, 0, 1, 0), baseFret = 1),
        "D"    to ChordShape(frets = listOf(-1, -1, 0, 2, 3, 2), fingers = listOf(0, 0, 0, 1, 3, 2), baseFret = 1),
        "E"    to ChordShape(frets = listOf(0, 2, 2, 1, 0, 0), fingers = listOf(0, 2, 3, 1, 0, 0), baseFret = 1),
        "F"    to ChordShape(frets = listOf(1, 3, 3, 2, 1, 1), fingers = listOf(1, 3, 4, 2, 1, 1), baseFret = 1),
        "G"    to ChordShape(frets = listOf(3, 2, 0, 0, 0, 3), fingers = listOf(2, 1, 0, 0, 0, 3), baseFret = 1),
        "A"    to ChordShape(frets = listOf(-1, 0, 2, 2, 2, 0), fingers = listOf(0, 0, 1, 2, 3, 0), baseFret = 1),
        "B"    to ChordShape(frets = listOf(-1, 2, 4, 4, 4, 2), fingers = listOf(0, 1, 2, 3, 4, 1), baseFret = 2),
        "Am"   to ChordShape(frets = listOf(-1, 0, 2, 2, 1, 0), fingers = listOf(0, 0, 2, 3, 1, 0), baseFret = 1),
        "Dm"   to ChordShape(frets = listOf(-1, -1, 0, 2, 3, 1), fingers = listOf(0, 0, 0, 2, 3, 1), baseFret = 1),
        "Em"   to ChordShape(frets = listOf(0, 2, 2, 0, 0, 0), fingers = listOf(0, 2, 3, 0, 0, 0), baseFret = 1),
        "Bm7"  to ChordShape(frets = listOf(-1, 2, 4, 2, 3, 2), fingers = listOf(0, 1, 3, 1, 2, 1), baseFret = 2),
        "F7M"  to ChordShape(frets = listOf(-1, -1, 3, 2, 1, 0), fingers = listOf(0, 0, 3, 2, 1, 0), baseFret = 1),
        "G7"   to ChordShape(frets = listOf(3, 2, 0, 0, 0, 1), fingers = listOf(3, 2, 0, 0, 0, 1), baseFret = 1),
        "C7M"  to ChordShape(frets = listOf(-1, 3, 2, 0, 0, 0), fingers = listOf(0, 3, 2, 0, 0, 0), baseFret = 1),
        "Dm7"  to ChordShape(frets = listOf(-1, -1, 0, 2, 1, 1), fingers = listOf(0, 0, 0, 2, 1, 1), baseFret = 1)
    )

    fun getShape(chordLabel: String): ChordShape? {
        val normalized = chordLabel.replace(" ", "").trim()
        if (normalized.isEmpty()) return null

        shapes[normalized]?.let { return it }

        val sharpForm = ChordTransposer.transpose(normalized, semitones = 0, useFlats = false)
        shapes[sharpForm]?.let { return it }

        val flatForm = ChordTransposer.transpose(normalized, semitones = 0, useFlats = true)
        return shapes[flatForm]
    }
}

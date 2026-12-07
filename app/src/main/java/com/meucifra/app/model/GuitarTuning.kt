package com.meucifra.app.model

enum class GuitarTuning(
    val label: String,
    val notes: String,
    val semitoneOffset: Int,
    val stringNotes: List<String>,
    val stringFrequenciesHz: List<Double>
) {
    STANDARD(
        label = "Padrão (E)",
        notes = "E A D G B E",
        semitoneOffset = 0,
        stringNotes = listOf("E", "A", "D", "G", "B", "E"),
        stringFrequenciesHz = listOf(82.41, 110.00, 146.83, 196.00, 246.94, 329.63)
    ),
    EB_STANDARD(
        label = "Meio tom abaixo (Eb)",
        notes = "Eb Ab Db Gb Bb Eb",
        semitoneOffset = -1,
        stringNotes = listOf("Eb", "Ab", "Db", "Gb", "Bb", "Eb"),
        stringFrequenciesHz = listOf(77.78, 103.83, 138.59, 185.00, 233.08, 311.13)
    ),
    D_STANDARD(
        label = "1 tom abaixo (D)",
        notes = "D G C F A D",
        semitoneOffset = -2,
        stringNotes = listOf("D", "G", "C", "F", "A", "D"),
        stringFrequenciesHz = listOf(73.42, 98.00, 130.81, 174.61, 220.00, 293.66)
    ),
    DROP_D(
        label = "Drop D",
        notes = "D A D G B E",
        semitoneOffset = 0,
        stringNotes = listOf("D", "A", "D", "G", "B", "E"),
        stringFrequenciesHz = listOf(73.42, 110.00, 146.83, 196.00, 246.94, 329.63)
    ),
    DROP_C_SHARP(
        label = "Drop C#",
        notes = "C# G# C# F# A# D#",
        semitoneOffset = -1,
        stringNotes = listOf("C#", "G#", "C#", "F#", "A#", "D#"),
        stringFrequenciesHz = listOf(69.30, 103.83, 138.59, 185.00, 233.08, 311.13)
    ),
    DADGAD(
        label = "DADGAD",
        notes = "D A D G A D",
        semitoneOffset = 0,
        stringNotes = listOf("D", "A", "D", "G", "A", "D"),
        stringFrequenciesHz = listOf(73.42, 110.00, 146.83, 196.00, 220.00, 293.66)
    );

    companion object {
        fun fromId(id: String?): GuitarTuning {
            if (id.isNullOrBlank()) return STANDARD
            return entries.firstOrNull { it.name.equals(id.trim(), ignoreCase = true) } ?: STANDARD
        }
    }
}

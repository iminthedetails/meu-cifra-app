package com.meucifra.app.domain

data class AlignedLine(
    val chordsLine: String,
    val lyricsLine: String,
    val chordsInLine: List<String>
)

object ChordProParser {
    private val tagRegex = Regex("\\[([^\\]]*)\\]")

    fun transposeLine(line: String, semitones: Int, useFlats: Boolean): String {
        if (semitones == 0) return line
        return tagRegex.replace(line) { match ->
            val chord = match.groupValues[1]
            if (chord.isBlank()) {
                match.value
            } else {
                "[${ChordTransposer.transpose(chord, semitones, useFlats)}]"
            }
        }
    }

    fun parseToAlignedLine(
        chordProLine: String,
        semitones: Int = 0,
        useFlats: Boolean = false
    ): AlignedLine {
        val transposed = transposeLine(chordProLine, semitones, useFlats)
        val lyricsBuilder = StringBuilder()
        val chordsBuilder = StringBuilder()
        val extractedChords = mutableListOf<String>()

        var lastIndex = 0
        for (match in tagRegex.findAll(transposed)) {
            val textBefore = transposed.substring(lastIndex, match.range.first)
            lyricsBuilder.append(textBefore)

            val chord = match.groupValues[1].trim()
            if (chord.isNotBlank()) {
                extractedChords.add(chord)

                val targetColumn = lyricsBuilder.length
                val minColumn = if (chordsBuilder.isEmpty()) 0 else chordsBuilder.length + 1
                val insertColumn = maxOf(targetColumn, minColumn)

                while (chordsBuilder.length < insertColumn) {
                    chordsBuilder.append(' ')
                }
                chordsBuilder.append(chord)
            }

            lastIndex = match.range.last + 1
        }

        if (lastIndex < transposed.length) {
            lyricsBuilder.append(transposed.substring(lastIndex))
        }

        return AlignedLine(
            chordsLine = chordsBuilder.toString().trimEnd(),
            lyricsLine = lyricsBuilder.toString(),
            chordsInLine = extractedChords
        )
    }
}

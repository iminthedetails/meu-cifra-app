package com.meucifra.app.data

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.meucifra.app.domain.ChordProParser
import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.ChordShape
import com.meucifra.app.model.GuitarTuning
import com.meucifra.app.model.SongChart
import java.io.OutputStream
import java.util.Locale

object ChartPdfExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN // 515f
    private const val CHORD_MAX_Y = 780f
    private const val PAGE_MAX_Y = 800f
    private const val CHORD_COLUMNS = 4
    private const val CHORD_ROW_HEIGHT = 36f
    private const val DIAGRAM_COLUMNS = 5
    private const val DIAGRAM_CELL_WIDTH = (595f - 80f) / 5f
    private const val DIAGRAM_CELL_HEIGHT = 105f

    fun export(
        chart: SongChart,
        semitoneShift: Int,
        useFlats: Boolean,
        outputStream: OutputStream,
        shapeProvider: (String) -> ChordShape?,
        capoFret: Int = 0,
        selectedTuning: GuitarTuning = GuitarTuning.STANDARD
    ) {
        val displayShift = semitoneShift - capoFret - selectedTuning.semitoneOffset
        val pdfDocument = PdfDocument()
        try {
            var pageNumber = 1
            var page = pdfDocument.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
            var canvas = page.canvas

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 12f
            }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.LTGRAY
                strokeWidth = 1f
            }
            val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.GRAY
                textSize = 10f
            }
            val chordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            var cursorY = MARGIN + 18f
            canvas.drawText(truncateText(chart.title, titlePaint, CONTENT_WIDTH), MARGIN, cursorY, titlePaint)
            cursorY += 20f

            val transposeText = when {
                semitoneShift > 0 -> "Transposto: +$semitoneShift semitons"
                semitoneShift < 0 -> "Transposto: $semitoneShift semitons"
                else -> "Tom original"
            }
            val capoText = if (capoFret > 0) "  •  Capo: ${capoFret}ª casa" else ""
            val subtitle = truncateText(
                "${chart.artist}  •  ${chart.bpm} BPM  •  $transposeText$capoText",
                subtitlePaint,
                CONTENT_WIDTH
            )
            canvas.drawText(subtitle, MARGIN, cursorY, subtitlePaint)
            if (selectedTuning != GuitarTuning.STANDARD) {
                cursorY += 16f
                val tuningLine = truncateText(
                    "Afinação: ${selectedTuning.label} (${selectedTuning.notes})",
                    subtitlePaint,
                    CONTENT_WIDTH
                )
                canvas.drawText(tuningLine, MARGIN, cursorY, subtitlePaint)
            }
            cursorY += 12f
            canvas.drawLine(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY, dividerPaint)
            cursorY += 26f

            if (chart.chordProLines.isNotEmpty()) {
                val monoChordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 11f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                val monoLyricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.DKGRAY
                    textSize = 11f
                    typeface = Typeface.MONOSPACE
                }

                chart.chordProLines.forEach { line ->
                    val aligned = ChordProParser.parseToAlignedLine(line, displayShift, useFlats)
                    val wrappedChords = if (aligned.chordsLine.isNotEmpty()) {
                        wrapText(aligned.chordsLine, monoChordPaint, CONTENT_WIDTH)
                    } else {
                        emptyList()
                    }
                    val wrappedLyrics = wrapText(aligned.lyricsLine, monoLyricPaint, CONTENT_WIDTH)
                    val neededHeight = (wrappedChords.size * 13f) + (wrappedLyrics.size * 14f) + 4f

                    if (cursorY + neededHeight > PAGE_MAX_Y) {
                        pdfDocument.finishPage(page)
                        pageNumber++
                        page = pdfDocument.startPage(
                            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                        )
                        canvas = page.canvas
                        cursorY = MARGIN + 18f
                    }

                    wrappedChords.forEach { chunk ->
                        canvas.drawText(chunk, MARGIN, cursorY, monoChordPaint)
                        cursorY += 13f
                    }
                    wrappedLyrics.forEach { chunk ->
                        canvas.drawText(chunk, MARGIN, cursorY, monoLyricPaint)
                        cursorY += 14f
                    }
                    cursorY += 4f
                }
            } else {
                val colWidth = CONTENT_WIDTH / CHORD_COLUMNS

                chart.chords.forEachIndexed { index, chord ->
                    val col = index % CHORD_COLUMNS
                    if (col == 0 && cursorY > CHORD_MAX_Y) {
                        pdfDocument.finishPage(page)
                        pageNumber++
                        page = pdfDocument.startPage(
                            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                        )
                        canvas = page.canvas
                        cursorY = MARGIN + 18f
                    }

                    val x = MARGIN + col * colWidth
                    val totalSec = (chord.startMs / 1000L).coerceAtLeast(0L)
                    val minutes = totalSec / 60L
                    val seconds = totalSec % 60L
                    val formattedTime = String.format(Locale.US, "%02d:%02d", minutes, seconds)

                    val displayedChord = if (displayShift == 0) {
                        chord.label
                    } else {
                        ChordTransposer.transpose(chord.label, displayShift, useFlats)
                    }

                    canvas.drawText(formattedTime, x, cursorY, timePaint)
                    canvas.drawText(displayedChord, x, cursorY + 15f, chordPaint)

                    if (col == CHORD_COLUMNS - 1 || index == chart.chords.lastIndex) {
                        cursorY += CHORD_ROW_HEIGHT
                    }
                }
            }

            val chordsFromEvents = chart.chords.map { event ->
                if (displayShift == 0) event.label
                else ChordTransposer.transpose(event.label, displayShift, useFlats)
            }
            val chordsFromSheet = if (chart.chordProLines.isNotEmpty()) {
                chart.chordProLines.flatMap { line ->
                    ChordProParser.parseToAlignedLine(line, displayShift, useFlats).chordsInLine
                }
            } else {
                emptyList()
            }

            val uniqueDiagrams: List<Pair<String, ChordShape>> = (chordsFromSheet + chordsFromEvents)
                .filter { it != "N" && it.isNotBlank() }
                .distinct()
                .mapNotNull { label -> shapeProvider(label)?.let { shape -> label to shape } }

            if (uniqueDiagrams.isNotEmpty()) {
                cursorY += 12f
                if (cursorY + 20f + DIAGRAM_CELL_HEIGHT > PAGE_MAX_Y) {
                    pdfDocument.finishPage(page)
                    pageNumber++
                    page = pdfDocument.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                    )
                    canvas = page.canvas
                    cursorY = MARGIN + 18f
                }

                canvas.drawText("Diagramas (Violão)", MARGIN, cursorY, sectionPaint)
                cursorY += 16f

                uniqueDiagrams.forEachIndexed { index, (chordName, shape) ->
                    val col = index % DIAGRAM_COLUMNS
                    if (col == 0 && cursorY + DIAGRAM_CELL_HEIGHT > PAGE_MAX_Y) {
                        pdfDocument.finishPage(page)
                        pageNumber++
                        page = pdfDocument.startPage(
                            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                        )
                        canvas = page.canvas
                        cursorY = MARGIN + 18f
                    }

                    val left = MARGIN + col * DIAGRAM_CELL_WIDTH
                    drawChordDiagram(
                        canvas = canvas,
                        left = left,
                        top = cursorY,
                        boxWidth = DIAGRAM_CELL_WIDTH,
                        boxHeight = DIAGRAM_CELL_HEIGHT,
                        chordName = chordName,
                        shape = shape
                    )

                    if (col == DIAGRAM_COLUMNS - 1 || index == uniqueDiagrams.lastIndex) {
                        cursorY += DIAGRAM_CELL_HEIGHT
                    }
                }
            }

            pdfDocument.finishPage(page)
            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
    }

    private fun truncateText(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || paint.measureText(text) <= maxWidth) return text
        val ellipsis = "..."
        val ellipsisWidth = paint.measureText(ellipsis)
        val count = paint.breakText(text, true, (maxWidth - ellipsisWidth).coerceAtLeast(0f), null)
        return text.substring(0, count.coerceAtLeast(0)) + ellipsis
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            val count = paint.breakText(text, start, text.length, true, maxWidth, null)
            if (count <= 0) break
            lines.add(text.substring(start, start + count))
            start += count
        }
        return if (lines.isEmpty()) listOf("") else lines
    }

    private fun drawChordDiagram(
        canvas: Canvas,
        left: Float,
        top: Float,
        boxWidth: Float,
        boxHeight: Float,
        chordName: String,
        shape: ChordShape
    ) {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 1f
        }
        val nutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 3f
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; style = Paint.Style.FILL
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val smallTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 7.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fingerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 6.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        canvas.drawText(chordName, left + boxWidth / 2f, top + 12f, titlePaint)

        val numStrings = 6
        val numFrets = 5
        val gridLeft = left + boxWidth * 0.20f
        val gridTop = top + 26f
        val gridWidth = boxWidth * 0.70f
        val gridHeight = boxHeight - 34f
        val stringSpacing = gridWidth / (numStrings - 1)
        val fretSpacing = gridHeight / numFrets

        for (s in 0 until numStrings) {
            val x = gridLeft + s * stringSpacing
            canvas.drawLine(x, gridTop, x, gridTop + gridHeight, linePaint)
        }
        for (f in 0..numFrets) {
            val y = gridTop + f * fretSpacing
            val paint = if (f == 0 && shape.baseFret == 1) nutPaint else linePaint
            canvas.drawLine(gridLeft, y, gridLeft + gridWidth, y, paint)
        }
        if (shape.baseFret > 1) {
            val labelY = gridTop + (fretSpacing / 2f) - (smallTextPaint.descent() + smallTextPaint.ascent()) / 2f
            canvas.drawText("${shape.baseFret}ª", gridLeft - 10f, labelY, smallTextPaint)
        }

        val dotRadius = stringSpacing * 0.36f
        val topMarkerY = gridTop - 7f

        shape.frets.take(numStrings).forEachIndexed { stringIndex, fret ->
            val x = gridLeft + stringIndex * stringSpacing
            when {
                fret == -1 -> {
                    val xY = topMarkerY - (smallTextPaint.descent() + smallTextPaint.ascent()) / 2f
                    canvas.drawText("X", x, xY, smallTextPaint)
                }
                fret == 0 -> canvas.drawCircle(x, topMarkerY, 2.5f, linePaint)
                fret > 0 -> {
                    val relativeFret = fret - shape.baseFret + 1
                    if (relativeFret in 1..numFrets) {
                        val y = gridTop + (relativeFret - 0.5f) * fretSpacing
                        canvas.drawCircle(x, y, dotRadius, dotPaint)
                        val finger = shape.fingers.getOrElse(stringIndex) { 0 }
                        if (finger > 0) {
                            val fingerY = y - (fingerTextPaint.descent() + fingerTextPaint.ascent()) / 2f
                            canvas.drawText(finger.toString(), x, fingerY, fingerTextPaint)
                        }
                    }
                }
            }
        }
    }
}

package com.meucifra.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meucifra.app.model.ChordShape

@Composable
fun GuitarChordDiagram(
    chordName: String,
    shape: ChordShape,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.onSurface,
    dotColor: Color = MaterialTheme.colorScheme.primary,
    fingerTextColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    val textMeasurer = rememberTextMeasurer()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = chordName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = lineColor
        )
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .width(120.dp)
                .height(140.dp)
        ) {
            val numStrings = 6
            val numFrets = 5
            val paddingLeft = size.width * 0.20f
            val paddingRight = size.width * 0.10f
            val paddingTop = size.height * 0.16f
            val paddingBottom = size.height * 0.08f
            val gridWidth = size.width - paddingLeft - paddingRight
            val gridHeight = size.height - paddingTop - paddingBottom
            val stringSpacing = gridWidth / (numStrings - 1)
            val fretSpacing = gridHeight / numFrets

            for (s in 0 until numStrings) {
                val x = paddingLeft + s * stringSpacing
                drawLine(
                    color = lineColor.copy(alpha = 0.7f),
                    start = Offset(x, paddingTop),
                    end = Offset(x, paddingTop + gridHeight),
                    strokeWidth = 1.5.dp.toPx()
                )
            }

            for (f in 0..numFrets) {
                val y = paddingTop + f * fretSpacing
                val isNut = (f == 0 && shape.baseFret == 1)
                drawLine(
                    color = lineColor,
                    start = Offset(paddingLeft, y),
                    end = Offset(paddingLeft + gridWidth, y),
                    strokeWidth = if (isNut) 4.dp.toPx() else 1.5.dp.toPx()
                )
            }

            if (shape.baseFret > 1) {
                val fretLabel = "${shape.baseFret}ª"
                val textLayout = textMeasurer.measure(
                    text = fretLabel,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = lineColor)
                )
                drawText(
                    textLayoutResult = textLayout,
                    topLeft = Offset(
                        x = paddingLeft - textLayout.size.width - 6.dp.toPx(),
                        y = paddingTop + (fretSpacing / 2f) - (textLayout.size.height / 2f)
                    )
                )
            }

            val dotRadius = stringSpacing * 0.38f
            shape.frets.take(numStrings).forEachIndexed { stringIndex, fret ->
                val x = paddingLeft + stringIndex * stringSpacing
                val topMarkerY = paddingTop - 12.dp.toPx()
                when {
                    fret == -1 -> {
                        val xLayout = textMeasurer.measure(
                            text = "X",
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = lineColor)
                        )
                        drawText(
                            textLayoutResult = xLayout,
                            topLeft = Offset(
                                x = x - xLayout.size.width / 2f,
                                y = topMarkerY - xLayout.size.height / 2f
                            )
                        )
                    }
                    fret == 0 -> {
                        drawCircle(
                            color = lineColor,
                            radius = 4.dp.toPx(),
                            center = Offset(x, topMarkerY),
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                    fret > 0 -> {
                        val relativeFret = fret - shape.baseFret + 1
                        if (relativeFret in 1..numFrets) {
                            val y = paddingTop + (relativeFret - 0.5f) * fretSpacing
                            drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
                            val finger = shape.fingers.getOrElse(stringIndex) { 0 }
                            if (finger > 0) {
                                val fingerLayout = textMeasurer.measure(
                                    text = finger.toString(),
                                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, color = fingerTextColor)
                                )
                                drawText(
                                    textLayoutResult = fingerLayout,
                                    topLeft = Offset(
                                        x = x - fingerLayout.size.width / 2f,
                                        y = y - fingerLayout.size.height / 2f
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

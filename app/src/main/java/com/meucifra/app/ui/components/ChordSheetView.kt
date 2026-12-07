package com.meucifra.app.ui.components

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meucifra.app.domain.ChordProParser
import androidx.compose.foundation.interaction.DragInteraction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun ChordSheetView(
    chordProLines: List<String>,
    semitoneShift: Int,
    useFlats: Boolean,
    onChordClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lazyListState = rememberLazyListState()
    var autoScroll by remember { mutableStateOf(false) }

    val uniqueChords = remember(chordProLines, semitoneShift, useFlats) {
        chordProLines
            .flatMap { line ->
                ChordProParser.parseToAlignedLine(line, semitoneShift, useFlats).chordsInLine
            }
            .filter { it != "N" && it.isNotBlank() }
            .distinct()
    }

    LaunchedEffect(lazyListState) {
        lazyListState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                autoScroll = false
            }
        }
    }

    LaunchedEffect(autoScroll) {
        if (!autoScroll) return@LaunchedEffect
        try {
            while (autoScroll && lazyListState.canScrollForward) {
                lazyListState.animateScrollBy(1.5f)
                delay(16L)
            }
        } catch (_: CancellationException) {
            // Cancelled by user interaction or composition exit
        } finally {
            autoScroll = false
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                uniqueChords.forEach { chord ->
                    AssistChip(
                        onClick = { onChordClick(chord) },
                        label = {
                            Text(
                                text = chord,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    )
                }
            }

            FilterChip(
                selected = autoScroll,
                onClick = { autoScroll = !autoScroll },
                label = { Text("Rolagem") },
                modifier = Modifier.padding(start = 8.dp)
            )
        }

        LazyColumn(
            state = lazyListState,
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(chordProLines) { line ->
                val aligned = remember(line, semitoneShift, useFlats) {
                    ChordProParser.parseToAlignedLine(line, semitoneShift, useFlats)
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (aligned.chordsLine.isNotEmpty()) {
                        Text(
                            text = aligned.chordsLine,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text(
                        text = aligned.lyricsLine,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            item {
                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }
}

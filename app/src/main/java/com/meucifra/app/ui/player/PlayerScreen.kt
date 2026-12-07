package com.meucifra.app.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.ChordShape
import com.meucifra.app.ui.components.GuitarChordDiagram

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    chordShapeProvider: (String) -> ChordShape? = { null }
) {
    val uiState by viewModel.uiState.collectAsState()
    val chart = uiState.chart
    val chords = chart?.chords.orEmpty()
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.activeChordIndex) {
        if (uiState.activeChordIndex in chords.indices) {
            listState.animateScrollToItem(uiState.activeChordIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        val youtubeId = chart?.youtubeId
        if (youtubeId != null) {
            YouTubePlayerBox(
                videoId = youtubeId,
                onTimeUpdate = viewModel::onTimeUpdate,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (chart != null) {
            Text(
                text = chart.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = chart.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = { viewModel.shiftSemitones(-1) }) {
                Text("-1")
            }
            val shiftLabel = when {
                uiState.semitoneShift > 0 -> "+${uiState.semitoneShift}"
                uiState.semitoneShift < 0 -> "${uiState.semitoneShift}"
                else -> "Original"
            }
            Text(
                text = shiftLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            OutlinedButton(onClick = { viewModel.shiftSemitones(1) }) {
                Text("+1")
            }
            Button(onClick = viewModel::toggleFlats) {
                Text(if (uiState.useFlats) "b" else "#")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            val activeChord = chords.getOrNull(uiState.activeChordIndex)
            val nextChord = chords.getOrNull(uiState.activeChordIndex + 1)

            if (activeChord != null) {
                val transposedCurrent = ChordTransposer.transpose(
                    activeChord.label,
                    uiState.semitoneShift,
                    uiState.useFlats
                )
                val shape = chordShapeProvider(transposedCurrent)

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (shape != null) {
                        GuitarChordDiagram(
                            chordName = transposedCurrent,
                            shape = shape
                        )
                    } else {
                        Text(
                            text = transposedCurrent,
                            style = MaterialTheme.typography.displayLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (nextChord != null) {
                        val transposedNext = ChordTransposer.transpose(
                            nextChord.label,
                            uiState.semitoneShift,
                            uiState.useFlats
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Próximo: $transposedNext",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Text(
                    text = "Aguardando acorde...",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(chords) { index, chordEvent ->
                val isActive = index == uiState.activeChordIndex
                val label = ChordTransposer.transpose(
                    chordEvent.label,
                    uiState.semitoneShift,
                    uiState.useFlats
                )
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Surface(
                        color = androidx.compose.ui.graphics.Color.Transparent,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            color = if (isActive) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

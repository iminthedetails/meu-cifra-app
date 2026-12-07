package com.meucifra.app.ui.player

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meucifra.app.data.ChartPdfExporter
import com.meucifra.app.data.ChordDbLoader
import com.meucifra.app.data.ReferenceTonePlayer
import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.ChordShape
import com.meucifra.app.model.GuitarTuning
import com.meucifra.app.ui.components.ChordEditDialog
import com.meucifra.app.ui.components.ChordSheetView
import com.meucifra.app.ui.components.GuitarChordDiagram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    chordShapeProvider: (String) -> ChordShape? = ChordDbLoader::getShape
) {
    val uiState by viewModel.uiState.collectAsState()
    val chart = uiState.chart
    val chords = chart?.chords.orEmpty()
    val listState = rememberLazyListState()
    var editingChordIndex by remember { mutableStateOf<Int?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedSheetChord by remember { mutableStateOf<String?>(null) }
    var lastPositionSeconds by remember { mutableFloatStateOf(0f) }
    var capoMenuExpanded by remember { mutableStateOf(false) }
    var tuningDialogVisible by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val currentChart = uiState.chart
        val transpose = uiState.transposeSteps
        val capo = uiState.capoFret
        val tuning = uiState.selectedTuning
        val flats = uiState.useFlats
        if (uri != null && currentChart != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val result = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                        ChartPdfExporter.export(
                            chart = currentChart,
                            semitoneShift = transpose,
                            useFlats = flats,
                            outputStream = outputStream,
                            shapeProvider = chordShapeProvider,
                            capoFret = capo,
                            selectedTuning = tuning
                        )
                    } ?: error("Não foi possível abrir o arquivo de destino.")
                }
                withContext(Dispatchers.Main) {
                    val message = if (result.isSuccess) {
                        "PDF salvo com sucesso"
                    } else {
                        "Erro ao salvar PDF: ${result.exceptionOrNull()?.localizedMessage ?: "desconhecido"}"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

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
            val headerParts = buildList {
                add("Tom: ${uiState.soundingKey ?: chart.originalKey}")
                if (uiState.selectedTuning != GuitarTuning.STANDARD) {
                    add("Afinação: ${shortTuningName(uiState.selectedTuning)}")
                }
                if (uiState.capoFret > 0) {
                    add("Capo ${uiState.capoFret}ª")
                }
            }
            Text(
                text = headerParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        val tabs = listOf("Player", "Cifra")
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            tabs.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size)
                ) {
                    Text(label)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
        ) {
            OutlinedButton(onClick = { viewModel.shiftSemitones(-1) }) {
                Text("-1")
            }
            val shiftLabel = when {
                uiState.transposeSteps > 0 -> "+${uiState.transposeSteps}"
                uiState.transposeSteps < 0 -> "${uiState.transposeSteps}"
                else -> "Original"
            }
            Text(
                text = shiftLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(horizontal = 8.dp)
            )
            OutlinedButton(onClick = { viewModel.shiftSemitones(1) }) {
                Text("+1")
            }
            Button(onClick = viewModel::toggleFlats) {
                Text(if (uiState.useFlats) "b" else "#")
            }
            Box {
                FilterChip(
                    selected = uiState.capoFret > 0,
                    onClick = { capoMenuExpanded = true },
                    label = {
                        Text(if (uiState.capoFret > 0) "Capo ${uiState.capoFret}ª" else "Capo")
                    }
                )
                DropdownMenu(
                    expanded = capoMenuExpanded,
                    onDismissRequest = { capoMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Sem capo (0)") },
                        onClick = {
                            viewModel.setCapo(0)
                            capoMenuExpanded = false
                        }
                    )
                    for (fret in 1..9) {
                        DropdownMenuItem(
                            text = { Text("${fret}ª casa") },
                            onClick = {
                                viewModel.setCapo(fret)
                                capoMenuExpanded = false
                            }
                        )
                    }
                }
            }
            FilterChip(
                selected = uiState.selectedTuning != GuitarTuning.STANDARD,
                onClick = { tuningDialogVisible = true },
                label = {
                    Text(
                        if (uiState.selectedTuning == GuitarTuning.STANDARD) {
                            "Afinação"
                        } else {
                            shortTuningName(uiState.selectedTuning)
                        }
                    )
                }
            )
            OutlinedButton(
                onClick = {
                    val safeFileName = (chart?.title ?: "cifra")
                        .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
                        .ifBlank { "cifra" }
                    pdfLauncher.launch("$safeFileName.pdf")
                },
                enabled = chart != null
            ) {
                Text("PDF")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selectedTab == 0) {
            val youtubeId = chart?.youtubeId
            if (youtubeId != null) {
                YouTubePlayerBox(
                    videoId = youtubeId,
                    initialSeconds = lastPositionSeconds,
                    onTimeUpdate = { ms ->
                        lastPositionSeconds = ms / 1000f
                        viewModel.onTimeUpdate(ms)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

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

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable(enabled = uiState.activeChordIndex >= 0) {
                        editingChordIndex = uiState.activeChordIndex
                    }
                ) {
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
                    modifier = Modifier.clickable { editingChordIndex = index },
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
        } else {
            val chordProLines = chart?.chordProLines.orEmpty()
            if (chordProLines.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Nenhuma cifra com letra disponível para esta música.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { selectedTab = 0 }) {
                            Text("Voltar ao Player")
                        }
                    }
                }
            } else {
                ChordSheetView(
                    chordProLines = chordProLines,
                    semitoneShift = uiState.semitoneShift,
                    useFlats = uiState.useFlats,
                    onChordClick = { selectedSheetChord = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }

    val sheetChord = selectedSheetChord
    if (sheetChord != null) {
        val shape = chordShapeProvider(sheetChord)
        AlertDialog(
            onDismissRequest = { selectedSheetChord = null },
            title = { Text(sheetChord) },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (shape != null) {
                        GuitarChordDiagram(chordName = sheetChord, shape = shape)
                    } else {
                        Text("Diagrama não encontrado para $sheetChord.")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedSheetChord = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    val indexToEdit = editingChordIndex
    if (indexToEdit != null && indexToEdit in chords.indices) {
        val displayedChord = ChordTransposer.transpose(
            chords[indexToEdit].label,
            uiState.semitoneShift,
            uiState.useFlats
        )
        ChordEditDialog(
            initialDisplayedChord = displayedChord,
            semitoneShift = uiState.semitoneShift,
            useFlats = uiState.useFlats,
            onDismiss = { editingChordIndex = null },
            onConfirm = { newLabel ->
                viewModel.updateChordLabel(indexToEdit, newLabel)
                editingChordIndex = null
            }
        )
    }

    if (tuningDialogVisible) {
        val tonePlayer = remember { ReferenceTonePlayer() }
        var playingStringIndex by remember { mutableStateOf<Int?>(null) }

        DisposableEffect(Unit) {
            onDispose { tonePlayer.stop() }
        }

        LaunchedEffect(playingStringIndex) {
            if (playingStringIndex != null) {
                kotlinx.coroutines.delay(2000L)
                playingStringIndex = null
            }
        }

        AlertDialog(
            onDismissRequest = { tuningDialogVisible = false },
            title = { Text("Afinação do violão") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ouvir cordas",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(
                            onClick = {
                                tonePlayer.stop()
                                playingStringIndex = null
                            }
                        ) {
                            Text("Parar")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        uiState.selectedTuning.stringNotes.forEachIndexed { index, note ->
                            val isPlaying = playingStringIndex == index
                            val stringNumber = 6 - index
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val freq = uiState.selectedTuning.stringFrequenciesHz[index]
                                        playingStringIndex = index
                                        coroutineScope.launch(Dispatchers.Default) {
                                            tonePlayer.play(freq)
                                        }
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isPlaying) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "$stringNumber",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isPlaying) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Text(
                                        text = note,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPlaying) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    GuitarTuning.entries.forEach { tuning ->
                        val isSelected = tuning == uiState.selectedTuning
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    tonePlayer.stop()
                                    playingStringIndex = null
                                    viewModel.setTuning(tuning)
                                    tuningDialogVisible = false
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = tuning.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Text(
                                    text = tuning.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { tuningDialogVisible = false }) {
                    Text("Fechar")
                }
            }
        )
    }
}

private fun shortTuningName(tuning: GuitarTuning): String = when (tuning) {
    GuitarTuning.STANDARD -> "E"
    GuitarTuning.EB_STANDARD -> "Eb"
    GuitarTuning.D_STANDARD -> "D"
    GuitarTuning.DROP_D -> "Drop D"
    GuitarTuning.DROP_C_SHARP -> "Drop C#"
    GuitarTuning.DADGAD -> "DADGAD"
}

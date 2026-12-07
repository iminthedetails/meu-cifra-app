package com.meucifra.app.ui.player

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meucifra.app.data.ChartRepository
import com.meucifra.app.domain.ChordSyncEngine
import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.GuitarTuning
import com.meucifra.app.model.SongChart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val chart: SongChart? = null,
    val transposeSteps: Int = 0,
    val capoFret: Int = 0,
    val selectedTuning: GuitarTuning = GuitarTuning.STANDARD,
    val useFlats: Boolean = false,
    val activeChordIndex: Int = -1
) {
    val displayShift: Int
        get() = transposeSteps - capoFret - selectedTuning.semitoneOffset

    val semitoneShift: Int
        get() = displayShift

    val soundingKey: String?
        get() = chart?.originalKey?.let { key ->
            if (transposeSteps == 0) key else ChordTransposer.transpose(key, transposeSteps, useFlats)
        }
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val chartRepository = ChartRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching {
                chartRepository.loadChart(id = "sample_chart")
            }.onSuccess { chart ->
                _uiState.update {
                    it.copy(
                        chart = chart,
                        capoFret = chart.capo.coerceIn(0, 11),
                        selectedTuning = GuitarTuning.fromId(chart.tuning)
                    )
                }
            }.onFailure { error ->
                Log.e(TAG, "Erro ao carregar cifra inicial.", error)
            }
        }
    }

    fun onTimeUpdate(positionMs: Long) {
        val currentState = _uiState.value
        val chords = currentState.chart?.chords ?: return
        val newIndex = ChordSyncEngine.findActiveChordIndex(chords, positionMs)
        if (newIndex != currentState.activeChordIndex) {
            _uiState.update { it.copy(activeChordIndex = newIndex) }
        }
    }

    fun shiftSemitones(delta: Int) {
        _uiState.update { it.copy(transposeSteps = it.transposeSteps + delta) }
    }

    fun setCapo(fret: Int) {
        val clampedFret = fret.coerceIn(0, 11)
        val currentChart = _uiState.value.chart
        if (currentChart != null) {
            val updatedChart = currentChart.copy(capo = clampedFret)
            _uiState.update { it.copy(capoFret = clampedFret, chart = updatedChart) }
            viewModelScope.launch {
                chartRepository.saveChart(updatedChart)
            }
        } else {
            _uiState.update { it.copy(capoFret = clampedFret) }
        }
    }

    fun setTuning(newTuning: GuitarTuning) {
        val currentChart = _uiState.value.chart
        if (currentChart != null) {
            val updatedChart = currentChart.copy(tuning = newTuning.name)
            _uiState.update { it.copy(selectedTuning = newTuning, chart = updatedChart) }
            viewModelScope.launch {
                chartRepository.saveChart(updatedChart)
            }
        } else {
            _uiState.update { it.copy(selectedTuning = newTuning) }
        }
    }

    fun toggleFlats() {
        _uiState.update { it.copy(useFlats = !it.useFlats) }
    }

    fun updateChordLabel(index: Int, newDisplayedLabel: String) {
        val state = _uiState.value
        val currentChart = state.chart ?: return
        if (index !in currentChart.chords.indices) return

        val trimmed = newDisplayedLabel.trim()
        val originalLabel = if (state.displayShift == 0) {
            trimmed
        } else {
            ChordTransposer.transpose(trimmed, -state.displayShift, state.useFlats)
        }

        val updatedChords = currentChart.chords.mapIndexed { i, event ->
            if (i == index) event.copy(label = originalLabel) else event
        }
        val updatedChart = currentChart.copy(chords = updatedChords)
        _uiState.update { it.copy(chart = updatedChart) }

        viewModelScope.launch {
            chartRepository.saveChart(updatedChart)
        }
    }

    companion object {
        private const val TAG = "PlayerViewModel"
    }
}

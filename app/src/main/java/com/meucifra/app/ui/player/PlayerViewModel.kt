package com.meucifra.app.ui.player

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meucifra.app.data.ChartRepository
import com.meucifra.app.domain.ChordSyncEngine
import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.SongChart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val chart: SongChart? = null,
    val semitoneShift: Int = 0,
    val useFlats: Boolean = false,
    val activeChordIndex: Int = -1
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val chartRepository = ChartRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching {
                chartRepository.loadChart(id = "sample_chart")
            }.onSuccess { chart ->
                _uiState.update { it.copy(chart = chart) }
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
        _uiState.update { it.copy(semitoneShift = it.semitoneShift + delta) }
    }

    fun toggleFlats() {
        _uiState.update { it.copy(useFlats = !it.useFlats) }
    }

    fun updateChordLabel(index: Int, newDisplayedLabel: String) {
        val state = _uiState.value
        val currentChart = state.chart ?: return
        if (index !in currentChart.chords.indices) return

        val trimmed = newDisplayedLabel.trim()
        val originalLabel = if (state.semitoneShift == 0) {
            trimmed
        } else {
            ChordTransposer.transpose(trimmed, -state.semitoneShift, state.useFlats)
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

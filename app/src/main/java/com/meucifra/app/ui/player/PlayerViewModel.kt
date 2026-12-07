package com.meucifra.app.ui.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.meucifra.app.domain.ChordSyncEngine
import com.meucifra.app.model.ChordEvent
import com.meucifra.app.model.SongChart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class PlayerUiState(
    val chart: SongChart? = null,
    val semitoneShift: Int = 0,
    val useFlats: Boolean = false,
    val activeChordIndex: Int = -1
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        loadSampleChart()
    }

    private fun loadSampleChart() {
        val chart = runCatching {
            val raw = getApplication<Application>().assets
                .open("sample_chart.json")
                .bufferedReader()
                .use { it.readText() }
            val json = Json.parseToJsonElement(raw).jsonObject
            val youtubeId = json["youtubeId"]?.jsonPrimitive?.content
            val title = json["title"]?.jsonPrimitive?.content ?: "Sample Song"
            val artist = json["artist"]?.jsonPrimitive?.content ?: "Desconhecido"
            val rawChords = json["chords"]?.jsonArray.orEmpty().map { element ->
                val obj = element.jsonObject
                val timeSec = obj["time"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val label = obj["chord"]?.jsonPrimitive?.content ?: "N"
                (timeSec * 1000.0).toLong() to label
            }
            val chords = rawChords.mapIndexed { index, (startMs, label) ->
                val endMs = if (index + 1 < rawChords.size) {
                    rawChords[index + 1].first
                } else {
                    startMs + 4000L
                }
                ChordEvent(startMs = startMs, endMs = endMs, label = label)
            }
            SongChart(
                id = "sample_chart",
                title = title,
                artist = artist,
                youtubeId = youtubeId,
                chords = chords
            )
        }.getOrNull()

        _uiState.update { it.copy(chart = chart) }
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
}

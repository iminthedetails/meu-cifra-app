package com.meucifra.app.model

import kotlinx.serialization.Serializable

@Serializable
data class SongChart(
    val id: String,
    val title: String,
    val artist: String = "Desconhecido",
    val bpm: Int = 120,
    val originalKey: String = "C",
    val youtubeId: String? = null,
    val localAudioPath: String? = null,
    val chords: List<ChordEvent> = emptyList(),
    val chordProLines: List<String> = emptyList(),
    val capo: Int = 0,
    val tuning: String = "STANDARD"
)

@Serializable
data class ChordEvent(
    val startMs: Long,
    val endMs: Long,
    val label: String
)

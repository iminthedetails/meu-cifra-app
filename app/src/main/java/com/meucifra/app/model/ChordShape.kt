package com.meucifra.app.model

data class ChordShape(
    val frets: List<Int>,
    val fingers: List<Int>,
    val baseFret: Int = 1
)

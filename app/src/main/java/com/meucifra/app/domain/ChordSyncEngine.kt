package com.meucifra.app.domain

import com.meucifra.app.model.ChordEvent

object ChordSyncEngine {
    fun findActiveChordIndex(chords: List<ChordEvent>, positionMs: Long): Int {
        if (chords.isEmpty()) return -1
        var low = 0
        var high = chords.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val chord = chords[mid]
            when {
                positionMs < chord.startMs -> high = mid - 1
                positionMs >= chord.endMs -> low = mid + 1
                else -> return mid
            }
        }
        return -1
    }
}

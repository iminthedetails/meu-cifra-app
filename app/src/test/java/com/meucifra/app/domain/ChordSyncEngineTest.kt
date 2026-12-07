package com.meucifra.app.domain

import com.meucifra.app.model.ChordEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class ChordSyncEngineTest {

    private val sampleChords = listOf(
        ChordEvent(startMs = 1000L, endMs = 3000L, label = "C"),
        ChordEvent(startMs = 3000L, endMs = 5000L, label = "G"),
        ChordEvent(startMs = 6000L, endMs = 8000L, label = "Am")
    )

    @Test
    fun findActiveChordIndex_emptyList_returnsMinusOne() {
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(emptyList(), 0L))
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(emptyList(), 1500L))
    }

    @Test
    fun findActiveChordIndex_beforeStart_returnsMinusOne() {
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(sampleChords, 0L))
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(sampleChords, 999L))
    }

    @Test
    fun findActiveChordIndex_exactBoundaries_startInclusiveEndExclusive() {
        // Exact startMs of first chord
        assertEquals(0, ChordSyncEngine.findActiveChordIndex(sampleChords, 1000L))
        // Exact endMs of first chord == startMs of second chord -> second chord active
        assertEquals(1, ChordSyncEngine.findActiveChordIndex(sampleChords, 3000L))
        // Exact endMs of second chord (gap before third chord) -> no chord active
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(sampleChords, 5000L))
        // Exact startMs of third chord
        assertEquals(2, ChordSyncEngine.findActiveChordIndex(sampleChords, 6000L))
        // Exact endMs of last chord -> no chord active
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(sampleChords, 8000L))
    }

    @Test
    fun findActiveChordIndex_middleOfChords_returnsMatchingIndex() {
        assertEquals(0, ChordSyncEngine.findActiveChordIndex(sampleChords, 2000L))
        assertEquals(1, ChordSyncEngine.findActiveChordIndex(sampleChords, 4500L))
        assertEquals(2, ChordSyncEngine.findActiveChordIndex(sampleChords, 7000L))
        // Gap between second and third chord
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(sampleChords, 5500L))
    }

    @Test
    fun findActiveChordIndex_afterEnd_returnsMinusOne() {
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(sampleChords, 8001L))
        assertEquals(-1, ChordSyncEngine.findActiveChordIndex(sampleChords, 99999L))
    }
}

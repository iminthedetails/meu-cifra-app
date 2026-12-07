package com.meucifra.app.ui.player

import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.SongChart
import org.junit.Assert.assertEquals
import org.junit.Test

class CapoTranspositionTest {

    @Test
    fun capo1_noTranspose_displaysAbAsGAndKeepsSoundingKey() {
        val chart = SongChart(id = "test", title = "Teste", originalKey = "Ab", capo = 1)
        val state = PlayerUiState(chart = chart, transposeSteps = 0, capoFret = chart.capo)

        assertEquals(-1, state.displayShift)
        assertEquals("G", ChordTransposer.transpose("Ab", state.displayShift, state.useFlats))
        assertEquals("Ab", state.soundingKey)
    }

    @Test
    fun transposePlus2_andCapo2_keepsShapesUnchangedAndRaisesSoundingKeyBy2() {
        val chart = SongChart(id = "test", title = "Teste", originalKey = "C", capo = 2)
        val state = PlayerUiState(chart = chart, transposeSteps = 2, capoFret = chart.capo)

        assertEquals(0, state.displayShift)
        assertEquals("C", ChordTransposer.transpose("C", state.displayShift, state.useFlats))
        assertEquals("D", state.soundingKey)
    }
}

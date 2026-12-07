package com.meucifra.app.ui.player

import com.meucifra.app.domain.ChordTransposer
import com.meucifra.app.model.GuitarTuning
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

    @Test
    fun ebStandard_capo0_displaysAbAsA() {
        val chart = SongChart(id = "test", title = "Teste", originalKey = "Ab", capo = 0, tuning = "EB_STANDARD")
        val state = PlayerUiState(
            chart = chart,
            transposeSteps = 0,
            capoFret = 0,
            selectedTuning = GuitarTuning.fromId(chart.tuning)
        )

        assertEquals(1, state.displayShift)
        assertEquals("A", ChordTransposer.transpose("Ab", state.displayShift, state.useFlats))
        assertEquals("Ab", state.soundingKey)
    }

    @Test
    fun ebStandard_capo1_compensatesHalfStepAndDisplaysAb() {
        val chart = SongChart(id = "test", title = "Teste", originalKey = "Ab", capo = 1, tuning = "EB_STANDARD")
        val state = PlayerUiState(
            chart = chart,
            transposeSteps = 0,
            capoFret = 1,
            selectedTuning = GuitarTuning.fromId(chart.tuning),
            useFlats = true
        )

        assertEquals(0, state.displayShift)
        assertEquals("Ab", ChordTransposer.transpose("Ab", state.displayShift, state.useFlats))
        assertEquals("Ab", state.soundingKey)
    }

    @Test
    fun dropD_keepsChordsUnchanged() {
        val chart = SongChart(id = "test", title = "Teste", originalKey = "D", capo = 0, tuning = "DROP_D")
        val state = PlayerUiState(
            chart = chart,
            transposeSteps = 0,
            capoFret = 0,
            selectedTuning = GuitarTuning.fromId(chart.tuning)
        )

        assertEquals(0, state.displayShift)
        assertEquals("D", ChordTransposer.transpose("D", state.displayShift, state.useFlats))
        assertEquals(GuitarTuning.STANDARD, GuitarTuning.fromId("UNKNOWN_TUNING"))
    }
}

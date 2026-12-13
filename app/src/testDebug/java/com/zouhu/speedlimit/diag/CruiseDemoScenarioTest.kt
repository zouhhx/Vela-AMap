package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.OverSpeedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CruiseDemoScenarioTest {
    @Test
    fun `every cruise demo frame strictly reflects AMap AimlessMode capabilities only`() {
        val thresholds = listOf(0, 5, 10, 15, 20)
        for (pct in thresholds) {
            for (idx in CruiseDemoScenario.steps.indices) {
                val start = CruiseDemoScenario.stepStartMs(idx)
                val dur = CruiseDemoScenario.steps[idx].durationMs
                for (frac in listOf(0.1f, 0.5f, 0.85f)) {
                    val frame = CruiseDemoScenario.frameAt(
                        elapsedMs = start + (dur * frac).toLong(),
                        thresholdPct = pct,
                    )
                    val ui = frame.uiState
                    assertNull("AimlessMode has no road speed limit", ui.limit)
                    assertTrue("AimlessMode has no cruise lanes", ui.lanes.isEmpty())
                    assertNull("AimlessMode has no traffic light countdown", ui.trafficLight)
                    assertEquals("AimlessMode has no cruise interval avg", IntervalPhase.NONE, ui.interval.phase)
                    assertNull(ui.intervalLimit)
                    assertFalse(ui.intervalAvgVisible)
                }
            }
        }
    }

    @Test
    fun `cruise demo hits expected normal, over, and severe speed-camera transitions`() {
        val stepById = CruiseDemoScenario.steps.withIndex().associate { it.value.id to it.index }

        val searching = CruiseDemoScenario.frameAt(
            elapsedMs = CruiseDemoScenario.stepStartMs(stepById.getValue("searching_to_live")) + 500L,
            thresholdPct = 10,
        )
        assertFalse(searching.uiState.showSpeed)

        val live = CruiseDemoScenario.frameAt(
            elapsedMs = CruiseDemoScenario.stepStartMs(stepById.getValue("searching_to_live")) + 3_500L,
            thresholdPct = 10,
        )
        assertTrue(live.uiState.showSpeed)
        assertEquals(OverSpeedState.NORMAL, live.uiState.overSpeed)

        val clear = CruiseDemoScenario.frameAt(
            elapsedMs = CruiseDemoScenario.stepStartMs(stepById.getValue("cruise_clear")) + 1_000L,
            thresholdPct = 10,
        )
        assertFalse(clear.uiState.cameraAhead)
        assertEquals(OverSpeedState.NORMAL, clear.uiState.overSpeed)
        assertFalse(clear.severeAlertActive)

        val over = CruiseDemoScenario.frameAt(
            elapsedMs = CruiseDemoScenario.stepStartMs(stepById.getValue("point_camera_over")) + 1_000L,
            thresholdPct = 10,
        )
        assertTrue(over.uiState.cameraAhead)
        assertEquals(OverSpeedState.OVER, over.uiState.overSpeed)
        assertFalse(over.severeAlertActive)

        val severe = CruiseDemoScenario.frameAt(
            elapsedMs = CruiseDemoScenario.stepStartMs(stepById.getValue("point_camera_severe")) + 1_000L,
            thresholdPct = 10,
        )
        assertEquals(OverSpeedState.SEVERE, severe.uiState.overSpeed)
        assertTrue(severe.severeAlertActive)

        val passed = CruiseDemoScenario.frameAt(
            elapsedMs = CruiseDemoScenario.stepStartMs(stepById.getValue("point_camera_passed")) + 1_000L,
            thresholdPct = 10,
        )
        assertFalse(passed.uiState.cameraAhead)
        assertEquals(OverSpeedState.NORMAL, passed.uiState.overSpeed)
        assertFalse(passed.severeAlertActive)
    }
}

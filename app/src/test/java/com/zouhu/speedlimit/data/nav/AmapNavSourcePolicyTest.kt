package com.zouhu.speedlimit.data.nav

import com.amap.api.navi.enums.NaviType
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapNavSourcePolicyTest {
    @Test
    fun `release builds strictly force GPS even if emulator is requested`() {
        val plan = AmapNavSource.resolveNaviStartPlan(
            debugBuild = false,
            emulatorRequested = true,
            requestedSpeedKmh = 90,
        )
        assertEquals(NaviType.GPS, plan.naviType)
        assertNull(plan.emulatorSpeedKmh)
    }

    @Test
    fun `debug builds allow EMULATOR with clamped speed`() {
        val low = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = true,
            requestedSpeedKmh = 5,
        )
        assertEquals(NaviType.EMULATOR, low.naviType)
        assertEquals(AmapNavSource.EMULATOR_MIN_SPEED_KMH, low.emulatorSpeedKmh)

        val normal = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = true,
            requestedSpeedKmh = 80,
        )
        assertEquals(NaviType.EMULATOR, normal.naviType)
        assertEquals(80, normal.emulatorSpeedKmh)

        val high = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = true,
            requestedSpeedKmh = 300,
        )
        assertEquals(NaviType.EMULATOR, high.naviType)
        assertEquals(AmapNavSource.EMULATOR_MAX_SPEED_KMH, high.emulatorSpeedKmh)
    }

    @Test
    fun `debug GPS request stays on NaviType GPS`() {
        val plan = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = false,
            requestedSpeedKmh = 80,
        )
        assertEquals(NaviType.GPS, plan.naviType)
        assertNull(plan.emulatorSpeedKmh)
    }

    @Test
    fun `route callback guard isolates idle main nav source from emulator planning`() {
        assertFalse(AmapNavSource.shouldConsumeRouteCallback(planInFlight = false, guideActive = false))
        assertTrue(AmapNavSource.shouldConsumeRouteCallback(planInFlight = true, guideActive = false))
        assertTrue(AmapNavSource.shouldConsumeRouteCallback(planInFlight = false, guideActive = true))
        assertTrue(AmapNavSource.shouldConsumeRouteCallback(planInFlight = true, guideActive = true))
    }

    @Test
    fun `compactVoiceCueFlow does not cancel in-flight async TTS during 1Hz mid-route distance ticks`() = runBlocking {
        val state = MutableStateFlow(NavUiState())
        var guideActive = true
        val spoken = mutableListOf<String>()

        val job = launch {
            AmapNavSource.compactVoiceCueFlow(state) { guideActive }
                .collectLatest { cue ->
                    if (cue == null) return@collectLatest
                    // Simulate MiMo TTS HTTPS synthesis slower than 1 Hz distance ticks.
                    delay(80L)
                    spoken += cue.text
                }
        }

        // Enter 500 m node, then tick distance downward while TTS synthesis is still in flight.
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(498, "文澜路", NavManeuver.RIGHT))
        delay(25L)
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(485, "文澜路", NavManeuver.RIGHT))
        delay(25L)
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(472, "文澜路", NavManeuver.RIGHT))
        delay(80L)

        // Cross into 300 m node and keep ticking while synthesis runs.
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(296, "文澜路", NavManeuver.RIGHT))
        delay(25L)
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(283, "文澜路", NavManeuver.RIGHT))
        delay(100L)

        // Arrive at destination.
        state.value = NavUiState(navState = NavState.ARRIVED, arrived = true)
        delay(120L)

        job.cancel()
        assertEquals(
            listOf(
                "前方500米右转进入文澜路",
                "前方300米右转进入文澜路",
                "已到达目的地",
            ),
            spoken,
        )
    }

    @Test
    fun `compactVoiceCueFlow resets dedupe cleanly after navigation stops`() = runBlocking {
        val state = MutableStateFlow(NavUiState())
        var guideActive = true
        val spoken = mutableListOf<String>()

        val job = launch {
            AmapNavSource.compactVoiceCueFlow(state) { guideActive }
                .collectLatest { cue ->
                    if (cue != null) spoken += cue.text
                }
        }

        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(490, "文澜路", NavManeuver.RIGHT))
        delay(30L)

        // Stop session -> flow resets to null.
        guideActive = false
        state.value = NavUiState()
        delay(30L)

        // Start a new session on the exact same road/node -> must speak again.
        guideActive = true
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(490, "文澜路", NavManeuver.RIGHT))
        delay(30L)

        job.cancel()
        assertEquals(
            listOf("前方500米右转进入文澜路", "前方500米右转进入文澜路"),
            spoken,
        )
    }
}

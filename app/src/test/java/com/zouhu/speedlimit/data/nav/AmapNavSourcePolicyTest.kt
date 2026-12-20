package com.zouhu.speedlimit.data.nav

import com.amap.api.navi.enums.CarEnterCameraStatus
import com.amap.api.navi.enums.NaviType
import com.amap.api.navi.enums.PathPlanningStrategy
import com.zouhu.speedlimit.data.map.amap.AmapNaviCoordinator
import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.provider.amap.AmapCruiseProvider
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
                "前方500米，右转进入文澜路",
                "前方300米，右转进入文澜路",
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
            listOf("前方500米，右转进入文澜路", "前方500米，右转进入文澜路"),
            spoken,
        )
    }

    @Test
    fun `superseded or cancelled plan tokens are rejected by route callback guard`() {
        assertFalse(
            AmapNavSource.shouldConsumeRouteCallback(
                planInFlight = true,
                guideActive = false,
                planTokenCurrent = false,
            ),
        )
        assertTrue(
            AmapNavSource.shouldConsumeRouteCallback(
                planInFlight = true,
                guideActive = false,
                planTokenCurrent = true,
            ),
        )
    }

    @Test
    fun `stale destination A route callback is rejected after switching to destination B`() {
        val destB = NavPoint(31.2304, 121.4737)
        val destA = NavPoint(32.0603, 118.7969)
        // UID mismatch rejects immediately
        assertFalse(
            AmapNavSource.matchesPlannedDestination(
                expectedEnd = destB,
                expectedUid = "B_UID",
                actualEndPoiCoord = destA,
                actualEndPoiUid = "A_UID",
                actualEndPoint = destA,
            ),
        )
        // Coordinate mismatch rejects even without UIDs
        assertFalse(
            AmapNavSource.matchesPlannedDestination(
                expectedEnd = destB,
                expectedUid = "",
                actualEndPoiCoord = destA,
                actualEndPoiUid = "",
                actualEndPoint = destA,
            ),
        )
        // Matching destination B passes
        assertTrue(
            AmapNavSource.matchesPlannedDestination(
                expectedEnd = destB,
                expectedUid = "B_UID",
                actualEndPoiCoord = destB,
                actualEndPoiUid = "B_UID",
                actualEndPoint = NavPoint(31.2310, 121.4740),
            ),
        )
        // Road-snapped endpoint within 1.5 km passes when endPoi is absent
        assertTrue(
            AmapNavSource.matchesPlannedDestination(
                expectedEnd = destB,
                expectedUid = "",
                actualEndPoiCoord = null,
                actualEndPoiUid = null,
                actualEndPoint = NavPoint(31.2320, 121.4750),
            ),
        )
    }

    @Test
    fun `nav info speed zeroes cleanly when parked instead of freezing stale speed`() {
        // Parked: naviInfo reports 0 and location callback is stale or 0 -> must display 0 km/h
        assertEquals(
            0,
            AmapNavSource.resolveNavInfoSpeedKmh(
                naviInfoSpeedKmh = 0,
                lastLocationSpeedKmh = 65,
                lastLocationAgeMs = 4_000L,
            ),
        )
        assertEquals(
            0,
            AmapNavSource.resolveNavInfoSpeedKmh(
                naviInfoSpeedKmh = 0,
                lastLocationSpeedKmh = 0,
                lastLocationAgeMs = 300L,
            ),
        )
        // Transient 0 tick while fresh location callback still reports movement -> hold location speed
        assertEquals(
            78,
            AmapNavSource.resolveNavInfoSpeedKmh(
                naviInfoSpeedKmh = 0,
                lastLocationSpeedKmh = 78,
                lastLocationAgeMs = 500L,
            ),
        )
        // Positive naviInfo speed is always honored
        assertEquals(
            62,
            AmapNavSource.resolveNavInfoSpeedKmh(
                naviInfoSpeedKmh = 62,
                lastLocationSpeedKmh = 0,
                lastLocationAgeMs = 100L,
            ),
        )
    }

    @Test
    fun `nav interval snapshot maps UNENTER, ENTER with avg visibility, and EXIT cleanly`() {
        val approach = AmapNavSource.buildNavIntervalSnapshot(
            status = CarEnterCameraStatus.UNENTER,
            startSpeedLimit = 80,
            endSpeedLimit = null,
            startDistanceM = 450,
            endRemainDistanceM = null,
            endCameraDistanceM = null,
            endTotalDistanceM = null,
            endAverageSpeed = null,
            startAverageSpeed = null,
        )
        assertEquals(IntervalPhase.APPROACH, approach.interval.phase)
        assertEquals(450.0, approach.interval.distanceToStartM, 0.01)
        assertEquals(80, approach.intervalSpeedLimit)
        assertFalse(approach.intervalAvgVisible)

        val insideWithAvg = AmapNavSource.buildNavIntervalSnapshot(
            status = CarEnterCameraStatus.ENTER,
            startSpeedLimit = 80,
            endSpeedLimit = 80,
            startDistanceM = 0,
            endRemainDistanceM = 1_200,
            endCameraDistanceM = 1_200,
            endTotalDistanceM = 3_000,
            endAverageSpeed = 86,
            startAverageSpeed = null,
        )
        assertEquals(IntervalPhase.INSIDE, insideWithAvg.interval.phase)
        assertEquals(86.0, insideWithAvg.interval.avgKmh, 0.01)
        assertEquals(1_200.0, insideWithAvg.interval.remainingM, 0.01)
        assertTrue(insideWithAvg.intervalAvgVisible)

        val insideZeroAvg = AmapNavSource.buildNavIntervalSnapshot(
            status = CarEnterCameraStatus.ENTER,
            startSpeedLimit = 80,
            endSpeedLimit = 80,
            startDistanceM = 0,
            endRemainDistanceM = 2_800,
            endCameraDistanceM = 2_800,
            endTotalDistanceM = 3_000,
            endAverageSpeed = 0,
            startAverageSpeed = 0,
        )
        assertEquals(IntervalPhase.INSIDE, insideZeroAvg.interval.phase)
        assertFalse(insideZeroAvg.intervalAvgVisible)

        val exited = AmapNavSource.buildNavIntervalSnapshot(
            status = CarEnterCameraStatus.LEAVE,
            startSpeedLimit = 80,
            endSpeedLimit = 80,
            startDistanceM = 0,
            endRemainDistanceM = 0,
            endCameraDistanceM = 0,
            endTotalDistanceM = 3_000,
            endAverageSpeed = 80,
            startAverageSpeed = 80,
        )
        assertEquals(IntervalPhase.NONE, exited.interval.phase)
        assertFalse(exited.intervalAvgVisible)
    }

    @Test
    fun `cruise provider health reflects actual AimlessMode start instead of optimistic ACTIVE`() {
        assertEquals(
            ServiceHealth.UNCONFIGURED,
            AmapCruiseProvider.resolveCruiseHealth(false, AmapNaviCoordinator.AimlessState.STARTED),
        )
        assertEquals(
            ServiceHealth.ACTIVE,
            AmapCruiseProvider.resolveCruiseHealth(true, AmapNaviCoordinator.AimlessState.STARTED),
        )
        assertEquals(
            ServiceHealth.UNAVAILABLE,
            AmapCruiseProvider.resolveCruiseHealth(true, AmapNaviCoordinator.AimlessState.FAILED),
        )
        assertEquals(
            ServiceHealth.IDLE,
            AmapCruiseProvider.resolveCruiseHealth(true, AmapNaviCoordinator.AimlessState.PAUSED_BY_NAV),
        )
        assertEquals(
            ServiceHealth.IDLE,
            AmapCruiseProvider.resolveCruiseHealth(true, AmapNaviCoordinator.AimlessState.STOPPED),
        )
    }

    @Test
    fun `multi-route planning defaults to official avoid-congestion strategy and preserves toll cost`() {
        assertEquals(
            PathPlanningStrategy.DRIVING_MULTIPLE_ROUTES_AVOID_CONGESTION,
            AmapNavSource.DEFAULT_MULTI_ROUTE_STRATEGY,
        )
        val freeRoute = AmapNavSource.RouteTab(label = "常规", lengthM = 26_500, timeSec = 1_980, lights = 19)
        assertEquals(0, freeRoute.tollCostYuan)
        val tollRoute = AmapNavSource.RouteTab(
            label = "推荐",
            lengthM = 238_700,
            timeSec = 9_420,
            lights = 11,
            tollCostYuan = 105,
        )
        assertEquals(105, tollRoute.tollCostYuan)
    }

    @Test
    fun `arrival auto exit requires active guided arrived session`() {
        assertEquals(4_000L, AmapNavSource.ARRIVAL_AUTO_EXIT_DELAY_MS)
        assertEquals(1_500L, AmapNavSource.ARRIVAL_POST_TTS_HOLD_MS)
        assertEquals(10_000L, AmapNavSource.ARRIVAL_AUTO_EXIT_MAX_WAIT_MS)
        assertTrue(AmapNavSource.shouldAutoExitAfterArrival(guideActive = true, active = true, arrived = true))
        assertFalse(AmapNavSource.shouldAutoExitAfterArrival(guideActive = false, active = true, arrived = true))
        assertFalse(AmapNavSource.shouldAutoExitAfterArrival(guideActive = true, active = false, arrived = true))
        assertFalse(AmapNavSource.shouldAutoExitAfterArrival(guideActive = true, active = true, arrived = false))
    }

    @Test
    fun `arrival auto exit waits for compact TTS without cutting speech short or hanging indefinitely`() {
        assertEquals(
            AmapNavSource.ARRIVAL_AUTO_EXIT_MAX_WAIT_MS,
            AmapNavSource.resolveInitialArrivalAutoExitDelayMs(expectCompactArrivalTts = true),
        )
        assertEquals(
            AmapNavSource.ARRIVAL_AUTO_EXIT_DELAY_MS,
            AmapNavSource.resolveInitialArrivalAutoExitDelayMs(expectCompactArrivalTts = false),
        )
        // Fast TTS (1.8s) still preserves the 4s minimum arrival banner stay (2.2s left).
        assertEquals(2_200L, AmapNavSource.resolvePostArrivalTtsDelayMs(elapsedSinceArrivalMs = 1_800L))
        // Offline immediate failure (100ms) exits right at the 4s mark.
        assertEquals(3_900L, AmapNavSource.resolvePostArrivalTtsDelayMs(elapsedSinceArrivalMs = 100L))
        // Slower mobile-network TTS (4.2s) gets the calm 1.5s post-speech hold.
        assertEquals(1_500L, AmapNavSource.resolvePostArrivalTtsDelayMs(elapsedSinceArrivalMs = 4_200L))
        // Very slow TTS (9.2s) is clamped to the 10s hard cap (800ms left).
        assertEquals(800L, AmapNavSource.resolvePostArrivalTtsDelayMs(elapsedSinceArrivalMs = 9_200L))
        // Past hard cap exits immediately.
        assertEquals(0L, AmapNavSource.resolvePostArrivalTtsDelayMs(elapsedSinceArrivalMs = 10_500L))
    }

    @Test
    fun `native arrival TTS defers auto exit only while playing below max cap`() {
        assertTrue(
            AmapNavSource.shouldDeferArrivalAutoExitForNativeTts(
                voiceSource = VoiceConfig.SOURCE_BAIDU_NATIVE,
                nativeTtsPlaying = true,
                elapsedSinceArrivalMs = 4_000L,
            ),
        )
        assertFalse(
            AmapNavSource.shouldDeferArrivalAutoExitForNativeTts(
                voiceSource = VoiceConfig.SOURCE_BAIDU_NATIVE,
                nativeTtsPlaying = false,
                elapsedSinceArrivalMs = 4_000L,
            ),
        )
        assertFalse(
            AmapNavSource.shouldDeferArrivalAutoExitForNativeTts(
                voiceSource = VoiceConfig.SOURCE_BAIDU_NATIVE,
                nativeTtsPlaying = true,
                elapsedSinceArrivalMs = 10_000L,
            ),
        )
        assertFalse(
            AmapNavSource.shouldDeferArrivalAutoExitForNativeTts(
                voiceSource = VoiceConfig.SOURCE_COMPACT,
                nativeTtsPlaying = true,
                elapsedSinceArrivalMs = 4_000L,
            ),
        )
    }
}

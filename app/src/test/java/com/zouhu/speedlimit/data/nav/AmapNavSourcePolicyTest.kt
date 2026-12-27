package com.zouhu.speedlimit.data.nav

import com.amap.api.navi.enums.BroadcastMode
import com.amap.api.navi.enums.CarEnterCameraStatus
import com.amap.api.navi.enums.NaviType
import com.amap.api.navi.enums.PathPlanningStrategy
import com.zouhu.speedlimit.data.map.amap.AmapNaviCoordinator
import com.zouhu.speedlimit.data.service.ServiceHealth
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.domain.engine.CruiseEnforcementSnapshot
import com.zouhu.speedlimit.domain.engine.NavAlertResolver
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.provider.amap.AmapCruiseProvider
import com.zouhu.speedlimit.provider.amap.AmapMappers
import com.zouhu.speedlimit.provider.amap.AmapNavCamera
import com.zouhu.speedlimit.provider.amap.AmapTrafficFacility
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

        // Cross into 200 m node and keep ticking while synthesis runs.
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(196, "文澜路", NavManeuver.RIGHT))
        delay(25L)
        state.value = NavUiState(navState = NavState.TURN, turn = NavTurn(183, "文澜路", NavManeuver.RIGHT))
        delay(100L)

        // Arrive at destination.
        state.value = NavUiState(navState = NavState.ARRIVED, arrived = true)
        delay(120L)

        job.cancel()
        assertEquals(
            listOf(
                "前方500米，右转进入文澜路",
                "前方200米，右转进入文澜路",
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

    @Test
    fun `road speed limit section normalizes zero to null and never triggers overspeed alert`() {
        assertNull(AmapNavSource.normalizeRoadSpeedLimit(0))
        assertNull(AmapNavSource.normalizeRoadSpeedLimit(-10))
        assertEquals(60, AmapNavSource.normalizeRoadSpeedLimit(60))

        // Strict prompt-vs-alert separation: even when driving well over the road limit without
        // an active speed/interval camera, NavAlertResolver exposes displayRoadLimit only and
        // never triggers red speed or severe edge glow.
        val alert = NavAlertResolver.resolve(
            nav = NavUiState(
                navState = NavState.TURN,
                speedKmh = 95,
                speedLimit = AmapNavSource.normalizeRoadSpeedLimit(60),
                camera = null,
            ),
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )
        assertEquals(60, alert.displayRoadLimit)
        assertNull(alert.banner)
        assertEquals(OverSpeedState.NORMAL, alert.speedOverState)
        assertFalse(alert.severeAlertActive)
    }

    @Test
    fun `route camera summary counts speed, interval, and non-speed cameras without coordinates`() {
        assertEquals("cams=0", AmapNavSource.summarizeRouteCameras(emptyList()))

        val cams = listOf(
            AmapNavCamera(AmapMappers.AMAP_CAM_SPEED, 300, 60, 31.30, 120.60),
            AmapNavCamera(AmapMappers.AMAP_CAM_FLOWSPEED, 500, 0, 31.31, 120.61),
            AmapNavCamera(AmapMappers.AMAP_CAM_SURVEILLANCE, 200, 80, 31.32, 120.62),
            AmapNavCamera(AmapMappers.AMAP_CAM_INTERVAL_START, 700, 80, 31.33, 120.63),
            AmapNavCamera(AmapMappers.AMAP_CAM_TRAFFICLIGHT, 150, 0, 31.34, 120.64),
        )
        val summary = AmapNavSource.summarizeRouteCameras(cams)
        assertEquals("cams=5(spd=3,iv=1,oth=1)", summary)
        assertFalse(summary.contains("31.3"))
        assertFalse(summary.contains("120.6"))
    }

    @Test
    fun `nav camera trace redacts coordinates, surfaces raw fields, and throttles 1Hz countdown`() {
        val raw = listOf(
            AmapNavCamera(AmapMappers.AMAP_CAM_SPEED, 420, 60, 31.2981, 120.5853),
            AmapNavCamera(AmapMappers.AMAP_CAM_TRAFFICLIGHT, -1, 0, 31.2999, 120.5861),
        )
        val selected = AmapMappers.selectNearestNavCamera(raw)
        val trace = AmapNavSource.formatNavCameraTrace(raw, selected)
        assertEquals("raw=[0:420:60,2:-1:0] -> sel=SPEED/420m/60", trace)
        assertFalse(trace.contains("31.29"))
        assertFalse(trace.contains("120.58"))

        val emptyTrace = AmapNavSource.formatNavCameraTrace(emptyList(), null)
        assertEquals("raw=[] -> sel=none", emptyTrace)

        val sig = AmapNavSource.buildCameraLogSignature(raw, selected)
        // First emission always logs; tiny 1Hz delta (<50m) is suppressed; >=50m logs again.
        assertTrue(AmapNavSource.shouldLogCameraUpdate(null, null, sig, 420))
        assertFalse(AmapNavSource.shouldLogCameraUpdate(sig, 420, sig, 390))
        assertTrue(AmapNavSource.shouldLogCameraUpdate(sig, 420, sig, 370))
        // Any signature change (e.g. camera cleared) logs immediately even with small distance delta.
        val clearedSig = AmapNavSource.buildCameraLogSignature(emptyList(), null)
        assertTrue(AmapNavSource.shouldLogCameraUpdate(sig, 370, clearedSig, null))
    }

    @Test
    fun `interval camera trace formats approach, inside, and leave states cleanly`() {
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
        assertEquals(
            "status=1 phase=APPROACH lim=80 dist=450m avg=0 vis=false",
            AmapNavSource.formatIntervalCameraTrace(CarEnterCameraStatus.UNENTER, approach),
        )

        val inside = AmapNavSource.buildNavIntervalSnapshot(
            status = CarEnterCameraStatus.ENTER,
            startSpeedLimit = 80,
            endSpeedLimit = 80,
            startDistanceM = 0,
            endRemainDistanceM = 1_200,
            endCameraDistanceM = 1_200,
            endTotalDistanceM = 3_000,
            endAverageSpeed = 76,
            startAverageSpeed = null,
        )
        assertEquals(
            "status=2 phase=INSIDE lim=80 dist=1200m avg=76 vis=true",
            AmapNavSource.formatIntervalCameraTrace(CarEnterCameraStatus.ENTER, inside),
        )
    }

    @Test
    fun `resolveSdkBroadcastMode avoids MUTE so native engine does not suppress speed-limit or camera events`() {
        // Default compact voice and muted states keep engine in DETAIL (inner audio is off via setUseInnerVoice)
        assertEquals(
            BroadcastMode.DETAIL,
            AmapNavSource.resolveSdkBroadcastMode(
                voiceEnabled = true,
                voiceSource = VoiceConfig.SOURCE_COMPACT,
                nativeVoiceMode = VoiceConfig.BAIDU_MODE_DETAILED,
            ),
        )
        assertEquals(
            BroadcastMode.DETAIL,
            AmapNavSource.resolveSdkBroadcastMode(
                voiceEnabled = false,
                voiceSource = VoiceConfig.SOURCE_BAIDU_NATIVE,
                nativeVoiceMode = VoiceConfig.BAIDU_MODE_CONCISE,
            ),
        )
        assertEquals(
            BroadcastMode.DETAIL,
            AmapNavSource.resolveSdkBroadcastMode(
                voiceEnabled = true,
                voiceSource = VoiceConfig.SOURCE_BAIDU_NATIVE,
                nativeVoiceMode = VoiceConfig.BAIDU_MODE_MUTE,
            ),
        )
        // Native concise / warning modes still honor BroadcastMode.CONCISE
        assertEquals(
            BroadcastMode.CONCISE,
            AmapNavSource.resolveSdkBroadcastMode(
                voiceEnabled = true,
                voiceSource = VoiceConfig.SOURCE_BAIDU_NATIVE,
                nativeVoiceMode = VoiceConfig.BAIDU_MODE_CONCISE,
            ),
        )
        assertEquals(
            BroadcastMode.CONCISE,
            AmapNavSource.resolveSdkBroadcastMode(
                voiceEnabled = true,
                voiceSource = VoiceConfig.SOURCE_BAIDU_NATIVE,
                nativeVoiceMode = VoiceConfig.BAIDU_MODE_WARNING,
            ),
        )
    }

    @Test
    fun `summarizeStructuredInfoJson exposes schema keys while strictly redacting coordinates and secrets`() {
        assertEquals("null", AmapNavSource.summarizeStructuredInfoJson(null))
        assertEquals("empty", AmapNavSource.summarizeStructuredInfoJson("   "))

        val sample = """
            {
              "speedLimit": 80,
              "roadName": "中环东线",
              "carLat": 31.298123,
              "carLon": 120.585321,
              "apiKey": "SECRET_KEY_1234567890",
              "cameras": [
                {"type": 0, "limit": 60, "lat": 31.3001, "lon": 120.5901},
                {"type": 2, "limit": 0, "lat": 31.3012, "lon": 120.5912}
              ],
              "rawPos": "31.298123,120.585321"
            }
        """.trimIndent()
        val summary = AmapNavSource.summarizeStructuredInfoJson(sample)
        assertTrue(summary.contains("speedLimit=80"))
        assertTrue(summary.contains("cameras=[2:"))
        assertTrue(summary.contains("carLat=<redacted>"))
        assertTrue(summary.contains("carLon=<redacted>"))
        assertTrue(summary.contains("apiKey=<redacted>"))
        assertTrue(summary.contains("rawPos=<coord-str>"))
        assertFalse(summary.contains("31.298"))
        assertFalse(summary.contains("120.585"))
        assertFalse(summary.contains("SECRET_KEY_1234567890"))
    }

    @Test
    fun `cruise probe and cruise facility traces redact coordinates and throttle repeated ticks`() {
        assertTrue(AmapNavSource.shouldLogCruiseProbe(null, 0L, "spdLimit:raw=60", 1_000L))
        assertFalse(AmapNavSource.shouldLogCruiseProbe("spdLimit:raw=60", 1_000L, "spdLimit:raw=60", 5_000L))
        assertTrue(AmapNavSource.shouldLogCruiseProbe("spdLimit:raw=60", 1_000L, "spdLimit:raw=60", 11_000L))
        assertTrue(AmapNavSource.shouldLogCruiseProbe("spdLimit:raw=60", 1_000L, "spdLimit:raw=80", 2_000L))

        val rawFacilities = listOf(
            AmapTrafficFacility(
                broadcastType = AmapMappers.FACILITY_SPEED_CAMERA,
                distanceM = 420,
                limitSpeedKmh = 60,
                latitude = 31.2981,
                longitude = 120.5853,
            ),
            AmapTrafficFacility(
                broadcastType = 5,
                distanceM = -1,
                limitSpeedKmh = 0,
                latitude = 31.2999,
                longitude = 120.5861,
            ),
        )
        val mapped = AmapMappers.buildAimlessRoadData(rawFacilities.filter { it.distanceM >= 0 }, 1_000L)
        val trace = AmapCruiseProvider.formatCruiseFacilityTrace("camera", rawFacilities, mapped, cleared = false)
        assertEquals("src=camera raw=[4:420:60,5:-1:0] -> ahead=true/SPEED/420m/60", trace)
        assertFalse(trace.contains("31.29"))
        assertFalse(trace.contains("120.58"))

        val sig = AmapCruiseProvider.buildCruiseTraceSignature("camera", rawFacilities, mapped, cleared = false)
        assertTrue(AmapCruiseProvider.shouldLogCruiseTrace(null, null, sig, 420))
        assertFalse(AmapCruiseProvider.shouldLogCruiseTrace(sig, 420, sig, 390))
        assertTrue(AmapCruiseProvider.shouldLogCruiseTrace(sig, 420, sig, 370))
        val clearedSig = AmapCruiseProvider.buildCruiseTraceSignature("camera", emptyList(), null, cleared = true)
        assertTrue(AmapCruiseProvider.shouldLogCruiseTrace(sig, 370, clearedSig, null))
    }

    @Test
    fun `NavWakeLockGuard holds finite lock across arrival until explicit stop release and never in idle`() {
        var now = 1_000L
        var acquires = 0
        var lastTimeout = 0L
        var releases = 0
        var factoryCalls = 0
        val guard = NavWakeLockGuard(
            clockMs = { now },
            timeoutMs = 15 * 60_000L,
            renewIntervalMs = 5 * 60_000L,
        )
        val handle = object : NavWakeLockHandle {
            override fun acquire(timeoutMs: Long) {
                acquires++
                lastTimeout = timeoutMs
            }

            override fun release() {
                releases++
            }
        }

        // Idle / cruise: renewIfDue is a no-op and lock is never held.
        assertFalse(guard.isHeld)
        guard.renewIfDue()
        assertEquals(0, acquires)

        // Navigation starts -> acquires finite timeout lock.
        guard.acquire {
            factoryCalls++
            handle
        }
        assertTrue(guard.isHeld)
        assertEquals(1, acquires)
        assertEquals(15 * 60_000L, lastTimeout)

        // Within renew interval -> throttled.
        now += 4 * 60_000L
        guard.renewIfDue()
        assertEquals(1, acquires)

        // Past renew interval -> refreshes finite timeout.
        now += 2 * 60_000L
        guard.renewIfDue()
        assertEquals(2, acquires)

        // Arrival window forces refresh and keeps lock held until stop().
        now += 10_000L
        guard.renewIfDue(force = true)
        assertTrue(guard.isHeld)
        assertEquals(3, acquires)
        assertEquals(0, releases)

        // Stop releases once; repeated release is idempotent.
        guard.release()
        assertFalse(guard.isHeld)
        assertEquals(1, releases)
        guard.release()
        assertEquals(1, releases)

        // Releasing with clearHandle drops cached handle so next session requests a fresh one.
        guard.release(clearHandle = true)
        guard.acquire {
            factoryCalls++
            handle
        }
        assertEquals(2, factoryCalls)
        guard.release(clearHandle = true)
        assertFalse(guard.isHeld)
    }

    @Test
    fun `resolveActiveRouteIndex picks primary route in preview and honors engine main path on live reroute`() {
        val ids = listOf(12, 13, 14)
        // Preview always starts on primary candidate 0.
        assertEquals(0, AmapNavSource.resolveActiveRouteIndex(guideActive = false, orderedIds = ids, engineMainRouteId = 13))
        // Live yaw/TMC reroute honors C++ engine's selected main path when present.
        assertEquals(1, AmapNavSource.resolveActiveRouteIndex(guideActive = true, orderedIds = ids, engineMainRouteId = 13))
        assertEquals(2, AmapNavSource.resolveActiveRouteIndex(guideActive = true, orderedIds = ids, engineMainRouteId = 14))
        // Falls back safely to 0 if unknown or null.
        assertEquals(0, AmapNavSource.resolveActiveRouteIndex(guideActive = true, orderedIds = ids, engineMainRouteId = 99))
        assertEquals(0, AmapNavSource.resolveActiveRouteIndex(guideActive = true, orderedIds = ids, engineMainRouteId = null))
    }

    @Test
    fun `off-route match and notify telemetry logs transitions only and never leaks coordinates or road names`() {
        // Initial matched fix logs once, subsequent 1Hz matched ticks are silent.
        assertTrue(AmapNavSource.shouldLogRouteMatch(prevMatched = null, prevAtMs = 0L, matched = true, nowMs = 1_000L))
        assertFalse(AmapNavSource.shouldLogRouteMatch(prevMatched = true, prevAtMs = 1_000L, matched = true, nowMs = 2_000L))
        assertFalse(AmapNavSource.shouldLogRouteMatch(prevMatched = true, prevAtMs = 1_000L, matched = true, nowMs = 60_000L))

        // Transition to unmatched logs immediately, throttles within 10s, heartbeats at >=10s, and logs recovery immediately.
        assertTrue(AmapNavSource.shouldLogRouteMatch(prevMatched = true, prevAtMs = 1_000L, matched = false, nowMs = 3_000L))
        assertFalse(AmapNavSource.shouldLogRouteMatch(prevMatched = false, prevAtMs = 3_000L, matched = false, nowMs = 8_000L))
        assertTrue(AmapNavSource.shouldLogRouteMatch(prevMatched = false, prevAtMs = 3_000L, matched = false, nowMs = 13_000L))
        assertTrue(AmapNavSource.shouldLogRouteMatch(prevMatched = false, prevAtMs = 13_000L, matched = true, nowMs = 14_000L))

        val matchTrace = AmapNavSource.formatRouteMatchTrace(
            matched = false,
            locationType = 1,
            accuracyM = 12.8f,
            speedKmh = 46,
            stepIndex = 3,
            linkIndex = 2,
        )
        assertEquals("matched=false locType=1 acc=12m spd=46 step=3 link=2", matchTrace)

        val notifyTrace = AmapNavSource.formatRouteNotifyTrace(notifyType = 2, success = true, distanceM = 350)
        assertEquals("type=2 ok=true dist=350m", notifyTrace)

        val parallelTrace = AmapNavSource.formatParallelRoadTrace(mainSideFlag = 1, elevatedFlag = 2, status = 1)
        assertEquals("mainSide=1 elevated=2 status=1", parallelTrace)
    }

    @Test
    fun `cross enlarged-view probe formatters stay redacted without coordinates or road names`() {
        assertEquals("none", AmapNavSource.extractHeaderHex(null))
        assertEquals("none", AmapNavSource.extractHeaderHex(byteArrayOf()))
        assertEquals("504b0304", AmapNavSource.extractHeaderHex(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x7F)))
        assertEquals("00ff", AmapNavSource.extractHeaderHex(byteArrayOf(0x00, 0xFF.toByte())))

        assertEquals(
            "show kind=model bytes=14320 hdr=504b0304 step=4 remainM=280",
            AmapNavSource.formatModelCrossTrace(bytes = 14_320, headerHex = "504b0304", step = 4, remainM = 280),
        )
        assertEquals(
            "show kind=real w=400 h=260 fmt=1 bmp=true step=5 remainM=190",
            AmapNavSource.formatRealCrossTrace(
                width = 400,
                height = 260,
                picFormat = 1,
                hasBitmap = true,
                step = 5,
                remainM = 190,
            ),
        )
    }
}

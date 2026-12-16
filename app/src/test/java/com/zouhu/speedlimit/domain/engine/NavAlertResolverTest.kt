package com.zouhu.speedlimit.domain.engine

import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.domain.model.OverSpeedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavAlertResolverTest {

    @Test
    fun `overspeed without camera or interval stays normal and never triggers severe`() {
        val state = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 105, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )

        assertEquals(80, state.displayRoadLimit)
        assertNull(state.banner)
        assertEquals(OverSpeedState.NORMAL, state.speedOverState)
        assertFalse(state.intervalAvgVisible)
        assertFalse(state.severeAlertActive)
    }

    @Test
    fun `point camera within 800m aligns OVER and SEVERE with shared threshold`() {
        val cruise = CruiseEnforcementSnapshot(
            cameraAhead = true,
            cameraType = CameraType.SPEED,
            cameraDistanceM = 320.0,
            cameraSpeedLimit = 80,
        )

        val normal = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 80, speedLimit = 80),
            cruise = cruise,
            thresholdPct = 10,
        )
        assertEquals(OverSpeedState.NORMAL, normal.speedOverState)
        assertFalse(normal.severeAlertActive)
        assertNotNull(normal.banner)
        assertEquals(NavAlertKind.POINT_CAMERA, normal.banner?.kind)
        assertEquals("测速拍照", normal.banner?.label)
        assertEquals(80, normal.banner?.limit)
        assertEquals("320m", normal.banner?.distanceText)

        val over = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 85, speedLimit = 80),
            cruise = cruise,
            thresholdPct = 10,
        )
        assertEquals(OverSpeedState.OVER, over.speedOverState)
        assertFalse(over.severeAlertActive)

        val severe = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 89, speedLimit = 80),
            cruise = cruise,
            thresholdPct = 10,
        )
        assertEquals(OverSpeedState.SEVERE, severe.speedOverState)
        assertTrue(severe.severeAlertActive)

        // Switching shared Settings threshold to 0% immediately lowers SEVERE trigger.
        val severeZeroPct = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 81, speedLimit = 80),
            cruise = cruise,
            thresholdPct = 0,
        )
        assertEquals(OverSpeedState.SEVERE, severeZeroPct.speedOverState)
        assertTrue(severeZeroPct.severeAlertActive)
    }

    @Test
    fun `point camera beyond 800m is ignored`() {
        val state = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 110, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                cameraAhead = true,
                cameraType = CameraType.SPEED,
                cameraDistanceM = 850.0,
                cameraSpeedLimit = 80,
            ),
            thresholdPct = 10,
        )

        assertNull(state.banner)
        assertEquals(OverSpeedState.NORMAL, state.speedOverState)
        assertFalse(state.severeAlertActive)
    }

    @Test
    fun `three-way limit separation never cross-fills displayed limits`() {
        // HTTP-only secondary road: no road limit from Navi or Horizon, only camera limit 60.
        val httpOnly = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 70, speedLimit = null),
            cruise = CruiseEnforcementSnapshot(
                roadSpeedLimit = null,
                cameraAhead = true,
                cameraType = CameraType.SPEED,
                cameraDistanceM = 240.0,
                cameraSpeedLimit = 60,
            ),
            thresholdPct = 10,
        )
        assertNull(httpOnly.displayRoadLimit)
        assertEquals(60, httpOnly.banner?.limit)
        assertEquals(OverSpeedState.SEVERE, httpOnly.speedOverState)
        assertTrue(httpOnly.severeAlertActive)

        // Road limit 80 and camera limit 60 stay completely independent; alerting uses camera 60 only.
        val separated = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 75, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                roadSpeedLimit = null,
                cameraAhead = true,
                cameraType = CameraType.SPEED,
                cameraDistanceM = 240.0,
                cameraSpeedLimit = 60,
            ),
            thresholdPct = 10,
        )
        assertEquals(80, separated.displayRoadLimit)
        assertEquals(60, separated.banner?.limit)
        assertEquals(OverSpeedState.SEVERE, separated.speedOverState)
        assertTrue(separated.severeAlertActive)

        // Camera with unknown limit never borrows road limit for display or alerting.
        val unknownCamLimit = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 130, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                roadSpeedLimit = 100,
                cameraAhead = true,
                cameraType = CameraType.MOBILE,
                cameraDistanceM = 300.0,
                cameraSpeedLimit = null,
            ),
            thresholdPct = 10,
        )
        // Horizon road limit takes precedence over Navi road limit.
        assertEquals(100, unknownCamLimit.displayRoadLimit)
        assertNull(unknownCamLimit.banner?.limit)
        assertEquals("移动测速", unknownCamLimit.banner?.label)
        assertEquals(OverSpeedState.UNKNOWN, unknownCamLimit.speedOverState)
        assertFalse(unknownCamLimit.severeAlertActive)
    }

    @Test
    fun `interval approach within 800m shows enter banner without average card`() {
        val state = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 82, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.APPROACH,
                    distanceToStartM = 420.0,
                ),
                intervalSpeedLimit = 80,
                intervalAvgVisible = false,
            ),
            thresholdPct = 10,
        )

        assertEquals(NavAlertKind.INTERVAL_APPROACH, state.banner?.kind)
        assertEquals("进入区间测速", state.banner?.label)
        assertEquals(80, state.banner?.limit)
        assertEquals("420m", state.banner?.distanceText)
        assertFalse(state.intervalAvgVisible)
        assertEquals(OverSpeedState.OVER, state.speedOverState)
        assertFalse(state.severeAlertActive)
    }

    @Test
    fun `interval inside switches label at 500m and evaluates average card independently`() {
        val midSection = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 96, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 3_000.0,
                    traveledM = 1_800.0,
                    avgKmh = 85.0,
                ),
                intervalSpeedLimit = 80,
                intervalAvgVisible = true,
            ),
            thresholdPct = 10,
        )

        assertEquals(NavAlertKind.INTERVAL_INSIDE, midSection.banner?.kind)
        assertEquals("区间测速", midSection.banner?.label)
        assertEquals("1.2km", midSection.banner?.distanceText)
        assertEquals(80, midSection.banner?.limit)
        // Instantaneous speed inside interval is OVER (never SEVERE per OverspeedDetector).
        assertEquals(OverSpeedState.OVER, midSection.speedOverState)
        assertTrue(midSection.intervalAvgVisible)
        assertEquals(85, midSection.intervalAvgKmh)
        assertEquals(OverSpeedState.OVER, midSection.intervalAvgState)
        assertFalse(midSection.severeAlertActive)

        // Remaining <= 500m switches label to ending prompt; severe avg triggers full alert.
        val endingSevere = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 78, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 3_000.0,
                    traveledM = 2_550.0,
                    avgKmh = 90.0,
                ),
                intervalSpeedLimit = 80,
                intervalAvgVisible = true,
            ),
            thresholdPct = 10,
        )

        assertEquals("区间测速结束", endingSevere.banner?.label)
        assertEquals("450m", endingSevere.banner?.distanceText)
        assertEquals(OverSpeedState.NORMAL, endingSevere.speedOverState)
        assertEquals(OverSpeedState.SEVERE, endingSevere.intervalAvgState)
        assertTrue(endingSevere.severeAlertActive)

        // Unreliable coverage (<70%) hides average card and suppresses avg severe alert.
        val lowCoverage = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 78, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 3_000.0,
                    traveledM = 2_550.0,
                    avgKmh = 95.0,
                ),
                intervalSpeedLimit = 80,
                intervalAvgVisible = false,
            ),
            thresholdPct = 10,
        )
        assertFalse(lowCoverage.intervalAvgVisible)
        assertEquals(OverSpeedState.NORMAL, lowCoverage.intervalAvgState)
        assertFalse(lowCoverage.severeAlertActive)
    }

    @Test
    fun `arrival suppresses banner, severe alert, and interval average card`() {
        val state = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 95, speedLimit = 60, arrived = true),
            cruise = CruiseEnforcementSnapshot(
                cameraAhead = true,
                cameraType = CameraType.SPEED,
                cameraDistanceM = 100.0,
                cameraSpeedLimit = 60,
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 1_000.0,
                    traveledM = 800.0,
                    avgKmh = 90.0,
                ),
                intervalSpeedLimit = 60,
                intervalAvgVisible = true,
            ),
            thresholdPct = 10,
        )

        assertEquals(60, state.displayRoadLimit)
        assertNull(state.banner)
        assertEquals(OverSpeedState.NORMAL, state.speedOverState)
        assertFalse(state.intervalAvgVisible)
        assertFalse(state.severeAlertActive)
    }

    @Test
    fun `falls back to nav SDK camera when cruise has no camera within 800m`() {
        val state = NavAlertResolver.resolve(
            nav = NavUiState(
                speedKmh = 72,
                speedLimit = 60,
                camera = NavCamera(type = CameraType.SPEED, distanceM = 200, limit = 60),
            ),
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )

        assertEquals(NavAlertKind.POINT_CAMERA, state.banner?.kind)
        assertEquals(60, state.banner?.limit)
        assertEquals("200m", state.banner?.distanceText)
        assertEquals(OverSpeedState.SEVERE, state.speedOverState)
        assertTrue(state.severeAlertActive)
    }

    @Test
    fun `pure HTTP interval without road limit alerts strictly on interval own limit`() {
        val state = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 92, speedLimit = null),
            cruise = CruiseEnforcementSnapshot(
                roadSpeedLimit = null,
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 3_000.0,
                    traveledM = 2_000.0,
                    avgKmh = 90.0,
                ),
                intervalSpeedLimit = 80,
                intervalAvgVisible = true,
            ),
            thresholdPct = 10,
        )

        assertNull(state.displayRoadLimit)
        assertEquals(NavAlertKind.INTERVAL_INSIDE, state.banner?.kind)
        assertEquals(80, state.banner?.limit)
        assertEquals(OverSpeedState.OVER, state.speedOverState)
        assertEquals(OverSpeedState.SEVERE, state.intervalAvgState)
        assertTrue(state.severeAlertActive)

        // Interval with no posted limit never borrows road limit even when speed exceeds road limit.
        val noIntervalLimit = NavAlertResolver.resolve(
            nav = NavUiState(speedKmh = 120, speedLimit = 80),
            cruise = CruiseEnforcementSnapshot(
                roadSpeedLimit = 80,
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 3_000.0,
                    traveledM = 2_000.0,
                    avgKmh = 110.0,
                ),
                intervalSpeedLimit = null,
                intervalAvgVisible = true,
            ),
            thresholdPct = 10,
        )
        assertEquals(80, noIntervalLimit.displayRoadLimit)
        assertEquals(OverSpeedState.UNKNOWN, noIntervalLimit.speedOverState)
        assertEquals(OverSpeedState.NORMAL, noIntervalLimit.intervalAvgState)
        assertFalse(noIntervalLimit.severeAlertActive)
    }

    @Test
    fun `interval endpoint camera in nav camera never triggers point-camera SEVERE when interval phase is NONE`() {
        val state = NavAlertResolver.resolve(
            nav = NavUiState(
                speedKmh = 110,
                camera = NavCamera(type = CameraType.INTERVAL, distanceM = 200, limit = 80),
            ),
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )
        assertNull(state.banner)
        assertEquals(OverSpeedState.NORMAL, state.speedOverState)
        assertFalse(state.severeAlertActive)
    }
}

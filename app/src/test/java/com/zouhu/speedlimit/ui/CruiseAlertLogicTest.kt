package com.zouhu.speedlimit.ui

import com.zouhu.speedlimit.data.location.LocationStatus
import com.zouhu.speedlimit.data.location.LocationTier
import com.zouhu.speedlimit.data.service.ServiceStatus
import com.zouhu.speedlimit.data.settings.AppSettings
import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.domain.model.RoadData
import com.zouhu.speedlimit.provider.baidu.RoadDataMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CruiseAlertLogicTest {

    private val goodStatus = LocationStatus(
        tier = LocationTier.GOOD,
        hasPosition = true,
        cruiseData = true,
        speed = true,
        accuracyM = 5f,
    )

    private fun gpsAt(speedKmh: Double) = GpsSample(
        latitude = 31.23,
        longitude = 121.47,
        speedMps = speedKmh / 3.6,
        accuracyM = 5f,
        hasFix = true,
        hasSpeed = true,
        hasAccuracy = true,
    )

    private fun buildState(
        road: RoadData,
        speedKmh: Double,
        thresholdPct: Int = 10,
        navActive: Boolean = false,
    ): CruiseUiState = buildCruiseUiState(
        road = road,
        gps = gpsAt(speedKmh),
        status = goodStatus,
        settings = AppSettings(thresholdPct = thresholdPct),
        navActive = navActive,
        serviceStatus = ServiceStatus(),
    )

    @Test
    fun `road limit is informational only and never triggers red or severe glow without camera`() {
        val state = buildState(
            road = RoadData(speedLimit = 60, isValid = true),
            speedKmh = 130.0,
        )

        assertEquals(60, state.limit)
        assertFalse(state.cameraAhead)
        assertEquals(OverSpeedState.NORMAL, state.overSpeed)
        assertFalse(isCruiseSevereAlertActive(state))
    }

    @Test
    fun `point camera alert uses camera own limit even when speed is below road limit`() {
        val road = RoadData(
            speedLimit = 80,
            cameraSpeedLimit = 60,
            cameraAhead = true,
            cameraType = CameraType.SPEED,
            distanceToCameraM = 280.0,
            isValid = true,
        )

        val over = buildState(road, speedKmh = 64.0, thresholdPct = 10)
        assertEquals(80, over.limit)
        assertEquals(60, over.cameraLimit)
        assertEquals(OverSpeedState.OVER, over.overSpeed)
        assertFalse(isCruiseSevereAlertActive(over))

        val severe = buildState(road, speedKmh = 70.0, thresholdPct = 10)
        assertEquals(80, severe.limit)
        assertEquals(60, severe.cameraLimit)
        assertEquals(OverSpeedState.SEVERE, severe.overSpeed)
        assertTrue(isCruiseSevereAlertActive(severe))
    }

    @Test
    fun `camera without posted speed limit never falls back to road limit for alerting`() {
        val road = RoadData(
            speedLimit = 60,
            cameraSpeedLimit = null,
            cameraAhead = true,
            cameraType = CameraType.MOBILE,
            distanceToCameraM = 220.0,
            isValid = true,
        )

        val state = buildState(road, speedKmh = 110.0, thresholdPct = 10)

        assertEquals(60, state.limit)
        assertTrue(state.cameraAhead)
        assertNull(state.cameraLimit)
        assertEquals(OverSpeedState.UNKNOWN, state.overSpeed)
        assertFalse(isCruiseSevereAlertActive(state))
    }

    @Test
    fun `pure HTTP degradation after horizon expires hides road sign and alerts on camera limit`() {
        val expiredHorizon = RoadData(
            speedLimit = 100,
            timestampMs = 500,
            isValid = false,
        )
        val httpOnly = RoadData(
            speedLimit = null,
            cameraSpeedLimit = 60,
            cameras = listOf(CameraInfo(type = CameraType.SPEED, speedLimit = 60, distanceM = 300.0)),
            cameraAhead = true,
            cameraType = CameraType.SPEED,
            distanceToCameraM = 300.0,
            timestampMs = 400,
            isValid = true,
        )
        val merged = RoadDataMerger.merge(horizon = expiredHorizon, http = httpOnly)

        val over = buildState(merged, speedKmh = 65.0, thresholdPct = 10)
        assertNull(over.limit)
        assertTrue(over.cameraAhead)
        assertEquals(60, over.cameraLimit)
        assertEquals(OverSpeedState.OVER, over.overSpeed)
        assertFalse(isCruiseSevereAlertActive(over))

        val severe = buildState(merged, speedKmh = 72.0, thresholdPct = 10)
        assertNull(severe.limit)
        assertEquals(60, severe.cameraLimit)
        assertEquals(OverSpeedState.SEVERE, severe.overSpeed)
        assertTrue(isCruiseSevereAlertActive(severe))
    }

    @Test
    fun `pure HTTP interval inside drives instant steady red and average severe edge glow`() {
        val httpInterval = RoadData(
            speedLimit = null,
            interval = IntervalSnapshot(
                phase = IntervalPhase.INSIDE,
                lengthM = 3_000.0,
                traveledM = 1_500.0,
                elapsedS = 60.0,
                validSpeedS = 54.0, // 90% coverage >= 70%
                avgKmh = 92.0,
            ),
            intervalSpeedLimit = 80,
            isValid = true,
        )
        val merged = RoadDataMerger.merge(horizon = RoadData(isValid = false), http = httpInterval)

        // Instant speed over 80 inside interval is steady OVER, while avg 92 (> 88) triggers SEVERE edge glow.
        val severeAvg = buildState(merged, speedKmh = 95.0, thresholdPct = 10)
        assertNull(severeAvg.limit)
        assertEquals(80, severeAvg.cameraLimit)
        assertEquals(80, severeAvg.intervalLimit)
        assertEquals(OverSpeedState.OVER, severeAvg.overSpeed)
        assertTrue(severeAvg.intervalAvgVisible)
        assertEquals(OverSpeedState.SEVERE, severeAvg.intervalAvg)
        assertTrue(isCruiseSevereAlertActive(severeAvg))

        // Low speed coverage (< 70%) hides average circle and suppresses average severe edge glow.
        val lowCoverage = buildState(
            merged.copy(
                interval = merged.interval.copy(validSpeedS = 30.0), // 50% < 70%
            ),
            speedKmh = 95.0,
            thresholdPct = 10,
        )
        assertFalse(lowCoverage.intervalAvgVisible)
        assertEquals(OverSpeedState.OVER, lowCoverage.overSpeed)
        assertFalse(isCruiseSevereAlertActive(lowCoverage))
    }

    @Test
    fun `interval without own speed limit never borrows road limit for alerting`() {
        val road = RoadData(
            speedLimit = 80,
            interval = IntervalSnapshot(
                phase = IntervalPhase.INSIDE,
                lengthM = 2_000.0,
                traveledM = 800.0,
                elapsedS = 40.0,
                validSpeedS = 40.0,
                avgKmh = 110.0,
            ),
            intervalSpeedLimit = null,
            isValid = true,
        )

        val state = buildState(road, speedKmh = 115.0, thresholdPct = 10)
        assertEquals(80, state.limit)
        assertNull(state.intervalLimit)
        assertEquals(OverSpeedState.UNKNOWN, state.overSpeed)
        assertEquals(OverSpeedState.NORMAL, state.intervalAvg)
        assertFalse(isCruiseSevereAlertActive(state))
    }

    @Test
    fun `approaching HTTP interval within 800m still surfaces when horizon camera is farther than 800m`() {
        val horizonFarCam = RoadData(
            speedLimit = 100,
            cameras = listOf(CameraInfo(type = CameraType.SPEED, speedLimit = 100, distanceM = 1_200.0)),
            cameraAhead = true,
            cameraType = CameraType.SPEED,
            distanceToCameraM = 1_200.0,
            cameraSpeedLimit = 100,
            isValid = true,
        )
        val httpApproachingInterval = RoadData(
            interval = IntervalSnapshot(
                phase = IntervalPhase.APPROACH,
                distanceToStartM = 450.0,
            ),
            intervalSpeedLimit = 80,
            isValid = true,
        )
        val merged = RoadDataMerger.merge(horizon = horizonFarCam, http = httpApproachingInterval)

        val state = buildState(merged, speedKmh = 92.0, thresholdPct = 10)
        assertEquals(100, state.limit)
        assertTrue(state.cameraAhead)
        assertEquals(CameraType.INTERVAL, state.cameraType)
        assertEquals("进入区间测速", state.cameraLabel)
        assertEquals(80, state.cameraLimit)
        assertEquals(OverSpeedState.SEVERE, state.overSpeed)
        assertTrue(isCruiseSevereAlertActive(state))
    }

    @Test
    fun `home cruise interval capsule shows ending copy only within 500m`() {
        val midSection = buildState(
            road = RoadData(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 3_000.0,
                    traveledM = 1_200.0, // remaining = 1800m > 500m
                    elapsedS = 60.0,
                    validSpeedS = 54.0,
                    avgKmh = 75.0,
                ),
                intervalSpeedLimit = 80,
                isValid = true,
            ),
            speedKmh = 76.0,
        )
        assertEquals("区间测速", midSection.cameraLabel)
        assertEquals("1.8km", midSection.cameraDistText)

        val endingSection = buildState(
            road = RoadData(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 3_000.0,
                    traveledM = 2_550.0, // remaining = 450m <= 500m
                    elapsedS = 110.0,
                    validSpeedS = 100.0,
                    avgKmh = 78.0,
                ),
                intervalSpeedLimit = 80,
                isValid = true,
            ),
            speedKmh = 76.0,
        )
        assertEquals("区间测速结束", endingSection.cameraLabel)
        assertEquals("450m", endingSection.cameraDistText)

        // AimlessMode standalone interval-end camera (SubCameraExtType=26, no active INSIDE tracker)
        // renders as an approaching interval-end capsule without faking average speed.
        val standaloneEnd = buildState(
            road = RoadData(
                cameraAhead = true,
                cameraType = CameraType.INTERVAL,
                cameraSpeedLimit = 80,
                distanceToCameraM = 320.0,
                isValid = true,
            ),
            speedKmh = 85.0,
        )
        assertTrue(standaloneEnd.cameraAhead)
        assertEquals(CameraType.INTERVAL, standaloneEnd.cameraType)
        assertEquals("区间测速结束", standaloneEnd.cameraLabel)
        assertEquals("320m", standaloneEnd.cameraDistText)
        assertEquals(80, standaloneEnd.cameraLimit)
        assertFalse(standaloneEnd.intervalAvgVisible)
        assertEquals(OverSpeedState.OVER, standaloneEnd.overSpeed)
    }
}

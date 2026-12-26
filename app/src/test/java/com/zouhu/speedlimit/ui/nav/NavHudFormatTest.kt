package com.zouhu.speedlimit.ui.nav

import com.zouhu.speedlimit.domain.engine.CruiseEnforcementSnapshot
import com.zouhu.speedlimit.domain.engine.NavAlertKind
import com.zouhu.speedlimit.domain.engine.NavAlertResolver
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavLane
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavHudFormatTest {

    @Test
    fun navRecenterButtonShowsOnlyWhenDetachedOutsideOverview() {
        assertFalse(shouldShowNavRecenter(navDetached = false, fullView = false))
        assertTrue(shouldShowNavRecenter(navDetached = true, fullView = false))
        assertFalse(shouldShowNavRecenter(navDetached = false, fullView = true))
        assertFalse(shouldShowNavRecenter(navDetached = true, fullView = true))
    }

    @Test
    fun turnDistanceUsesMetersBelowOneKilometerAndKilometersAbove() {
        assertEquals("0" to " 米", formatNavTurnDistance(-10))
        assertEquals("315" to " 米", formatNavTurnDistance(315))
        assertEquals("999" to " 米", formatNavTurnDistance(999))
        assertEquals("1.0" to " 公里", formatNavTurnDistance(1_000))
        assertEquals("12.5" to " 公里", formatNavTurnDistance(12_500))
    }

    @Test
    fun etaDurationFormatsSubMinuteMinutesAndHoursConcisely() {
        assertEquals("0 分钟", formatNavEtaDuration(0))
        assertEquals("0 分钟", formatNavEtaDuration(-5))
        assertEquals("<1 分钟", formatNavEtaDuration(45))
        assertEquals("40 分钟", formatNavEtaDuration(40 * 60))
        assertEquals("1 小时", formatNavEtaDuration(60 * 60))
        assertEquals("1 小时 25 分钟", formatNavEtaDuration(85 * 60))
    }

    @Test
    fun etaDistanceFormatsMetersAndKilometers() {
        assertEquals("0 米", formatNavEtaDistance(-1))
        assertEquals("450 米", formatNavEtaDistance(450))
        assertEquals("1.0 公里", formatNavEtaDistance(1_000))
        assertEquals("50.9 公里", formatNavEtaDistance(50_900))
    }

    @Test
    fun compactTurnRowUsesRegularDensityForNormalDistanceAndRoad() {
        val m = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "12",
            distanceUnit = " 米",
            roadName = "江浦南路",
        )
        assertEquals(NavTurnRowDensity.REGULAR, m.density)
        assertEquals(56f, m.minHeightDp, 0.01f)
        assertEquals(38f, m.iconSizeDp, 0.01f)
        assertEquals(32f, m.distanceValueSp, 0.01f)
        assertEquals(14f, m.distanceUnitSp, 0.01f)
        assertEquals(17f, m.roadNameSp, 0.01f)
    }

    @Test
    fun compactTurnRowPreservesDistancePriorityAndTrimsRoadSizeForLongRoadNames() {
        val m = resolveNavTurnRowMetrics(
            cardWidthDp = 368f,
            distanceValue = "1.2",
            distanceUnit = " 公里",
            roadName = "苏州市工业园区现代大道辅路",
        )
        assertEquals(NavTurnRowDensity.REGULAR, m.density)
        assertEquals(56f, m.minHeightDp, 0.01f)
        assertEquals(32f, m.distanceValueSp, 0.01f)
        assertEquals(15.5f, m.roadNameSp, 0.01f)
    }

    @Test
    fun compactTurnRowSwitchesToCompactDensityOnNarrowOrLongDistanceCombosWithoutGrowingHeight() {
        // 360dp phone (card 336dp) with long km distance + multi-char road name -> COMPACT.
        val longKm = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "12.5",
            distanceUnit = " 公里",
            roadName = "京沪高速苏州工业园区",
        )
        assertEquals(NavTurnRowDensity.COMPACT, longKm.density)
        assertEquals(56f, longKm.minHeightDp, 0.01f)
        assertEquals(28f, longKm.distanceValueSp, 0.01f)
        assertEquals(15f, longKm.roadNameSp, 0.01f)
        assertTrue(longKm.distanceUnitSp >= 11f)

        // 320dp narrow screen (card 296dp) or scaled accessibility font -> COMPACT.
        val narrow = resolveNavTurnRowMetrics(
            cardWidthDp = 296f,
            distanceValue = "435",
            distanceUnit = " 米",
            roadName = "青阳中路",
        )
        assertEquals(NavTurnRowDensity.COMPACT, narrow.density)
        assertEquals(56f, narrow.minHeightDp, 0.01f)

        val largeFont = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "435",
            distanceUnit = " 米",
            roadName = "青阳中路",
            fontScale = 1.2f,
        )
        assertEquals(NavTurnRowDensity.COMPACT, largeFont.density)
        assertEquals(56f, largeFont.minHeightDp, 0.01f)

        // Blank road name keeps identical row height so turn switches never jump vertically.
        val noRoad = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "80",
            distanceUnit = " 米",
            roadName = "   ",
        )
        assertEquals(NavTurnRowDensity.REGULAR, noRoad.density)
        assertEquals(56f, noRoad.minHeightDp, 0.01f)
    }

    @Test
    fun topCardHeightCombinationsStayCompactAndConsistent() {
        assertEquals(0f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = false, hasAlert = false), 0.01f)
        assertEquals(56f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = false, hasAlert = false), 0.01f)
        assertEquals(56f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = true, hasAlert = false), 0.01f)
        assertEquals(48f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = false, hasAlert = true), 0.01f)
        assertEquals(112.5f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = true, hasAlert = false), 0.01f)
        assertEquals(104.5f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = false, hasAlert = true), 0.01f)
        assertEquals(104.5f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = true, hasAlert = true), 0.01f)
        assertEquals(161f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = true, hasAlert = true), 0.01f)
    }

    @Test
    fun amapRoadLimitSectionNeverExpandsTopCardWhileBottomLeftCardDisplaysIt() {
        // Cloud speed-limit section (onUpdateNaviSpeedLimitSection) drives bottom-left road limit
        // card only (D-10), never adding an alert strip to the unified top guidance card.
        val nav = NavUiState(
            turn = NavTurn(distanceM = 1_500, roadName = "中环东线", maneuver = NavManeuver.STRAIGHT),
            speedKmh = 82,
            speedLimit = 80,
        )
        val alert = NavAlertResolver.resolve(
            nav = nav,
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )
        assertEquals(80, alert.displayRoadLimit)
        assertNull(alert.banner)
        assertEquals(
            56f,
            estimateNavTopCardHeightDp(
                hasTurn = nav.turn != null,
                hasLanes = nav.lanes.isNotEmpty(),
                hasAlert = alert.banner != null,
            ),
            0.01f,
        )
    }

    @Test
    fun amapPointCameraAndCompositeLaneCombinationsResolveExpectedTopCardHeights() {
        val sampleTurn = NavTurn(distanceM = 320, roadName = "现代大道", maneuver = NavManeuver.RIGHT)
        val compositeLanes = listOf(
            NavLane(
                directions = listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT),
                recommended = true,
                recommendedDirections = listOf(LaneDirection.RIGHT),
            ),
            NavLane(
                directions = listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT, LaneDirection.RIGHT),
                recommended = false,
            ),
        )

        // AMap updateCameraInfo fixed speed camera + turn + composite frontLane -> 3-layer 161dp.
        val fixedCamNav = NavUiState(
            turn = sampleTurn,
            lanes = compositeLanes,
            speedKmh = 75,
            speedLimit = 80,
            camera = NavCamera(type = CameraType.SPEED, distanceM = 350, limit = 60),
        )
        val fixedCamAlert = NavAlertResolver.resolve(
            nav = fixedCamNav,
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )
        assertEquals(NavAlertKind.POINT_CAMERA, fixedCamAlert.banner?.kind)
        assertEquals(60, fixedCamAlert.banner?.limit)
        assertEquals(
            161f,
            estimateNavTopCardHeightDp(
                hasTurn = fixedCamNav.turn != null,
                hasLanes = fixedCamNav.lanes.isNotEmpty(),
                hasAlert = fixedCamAlert.banner != null,
            ),
            0.01f,
        )

        // AMap mobile camera with unknown limit still uses the 48dp embedded alert row -> 104.5dp.
        val mobileCamNav = NavUiState(
            turn = sampleTurn,
            speedKmh = 70,
            camera = NavCamera(type = CameraType.MOBILE, distanceM = 280, limit = null),
        )
        val mobileCamAlert = NavAlertResolver.resolve(
            nav = mobileCamNav,
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )
        assertNotNull(mobileCamAlert.banner)
        assertNull(mobileCamAlert.banner?.limit)
        assertEquals(
            104.5f,
            estimateNavTopCardHeightDp(
                hasTurn = mobileCamNav.turn != null,
                hasLanes = mobileCamNav.lanes.isNotEmpty(),
                hasAlert = mobileCamAlert.banner != null,
            ),
            0.01f,
        )

        // Isolated interval-endpoint camera in nav.camera without interval phase -> no alert row.
        val isolatedEndpointNav = NavUiState(
            turn = sampleTurn,
            lanes = compositeLanes,
            speedKmh = 85,
            camera = NavCamera(type = CameraType.INTERVAL, distanceM = 220, limit = 80),
        )
        val isolatedEndpointAlert = NavAlertResolver.resolve(
            nav = isolatedEndpointNav,
            cruise = CruiseEnforcementSnapshot(),
            thresholdPct = 10,
        )
        assertNull(isolatedEndpointAlert.banner)
        assertEquals(
            112.5f,
            estimateNavTopCardHeightDp(
                hasTurn = isolatedEndpointNav.turn != null,
                hasLanes = isolatedEndpointNav.lanes.isNotEmpty(),
                hasAlert = isolatedEndpointAlert.banner != null,
            ),
            0.01f,
        )
    }

    @Test
    fun amapIntervalApproachAndInsideStatesResolveCompactTopCardHeights() {
        val sampleTurn = NavTurn(distanceM = 12_500, roadName = "京沪高速苏州工业园区", maneuver = NavManeuver.STRAIGHT)
        val lanes = listOf(
            NavLane(directions = listOf(LaneDirection.STRAIGHT), recommended = true),
        )

        // AMap updateIntervalCameraInfo approach -> 3-layer 161dp while turn row switches to COMPACT.
        val (distVal, distUnit) = formatNavTurnDistance(sampleTurn.distanceM)
        val turnMetrics = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = distVal,
            distanceUnit = distUnit,
            roadName = sampleTurn.roadName,
        )
        assertEquals(NavTurnRowDensity.COMPACT, turnMetrics.density)
        assertEquals(56f, turnMetrics.minHeightDp, 0.01f)

        val approachAlert = NavAlertResolver.resolve(
            nav = NavUiState(turn = sampleTurn, lanes = lanes, speedKmh = 95, speedLimit = 100),
            cruise = CruiseEnforcementSnapshot(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.APPROACH,
                    distanceToStartM = 400.0,
                ),
                intervalSpeedLimit = 100,
                intervalAvgVisible = false,
            ),
            thresholdPct = 10,
        )
        assertEquals(NavAlertKind.INTERVAL_APPROACH, approachAlert.banner?.kind)
        assertEquals("进入区间测速", approachAlert.banner?.label)
        assertFalse(approachAlert.intervalAvgVisible)
        assertEquals(
            161f,
            estimateNavTopCardHeightDp(hasTurn = true, hasLanes = true, hasAlert = approachAlert.banner != null),
            0.01f,
        )

        // AMap native interval inside (D-10 avg > 0 visible in bottom-left) -> top card 104.5dp (turn + alert).
        val insideAlert = NavAlertResolver.resolve(
            nav = NavUiState(turn = sampleTurn, speedKmh = 98, speedLimit = 100),
            cruise = CruiseEnforcementSnapshot(
                interval = IntervalSnapshot(
                    phase = IntervalPhase.INSIDE,
                    lengthM = 5_000.0,
                    traveledM = 4_600.0,
                    avgKmh = 96.0,
                ),
                intervalSpeedLimit = 100,
                intervalAvgVisible = true,
            ),
            thresholdPct = 10,
        )
        assertEquals(NavAlertKind.INTERVAL_INSIDE, insideAlert.banner?.kind)
        assertEquals("区间测速结束", insideAlert.banner?.label)
        assertTrue(insideAlert.intervalAvgVisible)
        assertEquals(
            104.5f,
            estimateNavTopCardHeightDp(hasTurn = true, hasLanes = false, hasAlert = insideAlert.banner != null),
            0.01f,
        )
    }
}

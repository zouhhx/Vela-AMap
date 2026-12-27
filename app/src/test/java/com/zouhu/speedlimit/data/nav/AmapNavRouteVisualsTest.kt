package com.zouhu.speedlimit.data.nav

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.domain.model.NavPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapNavRouteVisualsTest {

    @Test
    fun `toAmapMarkerRotateAngle converts clockwise compass bearing to counter-clockwise degrees`() {
        assertEquals(0f, AmapNavRouteVisuals.toAmapMarkerRotateAngle(0f), 1e-3f)
        assertEquals(270f, AmapNavRouteVisuals.toAmapMarkerRotateAngle(90f), 1e-3f)
        assertEquals(180f, AmapNavRouteVisuals.toAmapMarkerRotateAngle(180f), 1e-3f)
        assertEquals(90f, AmapNavRouteVisuals.toAmapMarkerRotateAngle(270f), 1e-3f)
        assertEquals(90f, AmapNavRouteVisuals.toAmapMarkerRotateAngle(-90f), 1e-3f)
        assertEquals(0f, AmapNavRouteVisuals.toAmapMarkerRotateAngle(Float.NaN), 1e-3f)
        assertEquals(0f, AmapNavRouteVisuals.toAmapMarkerRotateAngle(Float.POSITIVE_INFINITY), 1e-3f)
    }

    @Test
    fun `buildRouteGeometry deduplicates junction vertices and maps per-link traffic indices`() {
        val p0 = NavPoint(31.2300, 121.4700)
        val p1 = NavPoint(31.2310, 121.4700)
        val p2 = NavPoint(31.2320, 121.4700) // junction shared with next link
        val p3 = NavPoint(31.2320, 121.4710)
        val p4 = NavPoint(31.2320, 121.4720)

        val steps = listOf(
            RawNavStep(
                iconType = 3,
                links = listOf(
                    RawNavLink(trafficStatus = AmapNavRouteVisuals.TRAFFIC_SMOOTH, coords = listOf(p0, p1, p2)),
                ),
            ),
            RawNavStep(
                iconType = 9,
                links = listOf(
                    // Traffic status 0 on link falls back to trafficByLinkIndex[1] = JAM (3)
                    RawNavLink(trafficStatus = 0, coords = listOf(p2, p3, p4)),
                ),
            ),
        )

        val geo = AmapNavRouteVisuals.buildRouteGeometry(
            steps = steps,
            fallbackCoords = emptyList(),
            trafficByLinkIndex = mapOf(1 to AmapNavRouteVisuals.TRAFFIC_JAM),
        )

        assertEquals(listOf(p0, p1, p2, p3, p4), geo.points)
        assertEquals(
            listOf(
                AmapNavRouteVisuals.TRAFFIC_SMOOTH,
                AmapNavRouteVisuals.TRAFFIC_SMOOTH,
                AmapNavRouteVisuals.TRAFFIC_JAM,
                AmapNavRouteVisuals.TRAFFIC_JAM,
                AmapNavRouteVisuals.TRAFFIC_JAM,
            ),
            geo.trafficIndices,
        )
        assertEquals(listOf(2, 4), geo.stepEndVertexIndices)
        assertEquals(0..2, geo.linkVertexRanges[AmapNavRouteVisuals.packStepLink(0, 0)])
        assertEquals(2..4, geo.linkVertexRanges[AmapNavRouteVisuals.packStepLink(1, 0)])
    }

    @Test
    fun `buildRouteGeometry falls back cleanly when steps are empty`() {
        val fallback = listOf(
            NavPoint(31.2300, 121.4700),
            NavPoint(31.2300, 121.4700), // duplicate removed
            NavPoint(Double.NaN, 121.4700), // invalid dropped
            NavPoint(31.2310, 121.4710),
        )
        val geo = AmapNavRouteVisuals.buildRouteGeometry(
            steps = emptyList(),
            fallbackCoords = fallback,
        )
        assertEquals(2, geo.points.size)
        assertEquals(listOf(0, 0), geo.trafficIndices)
        assertEquals(listOf(1), geo.stepEndVertexIndices)
    }

    @Test
    fun `computePassedVertexIndex projects smoothly along link and suppresses tiny backward jitter`() {
        val p0 = NavPoint(31.2300, 121.4700)
        val p1 = NavPoint(31.2310, 121.4700)
        val p2 = NavPoint(31.2320, 121.4700)
        val geo = AmapNavRouteVisuals.buildRouteGeometry(
            steps = listOf(
                RawNavStep(
                    iconType = 9,
                    links = listOf(RawNavLink(1, listOf(p0, p1, p2))),
                ),
            ),
            fallbackCoords = emptyList(),
        )

        // Halfway between p0 and p1 -> ~0.5
        val mid = AmapNavRouteVisuals.computePassedVertexIndex(
            geometry = geo,
            curStep = 0,
            curLink = 0,
            curPoint = 0,
            carLat = 31.2305,
            carLng = 121.4700,
            previousPassed = 0f,
        )
        assertEquals(0.5f, mid, 0.03f)

        // Slight backward GPS wobble (~0.42) should keep 0.5f monotonically
        val jitter = AmapNavRouteVisuals.computePassedVertexIndex(
            geometry = geo,
            curStep = 0,
            curLink = 0,
            curPoint = 0,
            carLat = 31.23042,
            carLng = 121.4700,
            previousPassed = mid,
        )
        assertEquals(mid, jitter, 1e-4f)

        // Advancing past p1 -> ~1.5
        val later = AmapNavRouteVisuals.computePassedVertexIndex(
            geometry = geo,
            curStep = 0,
            curLink = 0,
            curPoint = 1,
            carLat = 31.2315,
            carLng = 121.4700,
            previousPassed = mid,
        )
        assertEquals(1.5f, later, 0.03f)
    }

    @Test
    fun `extractTurnArrowPoints slices fixed-length corner arrow and hides on final step or far approach`() {
        // Build an L-shaped route: 111m North then 100m East
        val pStart = NavPoint(31.2300, 121.4700)
        val pCorner = NavPoint(31.2310, 121.4700)
        val pEnd = NavPoint(31.2310, 121.4712)
        val geo = AmapNavRouteVisuals.buildRouteGeometry(
            steps = listOf(
                RawNavStep(3, listOf(RawNavLink(1, listOf(pStart, pCorner)))),
                RawNavStep(9, listOf(RawNavLink(1, listOf(pCorner, pEnd)))),
            ),
            fallbackCoords = emptyList(),
        )

        val arrow = AmapNavRouteVisuals.extractTurnArrowPoints(
            geometry = geo,
            curStep = 0,
            curStepRetainDistanceM = 80,
            backMeters = 28.0,
            forwardMeters = 34.0,
        )
        assertEquals(3, arrow.size)
        assertEquals(pCorner, arrow[1])
        val backLen = BaiduMappers.haversine(arrow[0].lat, arrow[0].lng, pCorner.lat, pCorner.lng)
        val fwdLen = BaiduMappers.haversine(pCorner.lat, pCorner.lng, arrow[2].lat, arrow[2].lng)
        assertEquals(28.0, backLen, 1.5)
        assertEquals(34.0, fwdLen, 1.5)

        // Too far away (> maxApproachM): hidden
        assertTrue(
            AmapNavRouteVisuals.extractTurnArrowPoints(
                geometry = geo,
                curStep = 0,
                curStepRetainDistanceM = 800,
            ).isEmpty(),
        )

        // Final step (approaching destination, no next step): hidden
        assertTrue(
            AmapNavRouteVisuals.extractTurnArrowPoints(
                geometry = geo,
                curStep = 1,
                curStepRetainDistanceM = 40,
            ).isEmpty(),
        )
    }

    @Test
    fun `computeRouteBearingAt and resolveNavHeading lock stationary camera onto planned route direction`() {
        // Route heading due South (~180 deg)
        val southRoute = listOf(
            NavPoint(32.1000, 118.9000),
            NavPoint(32.0990, 118.9000),
        )
        val bearing = AmapNavRouteVisuals.computeRouteBearingAt(southRoute, vertexIndex = 0f)!!
        assertEquals(180f, bearing, 1.0f)

        // Stationary (0 km/h) with noisy/zero GPS bearing must lock onto route tangent (180 deg)
        assertEquals(
            180f,
            AmapNavRouteVisuals.resolveNavHeading(
                speedKmh = 0f,
                gpsBearing = 0f,
                roadBearing = 0f,
                routeTangentBearing = bearing,
                previousBearing = null,
            ),
            1.0f,
        )
        assertEquals(
            180f,
            AmapNavRouteVisuals.resolveNavHeading(
                speedKmh = 1.5f,
                gpsBearing = 265f,
                roadBearing = 0f,
                routeTangentBearing = bearing,
                previousBearing = 0f,
            ),
            1.0f,
        )

        // Moving (>= 3 km/h) tracks live matched GPS bearing
        assertEquals(
            142f,
            AmapNavRouteVisuals.resolveNavHeading(
                speedKmh = 45f,
                gpsBearing = 142f,
                roadBearing = 140f,
                routeTangentBearing = bearing,
                previousBearing = 180f,
            ),
            0.5f,
        )
    }

    @Test
    fun `computeDrivingCameraTarget offsets ahead along bearing without altering projection anchor`() {
        val carLat = 32.1000
        val carLng = 118.9000
        val southCam = AmapNavRouteVisuals.computeDrivingCameraTarget(
            carLat = carLat,
            carLng = carLng,
            zoom = 18.2f,
            bearingDeg = 180f,
            viewportHeightDp = 800f,
        )
        assertTrue("Facing South should shift camera target South of car", southCam.lat < carLat)
        assertEquals(carLng, southCam.lng, 1e-5)
        val distM = BaiduMappers.haversine(carLat, carLng, southCam.lat, southCam.lng)
        assertTrue("Lookahead at z=18.2, 58deg should be ~140-185m, was $distM", distM in 140.0..185.0)
    }

    @Test
    fun `computeOverviewCameraTarget frames route with asymmetric HUD padding`() {
        val route = listOf(
            NavPoint(32.10, 118.92),
            NavPoint(31.97, 118.80),
        )
        val symmetric = AmapNavRouteVisuals.computeOverviewCameraTarget(
            route = route,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            density = 3f,
            padLeftPx = 108,
            padRightPx = 108,
            padTopPx = 360,
            padBottomPx = 360,
        )!!
        val topHeavy = AmapNavRouteVisuals.computeOverviewCameraTarget(
            route = route,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            density = 3f,
            padLeftPx = 108,
            padRightPx = 108,
            padTopPx = 480,
            padBottomPx = 360,
        )!!
        assertTrue("Overview zoom should sit in city range, was ${topHeavy.zoom}", topHeavy.zoom in 10.0f..13.5f)
        assertEquals(0f, topHeavy.tilt, 1e-3f)
        assertEquals(0f, topHeavy.bearing, 1e-3f)
        // Larger top padding shifts camera center slightly North so route sits lower in safe area.
        assertTrue(topHeavy.lat > symmetric.lat)
    }

    @Test
    fun `interpolateCameraGlide converges center exponentially when zooming in and takes shortest bearing arc`() {
        val overview = AmapNavRouteVisuals.CameraPose(lat = 32.03, lng = 118.86, zoom = 11.2f, tilt = 0f, bearing = 350f)
        val driving = AmapNavRouteVisuals.CameraPose(lat = 32.10, lng = 118.92, zoom = 18.2f, tilt = 45f, bearing = 10f)

        val mid = AmapNavRouteVisuals.interpolateCameraGlide(
            start = overview,
            end = driving,
            fraction = 0.5f,
            entering3d = true,
        )
        // Exponential 2^(-z) coupling at t=0.5 (zoom 14.7) must already be >90% converged to driving lat!
        val remainingLatFrac = kotlin.math.abs(mid.lat - driving.lat) / kotlin.math.abs(overview.lat - driving.lat)
        assertTrue("Expected >90% convergence at t=0.5, remaining=$remainingLatFrac", remainingLatFrac < 0.10)
        // Shortest arc from 350 deg -> 10 deg at t=0.5 passes through 0 deg (North), not 180 deg!
        val distFromNorth = minOf(mid.bearing, 360f - mid.bearing)
        assertEquals(0f, distFromNorth, 0.5f)
        // Delayed 3D tilt should be well below linear midpoint (22.5 deg) at t=0.5
        assertTrue("Expected delayed tilt < 20 deg at t=0.5, was ${mid.tilt}", mid.tilt < 20f)
    }

    @Test
    fun `drivingLookaheadScaleForTilt preserves 45deg baseline and defaults to 58deg`() {
        assertEquals(58f, AmapNavRouteVisuals.DEFAULT_DRIVING_TILT_DEG, 1e-4f)
        assertEquals(1.0, AmapNavRouteVisuals.drivingLookaheadScaleForTilt(0f), 1e-4)
        assertEquals(1.32, AmapNavRouteVisuals.drivingLookaheadScaleForTilt(45f), 1e-4)

        val scale58 = AmapNavRouteVisuals.drivingLookaheadScaleForTilt(58f)
        assertEquals(scale58, AmapNavRouteVisuals.drivingLookaheadScaleForTilt(Float.NaN), 1e-4)
        val scale62 = AmapNavRouteVisuals.drivingLookaheadScaleForTilt(62f)
        val scaleClamp = AmapNavRouteVisuals.drivingLookaheadScaleForTilt(85f)
        val scale68 = AmapNavRouteVisuals.drivingLookaheadScaleForTilt(68f)
        assertTrue("58deg scale should exceed 45deg baseline, was $scale58", scale58 in 1.60..1.75)
        assertTrue("62deg scale should exceed 58deg, was $scale62", scale62 > scale58 && scale62 < 2.0)
        assertEquals(scale68, scaleClamp, 1e-4)

        val carLat = 32.1000
        val carLng = 118.9000
        val cam45 = AmapNavRouteVisuals.computeDrivingCameraTarget(carLat, carLng, 18.2f, 0f, 900f, tiltDeg = 45f)
        val cam58 = AmapNavRouteVisuals.computeDrivingCameraTarget(carLat, carLng, 18.2f, 0f, 900f, tiltDeg = 58f)
        val camDefault = AmapNavRouteVisuals.computeDrivingCameraTarget(carLat, carLng, 18.2f, 0f, 900f)
        val cam62 = AmapNavRouteVisuals.computeDrivingCameraTarget(carLat, carLng, 18.2f, 0f, 900f, tiltDeg = 62f)
        assertEquals(cam58.lat, camDefault.lat, 1e-9)
        assertTrue("58deg pitch should shift lookahead target further North than 45deg", cam58.lat > cam45.lat)
        assertTrue("Steeper 62deg pitch should shift lookahead target further North", cam62.lat > cam58.lat)
    }

    @Test
    fun `drivingLookaheadOffsetDp anchors car near lower fifth on portrait and protects short screens`() {
        // Standard 900 dp portrait phone -> ~261 dp (~21.5% from bottom, clearing ETA bar)
        assertEquals(261f, AmapNavRouteVisuals.drivingLookaheadOffsetDp(900f), 1e-2f)
        // Tall 940 dp flagship -> ~272.6 dp; ultra-tall capped at 275 dp
        assertEquals(272.6f, AmapNavRouteVisuals.drivingLookaheadOffsetDp(940f), 0.1f)
        assertEquals(275f, AmapNavRouteVisuals.drivingLookaheadOffsetDp(1_100f), 1e-2f)
        // Compact 760 dp phone -> capped by safe bottom reserve (760 * 0.5 - 185 = 195 dp)
        assertEquals(195f, AmapNavRouteVisuals.drivingLookaheadOffsetDp(760f), 1e-2f)
        // Landscape 412 dp phone -> safely clamped to 48 dp minimum floor so compass clears ETA bar
        assertEquals(48f, AmapNavRouteVisuals.drivingLookaheadOffsetDp(412f), 1e-2f)
        // Invalid height falls back to 800 dp safe value (215 dp)
        assertEquals(215f, AmapNavRouteVisuals.drivingLookaheadOffsetDp(Float.NaN), 1e-2f)
    }

    @Test
    fun `toAmapScreenMarkerAngle matches AMap billboard CCW convention across all quadrants`() {
        // Driving East (90 deg) with follow camera facing East (90 deg):
        // - Car puck points straight UP on screen -> 0 deg
        // - True-North compass ring rotates 90 deg CCW so '北' sits at 9 o'clock and '东' sits at 12 o'clock
        assertEquals(0f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(90f, 90f), 1e-3f)
        assertEquals(90f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(0f, 90f), 1e-3f)

        // Driving South (180 deg) with camera facing South (180 deg): '北' at 6 o'clock (180 deg)
        assertEquals(0f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(180f, 180f), 1e-3f)
        assertEquals(180f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(0f, 180f), 1e-3f)

        // Driving West (270 deg) with camera facing West (270 deg): '北' at 3 o'clock (270 deg CCW)
        assertEquals(0f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(270f, 270f), 1e-3f)
        assertEquals(270f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(0f, 270f), 1e-3f)

        // 2D North-up Overview (camera = 0 deg) while car heads East (90 deg): arrow points right (270 deg CCW)
        assertEquals(270f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(90f, 0f), 1e-3f)
        assertEquals(0f, AmapNavRouteVisuals.toAmapScreenMarkerAngle(Float.NaN, 90f), 1e-3f)
    }

    @Test
    fun `interpolateDrivingPose glides position linearly and wraps heading via shortest arc`() {
        val from = AmapNavRouteVisuals.DrivingPoseSample(32.1000, 118.9000, 350f)
        val to = AmapNavRouteVisuals.DrivingPoseSample(32.1002, 118.9004, 10f)

        val mid = AmapNavRouteVisuals.interpolateDrivingPose(from, to, 0.5f)
        assertEquals(32.1001, mid.lat, 1e-7)
        assertEquals(118.9002, mid.lng, 1e-7)
        val distFromNorth = minOf(mid.bearing, 360f - mid.bearing)
        assertEquals(0f, distFromNorth, 0.1f)

        // Clamped outside [0, 1]
        assertEquals(from.lat, AmapNavRouteVisuals.interpolateDrivingPose(from, to, -0.5f).lat, 1e-7)
        assertEquals(to.lat, AmapNavRouteVisuals.interpolateDrivingPose(from, to, 1.5f).lat, 1e-7)
    }

    @Test
    fun `resolveDrivingInterpDurationMs cushions 1Hz ticks and snaps on teleports`() {
        // First interval unknown -> default 1080 ms cushion
        assertEquals(1_080L, AmapNavRouteVisuals.resolveDrivingInterpDurationMs(0L, 22.0))
        // Normal 1 Hz GPS / emulator tick -> 1000 + 80 ms cushion
        assertEquals(1_080L, AmapNavRouteVisuals.resolveDrivingInterpDurationMs(1_000L, 22.2))
        // Fast burst clamped to min 720 ms; slow tick clamped to max 1250 ms
        assertEquals(720L, AmapNavRouteVisuals.resolveDrivingInterpDurationMs(300L, 12.0))
        assertEquals(1_250L, AmapNavRouteVisuals.resolveDrivingInterpDurationMs(2_500L, 40.0))
        // Reroute / teleport jump (> 180 m) or invalid distance -> snap (0 ms)
        assertEquals(0L, AmapNavRouteVisuals.resolveDrivingInterpDurationMs(1_000L, 250.0))
        assertEquals(0L, AmapNavRouteVisuals.resolveDrivingInterpDurationMs(1_000L, Double.NaN))
    }
}

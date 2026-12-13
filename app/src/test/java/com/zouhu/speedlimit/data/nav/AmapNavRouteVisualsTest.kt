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
        assertTrue("Lookahead at z=18.2 should be ~80-130m, was $distM", distM in 70.0..140.0)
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
}

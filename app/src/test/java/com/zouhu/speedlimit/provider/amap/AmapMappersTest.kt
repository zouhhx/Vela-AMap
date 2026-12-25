package com.zouhu.speedlimit.provider.amap

import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavManeuver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapMappersTest {
    @Test
    fun `aimless road data never fills current road speedLimit from camera limit`() {
        val road = AmapMappers.buildAimlessRoadData(
            facilities = listOf(
                AmapTrafficFacility(
                    broadcastType = AmapMappers.FACILITY_SPEED_CAMERA,
                    distanceM = 350,
                    limitSpeedKmh = 80,
                    latitude = 31.23,
                    longitude = 121.47,
                ),
            ),
            nowMs = 1_000L,
        )
        assertNull("Road limit must stay null in AimlessMode (3-way separation)", road.speedLimit)
        assertTrue(road.cameraAhead)
        assertEquals(CameraType.SPEED, road.cameraType)
        assertEquals(80, road.cameraSpeedLimit)
        assertEquals(350.0, road.distanceToCameraM, 0.01)
        assertEquals(1, road.cameras.size)
        assertEquals(31.23, road.cameras[0].latitude, 1e-6)
    }

    @Test
    fun `non-speed aimless facility without limit does not trigger cameraAhead`() {
        val road = AmapMappers.buildAimlessRoadData(
            facilities = listOf(
                AmapTrafficFacility(
                    broadcastType = 28,
                    distanceM = 200,
                    limitSpeedKmh = 0,
                    latitude = 31.23,
                    longitude = 121.47,
                ),
            ),
            nowMs = 2_000L,
        )
        assertFalse(road.cameraAhead)
        assertNull(road.cameraSpeedLimit)
        assertNull(road.speedLimit)
    }

    @Test
    fun `aimless elec-camera callback uses SubCameraExtType space without colliding with NaviLimitType 4`() {
        // In onUpdateAimlessModeElecCameraInfo (ELEC_CAMERA), SubCameraExtType 4 with limit=0 is NOT
        // a speed camera (must stay OTHER), whereas 7 is point speed camera and 25/26 are interval endpoints.
        assertEquals(
            CameraType.OTHER,
            AmapMappers.mapAimlessFacilityType(4, 0, AimlessFacilitySource.ELEC_CAMERA),
        )
        assertEquals(
            CameraType.SPEED,
            AmapMappers.mapAimlessFacilityType(
                AmapMappers.ELEC_SUBCAM_SPEED,
                0,
                AimlessFacilitySource.ELEC_CAMERA,
            ),
        )
        assertEquals(
            CameraType.INTERVAL,
            AmapMappers.mapAimlessFacilityType(
                AmapMappers.ELEC_SUBCAM_INTERVAL_START,
                80,
                AimlessFacilitySource.ELEC_CAMERA,
            ),
        )
        assertEquals(
            CameraType.INTERVAL,
            AmapMappers.mapAimlessFacilityType(
                AmapMappers.ELEC_SUBCAM_INTERVAL_END,
                80,
                AimlessFacilitySource.ELEC_CAMERA,
            ),
        )
        // Non-speed SubCameraExtType values observed in real-car logs (13, 14, 17) and violation
        // cameras (2, 5, 10, 15, 18, 19, 20, 30) with limitSpeed=0 stay OTHER.
        for (nonSpeedCode in listOf(2, 5, 10, 13, 14, 15, 17, 18, 19, 20, 30)) {
            assertEquals(
                "SubCameraExtType=$nonSpeedCode with limit=0 must stay OTHER",
                CameraType.OTHER,
                AmapMappers.mapAimlessFacilityType(nonSpeedCode, 0, AimlessFacilitySource.ELEC_CAMERA),
            )
        }

        // Approaching SubCameraExtType 25 populates interval APPROACH while keeping road speedLimit null.
        val intervalStartRoad = AmapMappers.buildAimlessRoadData(
            facilities = listOf(
                AmapTrafficFacility(
                    broadcastType = AmapMappers.ELEC_SUBCAM_INTERVAL_START,
                    distanceM = 420,
                    limitSpeedKmh = 80,
                    latitude = 31.30,
                    longitude = 120.60,
                ),
            ),
            nowMs = 3_000L,
            source = AimlessFacilitySource.ELEC_CAMERA,
        )
        assertNull(intervalStartRoad.speedLimit)
        assertTrue(intervalStartRoad.cameraAhead)
        assertEquals(CameraType.INTERVAL, intervalStartRoad.cameraType)
        assertEquals(com.zouhu.speedlimit.domain.model.IntervalPhase.APPROACH, intervalStartRoad.interval.phase)
        assertEquals(420.0, intervalStartRoad.interval.distanceToStartM, 0.01)
        assertEquals(80, intervalStartRoad.intervalSpeedLimit)
    }

    @Test
    fun `nav camera selector picks nearest speed enforcement camera and ignores non-speed`() {
        val nearest = AmapMappers.selectNearestNavCamera(
            listOf(
                AmapNavCamera(AmapMappers.AMAP_CAM_TRAFFICLIGHT, 120, 0, 31.1, 121.1),
                AmapNavCamera(AmapMappers.AMAP_CAM_FLOWSPEED, 450, 100, 31.2, 121.2),
                AmapNavCamera(AmapMappers.AMAP_CAM_SPEED, 300, 80, 31.3, 121.3),
            ),
        )
        assertEquals(CameraType.SPEED, nearest?.type)
        assertEquals(300, nearest?.distanceM)
        assertEquals(80, nearest?.limit)
    }

    @Test
    fun `amap structured lane arrays map directions and recommended flags cleanly`() {
        val lanes = AmapMappers.mapAmapLanes(
            laneCount = 3,
            backgroundLane = intArrayOf(
                AmapMappers.LANE_LEFT,
                AmapMappers.LANE_AHEAD_LEFT,
                AmapMappers.LANE_AHEAD_RIGHT,
            ),
            frontLane = intArrayOf(
                AmapMappers.LANE_NULL,
                AmapMappers.LANE_AHEAD,
                AmapMappers.LANE_AHEAD,
            ),
        )
        assertEquals(3, lanes.size)
        assertEquals(listOf(LaneDirection.LEFT), lanes[0].directions)
        assertFalse(lanes[0].recommended)
        assertTrue(lanes[0].recommendedDirections.isEmpty())
        assertEquals(listOf(LaneDirection.STRAIGHT, LaneDirection.LEFT), lanes[1].directions)
        assertTrue(lanes[1].recommended)
        assertEquals(listOf(LaneDirection.STRAIGHT), lanes[1].recommendedDirections)
        assertEquals(listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT), lanes[2].directions)
        assertTrue(lanes[2].recommended)
        assertEquals(listOf(LaneDirection.STRAIGHT), lanes[2].recommendedDirections)
    }

    @Test
    fun `amap lane mapper preserves per-branch frontLane directions and falls back safely on mismatch`() {
        val lanes = AmapMappers.mapAmapLanes(
            laneCount = 4,
            backgroundLane = intArrayOf(
                AmapMappers.LANE_LEFT_RIGHT,
                AmapMappers.LANE_AHEAD_LEFT_RIGHT,
                AmapMappers.LANE_AHEAD_RIGHT,
                AmapMappers.LANE_AHEAD_RIGHT,
            ),
            frontLane = intArrayOf(
                AmapMappers.LANE_RIGHT,
                AmapMappers.LANE_LEFT,
                AmapMappers.LANE_AHEAD_RIGHT,
                AmapMappers.LANE_LEFT, // disjoint defensive case
            ),
        )
        assertEquals(4, lanes.size)
        assertEquals(listOf(LaneDirection.RIGHT), lanes[0].recommendedDirections)
        assertEquals(listOf(LaneDirection.LEFT), lanes[1].recommendedDirections)
        assertEquals(listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT), lanes[2].recommendedDirections)
        assertTrue(lanes[3].recommended)
        assertTrue(lanes[3].recommendedDirections.isEmpty())
    }

    @Test
    fun `amap lane mapper ignores reserved or null frontLane values and empty legacy shells`() {
        val lanes = AmapMappers.mapAmapLanes(
            laneCount = 3,
            backgroundLane = intArrayOf(
                AmapMappers.LANE_AHEAD,
                AmapMappers.LANE_RESERVED,
                AmapMappers.LANE_RIGHT,
            ),
            frontLane = intArrayOf(
                AmapMappers.LANE_RESERVED,
                AmapMappers.LANE_NULL,
                AmapMappers.LANE_RIGHT,
            ),
        )
        assertEquals(2, lanes.size)
        assertFalse(lanes[0].recommended)
        assertTrue(lanes[1].recommended)

        // Legacy 3-arg AMapLaneInfo[] shell has laneCount=0 and null arrays.
        assertTrue(AmapMappers.mapAmapLanes(0, null, null).isEmpty())
    }

    @Test
    fun `nav camera selector excludes interval endpoints so they stay on the interval state machine`() {
        val onlyInterval = AmapMappers.selectNearestNavCamera(
            listOf(
                AmapNavCamera(AmapMappers.AMAP_CAM_INTERVAL_START, 150, 80, 31.1, 121.1),
                AmapNavCamera(AmapMappers.AMAP_CAM_INTERVAL_END, 250, 80, 31.2, 121.2),
            ),
        )
        assertNull("Interval endpoints must not leak into point nav.camera", onlyInterval)

        val mixed = AmapMappers.selectNearestNavCamera(
            listOf(
                AmapNavCamera(AmapMappers.AMAP_CAM_INTERVAL_START, 100, 80, 31.1, 121.1),
                AmapNavCamera(AmapMappers.AMAP_CAM_FLOWSPEED, 400, 100, 31.2, 121.2),
            ),
        )
        assertEquals(CameraType.MOBILE, mixed?.type)
        assertEquals(400, mixed?.distanceM)
    }

    @Test
    fun `amap icon types map to velora maneuvers`() {
        assertEquals(NavManeuver.LEFT, AmapMappers.mapIconTypeToManeuver(2))
        assertEquals(NavManeuver.RIGHT, AmapMappers.mapIconTypeToManeuver(3))
        assertEquals(NavManeuver.SLIGHT_LEFT, AmapMappers.mapIconTypeToManeuver(4))
        assertEquals(NavManeuver.SLIGHT_RIGHT, AmapMappers.mapIconTypeToManeuver(5))
        assertEquals(NavManeuver.UTURN, AmapMappers.mapIconTypeToManeuver(8))
        assertEquals(NavManeuver.STRAIGHT, AmapMappers.mapIconTypeToManeuver(9))
        assertEquals(NavManeuver.ROUNDABOUT, AmapMappers.mapIconTypeToManeuver(11))
        assertEquals(NavManeuver.ARRIVE, AmapMappers.mapIconTypeToManeuver(15))
    }
}

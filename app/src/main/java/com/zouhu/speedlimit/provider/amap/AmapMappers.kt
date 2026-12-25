package com.zouhu.speedlimit.provider.amap

import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavLane
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.RoadData

/**
 * Distinguishes the two `AimlessModeListener` callbacks that share
 * `AMapNaviTrafficFacilityInfo` in AMap SDK `11.3.100` but carry different C++ enum spaces in
 * `broadcastType`:
 *  - [TRAFFIC_FACILITY]: `onUpdateTrafficFacility` (`NaviLimitType`, e.g. `4 = 测速摄像`).
 *  - [ELEC_CAMERA]: `onUpdateAimlessModeElecCameraInfo` (`SubCameraExtType`, e.g.
 *    `7 = 限速拍照`, `25 = 区间测速起点`, `26 = 区间测速终点`).
 */
enum class AimlessFacilitySource {
    TRAFFIC_FACILITY,
    ELEC_CAMERA,
}

/**
 * Pure JVM-testable representation of AMap's `AMapNaviTrafficFacilityInfo`
 * delivered during AimlessMode (cruise).
 */
data class AmapTrafficFacility(
    val broadcastType: Int,
    val distanceM: Int,
    val limitSpeedKmh: Int,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Pure JVM-testable representation of AMap's `AMapNaviCameraInfo`
 * delivered during active turn-by-turn navigation.
 */
data class AmapNavCamera(
    val cameraType: Int,
    val distanceM: Int,
    val speedLimitKmh: Int,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Pure mappers from AMap SDK constants/models to Velora's domain models.
 *
 * Keeps zero Android/AMap SDK imports so every camera, lane, and maneuver rule is
 * verified by fast JVM unit tests.
 */
object AmapMappers {
    // Verified via javap on navi-3dmap-location-search 11.3.100:
    // com.amap.api.navi.enums.CameraType
    const val AMAP_CAM_SPEED = 0
    const val AMAP_CAM_SURVEILLANCE = 1
    const val AMAP_CAM_TRAFFICLIGHT = 2
    const val AMAP_CAM_BREAKRULE = 3
    const val AMAP_CAM_BUSWAY = 4
    const val AMAP_CAM_EMERGENCY = 5
    const val AMAP_CAM_BICYCLE = 6
    const val AMAP_CAM_INTERVAL_START = 8
    const val AMAP_CAM_INTERVAL_END = 9
    const val AMAP_CAM_FLOWSPEED = 10
    const val AMAP_CAM_ETC = 11

    // AMapNaviTrafficFacilityInfo broadcastType in onUpdateTrafficFacility (NaviLimitType)
    const val FACILITY_SPEED_CAMERA = 4

    // AMapNaviTrafficFacilityInfo broadcastType in onUpdateAimlessModeElecCameraInfo
    // (SubCameraExtType, verified via libAMapSDK_NAVI_v11_3_100.so NaviCruiseScene 0x1ab3580 &
    // CruiseModuleCameraExt 0x211505c / 0x2115d44):
    //   7 = 单点限速拍照, 25 = 区间测速起点, 26 = 区间测速终点.
    const val ELEC_SUBCAM_SPEED = 7
    const val ELEC_SUBCAM_INTERVAL_START = 25
    const val ELEC_SUBCAM_INTERVAL_END = 26

    // com.amap.api.navi.enums.LaneAction (javap verified 11.3.100)
    const val LANE_NULL = 255
    const val LANE_AHEAD = 0
    const val LANE_LEFT = 1
    const val LANE_AHEAD_LEFT = 2
    const val LANE_RIGHT = 3
    const val LANE_AHEAD_RIGHT = 4
    const val LANE_LU_TURN = 5
    const val LANE_LEFT_RIGHT = 6
    const val LANE_AHEAD_LEFT_RIGHT = 7
    const val LANE_RU_TURN = 8
    const val LANE_AHEAD_LU_TURN = 9
    const val LANE_AHEAD_RU_TURN = 10
    const val LANE_LEFT_LU_TURN = 11
    const val LANE_RIGHT_RU_TURN = 12
    const val LANE_LEFT_IN_AHEAD = 13
    const val LANE_LEFT_IN_LEFT_LU_TURN = 14
    const val LANE_RESERVED = 15
    const val LANE_AHEAD_LEFT_LU_TURN = 16
    const val LANE_RIGHT_RU_TURN_EX = 17
    const val LANE_LEFT_RU_TURN = 18
    const val LANE_AHEAD_RIGHT_RU_TURN = 19
    const val LANE_LEFT_LU_TURN_EX = 20
    const val LANE_BUS = 21
    const val LANE_EMPTY = 22
    const val LANE_VARIABLE = 23
    const val LANE_DEDICATED = 24
    const val LANE_TIDAL = 25

    /**
     * Map AMap AimlessMode `AMapNaviTrafficFacilityInfo` to Velora [CameraType].
     *
     * Separates `onUpdateTrafficFacility` (`NaviLimitType`) from
     * `onUpdateAimlessModeElecCameraInfo` (`SubCameraExtType`) so non-speed sub-camera type `4`
     * with `limitSpeed = 0` never false-triggers as a speed camera, unlabeled/variable speed
     * cameras (`SubCameraExtType = 7`) and interval endpoints (`25` / `26`) are classified
     * accurately, and road warning signs / violation cameras without speed limits stay `OTHER`.
     */
    fun mapAimlessFacilityType(
        broadcastType: Int,
        limitSpeedKmh: Int,
        source: AimlessFacilitySource = AimlessFacilitySource.TRAFFIC_FACILITY,
    ): CameraType = when (source) {
        AimlessFacilitySource.ELEC_CAMERA -> when {
            broadcastType == ELEC_SUBCAM_INTERVAL_START ||
                broadcastType == ELEC_SUBCAM_INTERVAL_END -> CameraType.INTERVAL
            broadcastType == ELEC_SUBCAM_SPEED -> CameraType.SPEED
            limitSpeedKmh > 0 -> CameraType.SPEED
            else -> CameraType.OTHER
        }
        AimlessFacilitySource.TRAFFIC_FACILITY -> when {
            broadcastType == FACILITY_SPEED_CAMERA -> CameraType.SPEED
            limitSpeedKmh > 0 -> CameraType.SPEED
            else -> CameraType.OTHER
        }
    }

    /** Map AMap Navi `CameraType` constant to Velora [CameraType]. */
    fun mapNavCameraType(amapType: Int): CameraType = when (amapType) {
        AMAP_CAM_SPEED -> CameraType.SPEED
        AMAP_CAM_FLOWSPEED -> CameraType.MOBILE
        AMAP_CAM_INTERVAL_START, AMAP_CAM_INTERVAL_END -> CameraType.INTERVAL
        else -> CameraType.OTHER
    }

    /**
     * Build cruise [RoadData] from an AimlessMode facility/camera batch.
     *
     * Strictly upholds Velora's three-way speed-limit separation:
     *  - `speedLimit` (current road limit) is ALWAYS `null` here because AimlessMode
     *    only emits electronic eye / facility limits, never general road limits;
     *  - `cameraSpeedLimit` comes strictly from the selected nearest speed camera itself.
     */
    fun buildAimlessRoadData(
        facilities: List<AmapTrafficFacility>,
        nowMs: Long,
        source: AimlessFacilitySource = AimlessFacilitySource.TRAFFIC_FACILITY,
    ): RoadData {
        val cameras = facilities
            .filter { it.distanceM >= 0 }
            .map { f ->
                val type = mapAimlessFacilityType(f.broadcastType, f.limitSpeedKmh, source)
                CameraInfo(
                    type = type,
                    speedLimit = f.limitSpeedKmh.takeIf { it > 0 },
                    latitude = f.latitude,
                    longitude = f.longitude,
                    distanceM = f.distanceM.toDouble(),
                    rawType = f.broadcastType,
                )
            }
            .sortedBy { it.distanceM }

        val nearestSpeed = cameras.firstOrNull { it.type.isSpeedEnforcement }
        val intervalStart = if (source == AimlessFacilitySource.ELEC_CAMERA) {
            cameras.firstOrNull { it.rawType == ELEC_SUBCAM_INTERVAL_START }
        } else {
            null
        }
        val intervalSnapshot = if (intervalStart != null) {
            IntervalSnapshot(
                phase = IntervalPhase.APPROACH,
                distanceToStartM = intervalStart.distanceM,
            )
        } else {
            IntervalSnapshot()
        }
        return RoadData(
            speedLimit = null,
            cameraSpeedLimit = nearestSpeed?.speedLimit,
            cameras = cameras,
            cameraAhead = nearestSpeed != null,
            cameraType = nearestSpeed?.type ?: CameraType.OTHER,
            distanceToCameraM = nearestSpeed?.distanceM ?: 0.0,
            interval = intervalSnapshot,
            intervalSpeedLimit = intervalStart?.speedLimit,
            timestampMs = nowMs,
            isValid = cameras.isNotEmpty(),
        )
    }

    /**
     * Select the nearest point speed-enforcement camera from AMap Navi `updateCameraInfo`.
     *
     * Interval start/end endpoints (`AMAP_CAM_INTERVAL_START` / `AMAP_CAM_INTERVAL_END`) are
     * excluded here because interval enforcement is managed exclusively by AMap's dedicated
     * `updateIntervalCameraInfo` state machine (`IntervalSnapshot`).
     */
    fun selectNearestNavCamera(cameras: List<AmapNavCamera>): NavCamera? {
        val nearest = cameras
            .filter { it.distanceM >= 0 }
            .map { cam ->
                val mapped = mapNavCameraType(cam.cameraType)
                val effective = if (mapped == CameraType.OTHER && cam.speedLimitKmh > 0) {
                    CameraType.SPEED
                } else {
                    mapped
                }
                NavCamera(
                    type = effective,
                    distanceM = cam.distanceM,
                    limit = cam.speedLimitKmh.takeIf { it > 0 },
                )
            }
            .filter { it.type.isSpeedEnforcement && it.type != CameraType.INTERVAL }
            .minByOrNull { it.distanceM }
        return nearest
    }

    /** Map AMap `com.amap.api.navi.enums.IconType` to Velora [NavManeuver]. */
    fun mapIconTypeToManeuver(iconType: Int): NavManeuver = when (iconType) {
        2, 6, 59, 61, 63, 65 -> NavManeuver.LEFT
        3, 7, 60, 62, 64, 66 -> NavManeuver.RIGHT
        4 -> NavManeuver.SLIGHT_LEFT
        5 -> NavManeuver.SLIGHT_RIGHT
        8, 19 -> NavManeuver.UTURN
        11, 12, 17, 18, 21, 22, 23, 24, 25, 26, 27, 28 -> NavManeuver.ROUNDABOUT
        15 -> NavManeuver.ARRIVE
        else -> NavManeuver.STRAIGHT
    }

    /**
     * Map AMap's structured `AMapLaneInfo` arrays (`laneCount`, `backgroundLane`, `frontLane`)
     * directly to Velora's structured [NavLane] list.
     */
    fun mapAmapLanes(
        laneCount: Int,
        backgroundLane: IntArray?,
        frontLane: IntArray?,
    ): List<NavLane> {
        if (laneCount <= 0 || backgroundLane == null || backgroundLane.isEmpty()) {
            return emptyList()
        }
        val count = minOf(laneCount, backgroundLane.size)
        val result = ArrayList<NavLane>(count)
        for (i in 0 until count) {
            val bg = backgroundLane[i]
            if (bg == LANE_NULL || bg == LANE_EMPTY || bg == LANE_RESERVED) continue
            val fg = frontLane?.getOrNull(i) ?: LANE_NULL
            val dirs = laneActionToDirections(bg)
            if (dirs.isEmpty()) continue
            val recommended = fg >= 0 && fg != LANE_NULL && fg != LANE_EMPTY && fg != LANE_RESERVED
            val recommendedDirections = if (recommended) {
                laneActionToDirections(fg).filter { it in dirs }
            } else {
                emptyList()
            }
            result += NavLane(
                directions = dirs,
                recommended = recommended,
                recommendedDirections = recommendedDirections,
            )
        }
        return result
    }

    fun laneActionToDirections(action: Int): List<LaneDirection> = when (action) {
        LANE_AHEAD, LANE_LEFT_IN_AHEAD -> listOf(LaneDirection.STRAIGHT)
        LANE_LEFT -> listOf(LaneDirection.LEFT)
        LANE_AHEAD_LEFT -> listOf(LaneDirection.STRAIGHT, LaneDirection.LEFT)
        LANE_RIGHT -> listOf(LaneDirection.RIGHT)
        LANE_AHEAD_RIGHT -> listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT)
        LANE_LU_TURN, LANE_RU_TURN -> listOf(LaneDirection.UTURN)
        LANE_LEFT_RIGHT -> listOf(LaneDirection.LEFT, LaneDirection.RIGHT)
        LANE_AHEAD_LEFT_RIGHT -> listOf(LaneDirection.STRAIGHT, LaneDirection.LEFT, LaneDirection.RIGHT)
        LANE_AHEAD_LU_TURN, LANE_AHEAD_RU_TURN -> listOf(LaneDirection.STRAIGHT, LaneDirection.UTURN)
        LANE_LEFT_LU_TURN, LANE_LEFT_IN_LEFT_LU_TURN, LANE_LEFT_LU_TURN_EX, LANE_LEFT_RU_TURN ->
            listOf(LaneDirection.LEFT, LaneDirection.UTURN)
        LANE_RIGHT_RU_TURN, LANE_RIGHT_RU_TURN_EX -> listOf(LaneDirection.RIGHT, LaneDirection.UTURN)
        LANE_AHEAD_LEFT_LU_TURN -> listOf(LaneDirection.STRAIGHT, LaneDirection.LEFT, LaneDirection.UTURN)
        LANE_AHEAD_RIGHT_RU_TURN -> listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT, LaneDirection.UTURN)
        LANE_BUS -> listOf(LaneDirection.BUS)
        LANE_VARIABLE -> listOf(LaneDirection.VARIABLE)
        LANE_TIDAL -> listOf(LaneDirection.TIDAL)
        LANE_DEDICATED -> listOf(LaneDirection.HOV)
        else -> emptyList()
    }
}

package com.zouhu.speedlimit.data.map.baidu

import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.Lane
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.RoadData
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object BaiduMappers {
    fun toRoadData(resp: BaiduResponse, gps: GpsSample, now: Long): RoadData {
        if (resp.status != 0) return RoadData(timestampMs = now, isValid = false)
        val route = resp.result?.routes?.firstOrNull() ?: return RoadData(timestampMs = now, isValid = false)
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(gps.latitude, gps.longitude)
        val cameras = route.camera_list.mapNotNull { c ->
            val (lng, lat) = parsePosOrNull(c.position) ?: return@mapNotNull null
            CameraInfo(
                type = CameraType.fromBaiduCode(c.type),
                speedLimit = c.speed_limit,
                priority = c.priority,
                latitude = lat,
                longitude = lng,
                linkId = c.linkid.toString(),
                offsetM = c.offset.toDouble(),
                distanceM = haversine(gLat, gLng, lat, lng),
                rawType = c.type,
            )
        }
        val speedCams = cameras.filter { it.type.isSpeedEnforcement }
        // One selected camera supplies type, distance and its own limit. Do not pick a
        // second, farther camera just because it happens to carry a speed_limit.
        val nearest = speedCams.minByOrNull { it.distanceM }
        // An interval section has its own enforcement limit. Derive it only from the
        // interval start/end cameras, never from the road or an unrelated speed camera.
        val intervalLimit = cameras
            .filter { (it.rawType == INTERVAL_START_TYPE || it.rawType == INTERVAL_END_TYPE) &&
                (it.speedLimit ?: 0) > 0 }
            .minByOrNull { it.distanceM }
            ?.speedLimit
            ?.takeIf { it > 0 }
        val lanes = selectCruiseLanes(route, gLat, gLng)
        return RoadData(
            roadId = route.route_id,
            dataVersion = route.data_version,
            // This response has no current-link speed limit field. A camera's
            // speed_limit must not be promoted to the road limit.
            speedLimit = null,
            cameraSpeedLimit = nearest?.speedLimit?.takeIf { it > 0 },
            intervalSpeedLimit = intervalLimit,
            cameras = cameras,
            lanes = lanes,
            cameraAhead = nearest != null,
            cameraType = nearest?.type ?: CameraType.OTHER,
            distanceToCameraM = nearest?.distanceM ?: 0.0,
            timestampMs = now,
            isValid = true,
        )
    }

    private fun selectCruiseLanes(route: BaiduRoute, gLat: Double, gLng: Double): List<Lane> {
        val candidates = ArrayList<Pair<Double, List<Lane>>>()
        fun consider(info: BaiduLaneInfo, extraPos: String?, fallbackDistM: Double) {
            if (info.lanes.isEmpty()) return
            val mappedLanes = mapBaiduLanes(info.lanes)
            if (mappedLanes.isEmpty()) return
            val distM = laneInfoDistanceM(info, extraPos, gLat, gLng) ?: fallbackDistM
            if (distM <= LANE_DISPLAY_RANGE_M) {
                candidates.add(distM to mappedLanes)
            }
        }
        route.lane_info.forEach { info -> consider(info, null, 0.0) }
        route.steps.forEach { step ->
            step.guidance?.visual_instructions.orEmpty().forEach { vi ->
                val fallback = if (vi.distance_to_origin > 0) {
                    vi.distance_to_origin.toDouble()
                } else {
                    Double.POSITIVE_INFINITY
                }
                vi.lane_info.forEach { info -> consider(info, vi.position, fallback) }
            }
        }
        return candidates.minByOrNull { it.first }?.second ?: emptyList()
    }

    private fun mapBaiduLanes(rawLanes: List<BaiduLane>): List<Lane> {
        // 百度车道按右→左下发，反转成左→右显示。
        return rawLanes.reversed().mapNotNull { lane ->
            val fromHighlight = lane.direction_highlight
                .map { LaneDirection.fromBaiduCode(it.direction) }
                .filter { it != LaneDirection.EMPTY }
            val mapped = (if (fromHighlight.isNotEmpty()) {
                fromHighlight
            } else {
                lane.direction
                    .map { LaneDirection.fromBaiduCode(it) }
                    .filter { it != LaneDirection.EMPTY }
            })
                .distinct()
                .sortedBy { laneOrder(it) }
            if (mapped.isEmpty()) null else Lane(directions = mapped.toCollection(LinkedHashSet()))
        }
    }

    private fun laneInfoDistanceM(
        info: BaiduLaneInfo,
        extraPos: String?,
        gLat: Double,
        gLng: Double,
    ): Double? {
        val showPos = parsePosOrNull(info.position)
        val hidePos = parsePosOrNull(info.hide_position)
        val guidePos = extraPos?.let { parsePosOrNull(it) }
        val dShow = showPos?.let { (lng, lat) -> haversine(gLat, gLng, lat, lng) }
        val dHide = hidePos?.let { (lng, lat) -> haversine(gLat, gLng, lat, lng) }
        val dGuide = guidePos?.let { (lng, lat) -> haversine(gLat, gLng, lat, lng) }
        return listOfNotNull(dShow, dHide, dGuide).minOrNull()
    }

    private fun laneOrder(d: LaneDirection): Int = when (d) {
        LaneDirection.UTURN -> 0
        LaneDirection.LEFT -> 1
        LaneDirection.SLIGHT_LEFT -> 2
        LaneDirection.STRAIGHT -> 3
        LaneDirection.SLIGHT_RIGHT -> 4
        LaneDirection.RIGHT -> 5
        else -> 6
    }

    private fun parsePosOrNull(s: String): Pair<Double, Double>? {
        if (s.isBlank()) return null
        val p = s.split(",")
        if (p.size != 2) return null
        val lng = p[0].trim().toDoubleOrNull() ?: return null
        val lat = p[1].trim().toDoubleOrNull() ?: return null
        if (lat == 0.0 && lng == 0.0) return null
        return lng to lat
    }

    fun haversine(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

private const val INTERVAL_START_TYPE = 5
private const val INTERVAL_END_TYPE = 9
private const val LANE_DISPLAY_RANGE_M = 500.0
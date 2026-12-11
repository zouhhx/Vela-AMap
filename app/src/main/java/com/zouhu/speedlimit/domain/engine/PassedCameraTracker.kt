package com.zouhu.speedlimit.domain.engine

import com.zouhu.speedlimit.domain.model.CameraInfo
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Conservative local eviction for HTTP-cruise point cameras that the car has already driven past
 * during the 30 s HTTP refresh window.
 *
 * HTTP `api_cruise` refreshes at most once every 30 s while moving; without local eviction, a
 * passed speed camera keeps reporting an increasing straight-line haversine distance (< 800 m)
 * behind the vehicle. Two conservative rules prevent false eviction on curves, cloverleaf ramps,
 * elevated roads, or stationary GPS jitter:
 *
 *  - Interval start (`rawType == 5`) and end (`rawType == 9`) cameras are NEVER evicted here;
 *    they belong to [IntervalTracker].
 *  - Stationary / creeping samples (`!hasSpeed || speedMps < 1.5`) never evict anything.
 *  - **Path A (closest-approach pass-through)**: the car closed to within `50 m` of the camera
 *    and has since receded by at least `25 m`, with the camera no longer ahead (`>= 95°` off
 *    heading when bearing is available).
 *  - **Path B (rear-hemisphere receding)**: when moving (`>= 2.5 m/s`) with valid bearing, the
 *    camera sits firmly in the rear cone (`>= 125°` off heading), was observed within `120 m`,
 *    and recedes for at least 2 consecutive moving ticks to `>= minDistance + 20 m`.
 */
internal class PassedCameraTracker {
    private data class Observation(
        var minDistanceM: Double,
        var lastDistanceM: Double,
        var behindTicks: Int = 0,
        var evicted: Boolean = false,
    )

    private val observations = HashMap<String, Observation>()

    fun reset() {
        observations.clear()
    }

    /**
     * Prune entries that are no longer returned by the latest HTTP refresh while preserving
     * sticky evictions for cameras that the server briefly still includes right after pass-by.
     */
    fun onRefresh(cameras: List<CameraInfo>) {
        if (observations.isEmpty()) return
        val present = cameras.mapTo(HashSet(cameras.size)) { cameraKey(it) }
        observations.keys.retainAll(present)
    }

    /**
     * Update per-camera observations with the latest GCJ-02 car position and return only cameras
     * that have NOT been conservatively evicted as already passed.
     */
    fun filterActive(
        cameras: List<CameraInfo>,
        carLatGcj02: Double,
        carLngGcj02: Double,
        speedMps: Double,
        hasSpeed: Boolean,
        bearingDeg: Double,
        hasBearing: Boolean,
    ): List<CameraInfo> {
        if (cameras.isEmpty()) return cameras
        val moving = hasSpeed && speedMps >= MIN_MOVING_SPEED_MPS
        return cameras.filter { cam ->
            if (!isEvictable(cam)) return@filter true
            val key = cameraKey(cam)
            val dist = cam.distanceM.coerceAtLeast(0.0)
            val obs = observations.getOrPut(key) {
                Observation(minDistanceM = dist, lastDistanceM = dist)
            }
            if (obs.evicted) return@filter false

            val prevDist = obs.lastDistanceM
            if (dist < obs.minDistanceM) {
                obs.minDistanceM = dist
            }
            obs.lastDistanceM = dist

            if (!moving) {
                obs.behindTicks = 0
                return@filter true
            }

            val angleDiff = if (hasBearing) {
                val bearingToCam = bearingDeg(carLatGcj02, carLngGcj02, cam.latitude, cam.longitude)
                angleDiffDeg(bearingDeg, bearingToCam)
            } else {
                null
            }

            // Path A: passed close by and now clearly receding (and not dead-ahead).
            val passedCloseBy = obs.minDistanceM <= PASS_CLOSE_RADIUS_M &&
                dist >= obs.minDistanceM + PASS_RECEDE_DELTA_M &&
                (angleDiff == null || angleDiff >= PASS_CLOSE_MIN_ANGLE_DEG)

            // Path B: clearly in rear cone and receding across >= 2 consecutive moving ticks.
            val recedingInRearCone = angleDiff != null &&
                speedMps >= REAR_CONE_MIN_SPEED_MPS &&
                angleDiff >= REAR_CONE_MIN_ANGLE_DEG &&
                dist > prevDist + REAR_CONE_MIN_STEP_M
            if (recedingInRearCone) {
                obs.behindTicks += 1
            } else {
                obs.behindTicks = 0
            }
            val passedRearCone = obs.behindTicks >= REAR_CONE_CONFIRM_TICKS &&
                obs.minDistanceM <= REAR_CONE_MAX_MIN_DIST_M &&
                dist >= obs.minDistanceM + REAR_CONE_RECEDE_DELTA_M

            if (passedCloseBy || passedRearCone) {
                obs.evicted = true
                return@filter false
            }
            true
        }
    }

    private fun isEvictable(cam: CameraInfo): Boolean {
        if (cam.rawType == INTERVAL_START_RAW || cam.rawType == INTERVAL_END_RAW) return false
        if (cam.latitude == 0.0 && cam.longitude == 0.0) return false
        return cam.type.isSpeedEnforcement
    }

    companion object {
        private const val INTERVAL_START_RAW = 5
        private const val INTERVAL_END_RAW = 9

        private const val MIN_MOVING_SPEED_MPS = 1.5
        private const val PASS_CLOSE_RADIUS_M = 50.0
        private const val PASS_RECEDE_DELTA_M = 25.0
        private const val PASS_CLOSE_MIN_ANGLE_DEG = 95.0

        private const val REAR_CONE_MIN_SPEED_MPS = 2.5
        private const val REAR_CONE_MIN_ANGLE_DEG = 125.0
        private const val REAR_CONE_MIN_STEP_M = 2.0
        private const val REAR_CONE_CONFIRM_TICKS = 2
        private const val REAR_CONE_MAX_MIN_DIST_M = 120.0
        private const val REAR_CONE_RECEDE_DELTA_M = 20.0

        internal fun cameraKey(cam: CameraInfo): String =
            "${cam.rawType}|${cam.linkId.orEmpty()}|${cam.offsetM.toInt()}|" +
                "${(cam.latitude * 1e5).toInt()}|${(cam.longitude * 1e5).toInt()}"

        internal fun bearingDeg(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val phi1 = Math.toRadians(lat1)
            val phi2 = Math.toRadians(lat2)
            val dLambda = Math.toRadians(lng2 - lng1)
            val y = sin(dLambda) * cos(phi2)
            val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
            return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        }

        internal fun angleDiffDeg(a: Double, b: Double): Double =
            abs(((a - b) % 360.0 + 540.0) % 360.0 - 180.0)
    }
}

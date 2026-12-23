package com.zouhu.speedlimit.domain.engine

import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.domain.model.OverSpeedState
import kotlin.math.roundToInt

/**
 * Enforcement data supplied by [com.zouhu.speedlimit.provider.amap.AmapCruiseProvider] (cruise)
 * or [com.zouhu.speedlimit.data.nav.AmapNavSource.navInterval] (navigation-native interval
 * speed enforcement via `updateIntervalCameraInfo`).
 *
 * Kept separate from home-screen `roadUsable` gating so navigation HUD can reuse the exact
 * same 800 m camera and interval pipelines without re-enabling home cruise overlays.
 */
data class CruiseEnforcementSnapshot(
    val roadSpeedLimit: Int? = null,
    val cameraAhead: Boolean = false,
    val cameraType: CameraType = CameraType.OTHER,
    val cameraDistanceM: Double = 0.0,
    val cameraSpeedLimit: Int? = null,
    val interval: IntervalSnapshot = IntervalSnapshot(),
    val intervalSpeedLimit: Int? = null,
    val intervalAvgVisible: Boolean = false,
)

enum class NavAlertKind {
    POINT_CAMERA,
    INTERVAL_APPROACH,
    INTERVAL_INSIDE,
}

/** Content for the embedded alert strip inside the top unified navigation card. */
data class NavAlertBanner(
    val kind: NavAlertKind,
    val cameraType: CameraType,
    val label: String,
    /** Camera's own limit or interval section's own limit; never filled from road limit. */
    val limit: Int?,
    val distanceText: String,
)

/** Resolved navigation enforcement & overspeed visual state, shared with home rules. */
data class NavAlertState(
    /** Current road speed limit only (AMapNaviDriveListener.onUpdateNaviSpeedLimitSection). */
    val displayRoadLimit: Int? = null,
    /** Top unified card embedded alert row; null when no active camera/interval alert. */
    val banner: NavAlertBanner? = null,
    /** Real-time speed card overspeed state (aligned with [OverspeedDetector]). */
    val speedOverState: OverSpeedState = OverSpeedState.NORMAL,
    /** True only when INSIDE an interval section with positive AMap native average speed (`D-10`). */
    val intervalAvgVisible: Boolean = false,
    val intervalAvgKmh: Int = 0,
    val intervalAvgState: OverSpeedState = OverSpeedState.NORMAL,
    /** Drives the full-screen severe overspeed four-edge red glow pulse. */
    val severeAlertActive: Boolean = false,
)

/**
 * Pure navigation alert & overspeed resolver.
 *
 * Upholds `DECISIONS_AND_BOUNDARIES.md §2.7` (strict three-way separation of road limit,
 * point camera limit, and interval limit) while aligning overspeed thresholds and visual/audio
 * severity identically with the home cruise screen.
 */
object NavAlertResolver {
    const val CAMERA_ALERT_RANGE_M = 800.0
    const val INTERVAL_END_APPROACH_M = 500.0

    fun resolve(
        nav: NavUiState,
        cruise: CruiseEnforcementSnapshot,
        thresholdPct: Int,
    ): NavAlertState {
        // Road limit comes only from real current-road sources (AMapNaviDriveListener
        // onUpdateNaviSpeedLimitSection), never promoted from a point or interval camera limit.
        val displayRoadLimit = cruise.roadSpeedLimit?.takeIf { it > 0 }
            ?: nav.speedLimit?.takeIf { it > 0 }
        if (nav.arrived) {
            return NavAlertState(displayRoadLimit = displayRoadLimit)
        }

        val intervalPhase = cruise.interval.phase
        val inside = intervalPhase == IntervalPhase.INSIDE
        val approachingInterval = intervalPhase == IntervalPhase.APPROACH &&
            cruise.interval.distanceToStartM <= CAMERA_ALERT_RANGE_M
        val intervalLimit = if (intervalPhase != IntervalPhase.NONE) {
            cruise.intervalSpeedLimit?.takeIf { it > 0 }
        } else {
            null
        }

        val cruisePointNear = cruise.cameraAhead &&
            cruise.cameraType.isSpeedEnforcement &&
            cruise.cameraDistanceM <= CAMERA_ALERT_RANGE_M
        val navCamera = nav.camera
        // Interval endpoints belong strictly to the IntervalSnapshot state machine, never to
        // point-camera alerting (which would otherwise allow SEVERE red glow outside an interval).
        val navPointNear = !cruisePointNear &&
            navCamera != null &&
            navCamera.type.isSpeedEnforcement &&
            navCamera.type != CameraType.INTERVAL &&
            navCamera.distanceM.toDouble() <= CAMERA_ALERT_RANGE_M

        val pointType = when {
            cruisePointNear -> cruise.cameraType
            navPointNear -> navCamera!!.type
            else -> CameraType.OTHER
        }
        val pointDistM = when {
            cruisePointNear -> cruise.cameraDistanceM
            navPointNear -> navCamera!!.distanceM.toDouble()
            else -> 0.0
        }
        val pointLimit = when {
            cruisePointNear -> cruise.cameraSpeedLimit?.takeIf { it > 0 }
            navPointNear -> navCamera!!.limit?.takeIf { it > 0 }
            else -> null
        }

        val preferIntervalApproach = approachingInterval &&
            (!cruisePointNear || cruise.cameraType == CameraType.INTERVAL)

        val banner = when {
            inside -> {
                val hasLength = cruise.interval.lengthM > 1.0
                val remainingM = cruise.interval.remainingM.coerceAtLeast(0.0)
                val label = if (hasLength && remainingM <= INTERVAL_END_APPROACH_M) {
                    "区间测速结束"
                } else {
                    "区间测速"
                }
                val distText = if (hasLength) DistanceFormat.format(remainingM) else ""
                NavAlertBanner(
                    kind = NavAlertKind.INTERVAL_INSIDE,
                    cameraType = CameraType.INTERVAL,
                    label = label,
                    limit = intervalLimit,
                    distanceText = distText,
                )
            }
            preferIntervalApproach -> NavAlertBanner(
                kind = NavAlertKind.INTERVAL_APPROACH,
                cameraType = CameraType.INTERVAL,
                label = "进入区间测速",
                limit = intervalLimit,
                distanceText = DistanceFormat.format(cruise.interval.distanceToStartM),
            )
            cruisePointNear || navPointNear -> NavAlertBanner(
                kind = NavAlertKind.POINT_CAMERA,
                cameraType = pointType,
                label = pointCameraLabel(pointType),
                limit = pointLimit,
                distanceText = DistanceFormat.format(pointDistM),
            )
            else -> null
        }

        val hasSpeedEnforcement = inside || approachingInterval || cruisePointNear || navPointNear
        // Clear separation of prompt vs alert: road speed limit is informational only and never
        // drives overspeed coloring/flashing/beep. Alerting relies strictly on the active camera
        // or interval section's own limit; when absent, no red/flash/beep is triggered.
        val enforcementLimit = when {
            inside -> intervalLimit
            preferIntervalApproach -> intervalLimit
            cruisePointNear || navPointNear -> pointLimit
            else -> null
        }
        val speedOverState = if (!hasSpeedEnforcement) {
            OverSpeedState.NORMAL
        } else {
            OverspeedDetector.classify(
                speedKmh = nav.speedKmh.toDouble(),
                limit = enforcementLimit,
                cameraAhead = true,
                intervalPhase = intervalPhase,
                thresholdPct = thresholdPct,
            )
        }

        val intervalAvgVisible = inside && cruise.intervalAvgVisible
        val intervalAvgKmh = cruise.interval.avgKmh.roundToInt()
        val intervalAvgState = if (intervalAvgVisible) {
            IntervalEngine.averageState(
                avgKmh = cruise.interval.avgKmh,
                limit = intervalLimit,
                thresholdPct = thresholdPct,
            )
        } else {
            OverSpeedState.NORMAL
        }
        val severeAlertActive = speedOverState == OverSpeedState.SEVERE ||
            (intervalAvgVisible && intervalAvgState == OverSpeedState.SEVERE)

        return NavAlertState(
            displayRoadLimit = displayRoadLimit,
            banner = banner,
            speedOverState = speedOverState,
            intervalAvgVisible = intervalAvgVisible,
            intervalAvgKmh = intervalAvgKmh,
            intervalAvgState = intervalAvgState,
            severeAlertActive = severeAlertActive,
        )
    }

    private fun pointCameraLabel(type: CameraType): String = when (type) {
        CameraType.SPEED -> "测速拍照"
        CameraType.MOBILE -> "移动测速"
        CameraType.INTERVAL -> "区间测速"
        CameraType.OTHER -> "电子眼"
    }
}

package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers

/** Result of evaluating a browse/cruise camera follow transition (CE-025). */
internal sealed class BrowseCameraAction {
    /** Do not change camera center (e.g. detached, gesturing, animating, or inside stationary deadband). */
    data object None : BrowseCameraAction()

    /** Follow the live display marker point directly on each VSync frame (zero deadband). */
    data object Follow : BrowseCameraAction()

    /** Smoothly decay a residual camera-to-marker offset over [BrowseMapCameraFollower.CONVERGE_DURATION_MS]. */
    data object Converge : BrowseCameraAction()

    /** Snap camera center immediately to [target] (first fix, teleport > 200 m, or reduced motion). */
    data class Snap(val target: BrowseMarkerPoint) : BrowseCameraAction()
}

/**
 * Pure display-layer browse/cruise camera follower (`!navActive && !preview && !fitRoute`) (CE-025).
 *
 * Keeps the background map moving in lockstep with [BrowseCarMarkerSmoother] inside the same
 * VSync frame so the map never lags behind and periodically hard-recenters by 20 m:
 *  - Zero deadband while moving (`isMoving`) or under good outdoor GNSS (`0 < accuracyM <= 25 m`);
 *  - Preserves stationary indoor jitter deadband (`max(20 m, 0.8 * accuracyM)`) only when
 *    stationary with poor/unknown accuracy;
 *  - Smoothly decays residual offsets (leaving deadband, pinch-zoom settle, coarse-to-good fix,
 *    or post-recenter/collapse handoff) over 420 ms via cubic ease-out added on top of the live
 *    moving marker coordinate, without ever misclassifying high-speed frame drops as lag;
 *  - Strictly arbitrates expanded-map user gestures (single-finger pan detaches, two-finger
 *    pinch/rotate pauses and preserves zoom/bearing, explicit recenter/collapse/exit-nav reattaches)
 *    and yields during explicit camera animations;
 *  - Display-only: coordinates MUST NEVER feed speed, limit, camera, interval, or route logic.
 */
internal class BrowseMapCameraFollower {
    private var detached: Boolean = false
    private var userGestureActive: Boolean = false
    private var userGestureSettling: Boolean = false
    private var externalAnimActive: Boolean = false
    private var followEnabled: Boolean = false
    private var holdingInDeadband: Boolean = false
    private var stationaryAnchor: BrowseMarkerPoint? = null
    private var lastAppliedCenter: BrowseMarkerPoint? = null

    private var converging: Boolean = false
    private var convergeStartOffsetLat: Double = 0.0
    private var convergeStartOffsetLng: Double = 0.0
    private var convergeStartMs: Long = 0L

    val isDetached: Boolean get() = detached
    val isUserGestureActive: Boolean get() = userGestureActive
    val isWaitingForGestureSettle: Boolean get() = userGestureSettling
    val isExternalAnimationActive: Boolean get() = externalAnimActive
    val isConverging: Boolean get() = converging
    val isHoldingInDeadband: Boolean get() = holdingInDeadband
    val currentCenter: BrowseMarkerPoint? get() = lastAppliedCenter

    /** True when the follower is allowed to move the camera on display frames. */
    val canDriveCamera: Boolean
        get() = followEnabled &&
            !detached &&
            !userGestureActive &&
            !userGestureSettling &&
            !externalAnimActive &&
            !holdingInDeadband

    /** Records an initial/known camera center (e.g. first-fix camera park) with zero offset. */
    fun syncCameraCenter(center: BrowseMarkerPoint?) {
        if (center != null && isValidPoint(center)) {
            lastAppliedCenter = center
            stationaryAnchor = center
        }
        clearConvergence()
        holdingInDeadband = false
    }

    /** Called on expanded browse map `ACTION_DOWN` / `ACTION_POINTER_DOWN`. */
    fun onUserTouchDown() {
        userGestureActive = true
        userGestureSettling = false
        clearConvergence()
    }

    /** Called when single-finger pan exceeds touch slop on expanded browse map. */
    fun onUserPanDetected() {
        detached = true
        userGestureSettling = false
        clearConvergence()
    }

    /** Called on expanded browse map `ACTION_UP` / `ACTION_CANCEL`. */
    fun onUserTouchUp(
        waitForSettle: Boolean,
        actualCamera: BrowseMarkerPoint?,
        markerPos: BrowseMarkerPoint?,
        nowMs: Long,
        allowSmooth: Boolean,
    ): BrowseCameraAction {
        userGestureActive = false
        if (detached || externalAnimActive || !followEnabled) {
            userGestureSettling = false
            return BrowseCameraAction.None
        }
        if (waitForSettle) {
            userGestureSettling = true
            return BrowseCameraAction.None
        }
        userGestureSettling = false
        return resumeFromCamera(actualCamera, markerPos, nowMs, allowSmooth)
    }

    /** Called when AMap camera finishes settling after a non-pan gesture (e.g. pinch zoom/rotate). */
    fun onUserGestureSettled(
        actualCamera: BrowseMarkerPoint?,
        markerPos: BrowseMarkerPoint?,
        nowMs: Long,
        allowSmooth: Boolean,
    ): BrowseCameraAction {
        if (!userGestureSettling) return BrowseCameraAction.None
        userGestureSettling = false
        if (detached || userGestureActive || externalAnimActive || !followEnabled) {
            return BrowseCameraAction.None
        }
        return resumeFromCamera(actualCamera, markerPos, nowMs, allowSmooth)
    }

    /** Suspends browse following while an explicit camera animation (recenter/collapse/exit-nav) runs. */
    fun onExternalAnimationStarted(reattachFollow: Boolean = true) {
        externalAnimActive = true
        userGestureActive = false
        userGestureSettling = false
        clearConvergence()
        holdingInDeadband = false
        if (reattachFollow) {
            detached = false
        }
    }

    /** Resumes browse following once an explicit camera animation completes or cancels. */
    fun onExternalAnimationFinished(
        actualCamera: BrowseMarkerPoint?,
        markerPos: BrowseMarkerPoint?,
        nowMs: Long,
        allowSmooth: Boolean,
    ): BrowseCameraAction {
        externalAnimActive = false
        if (actualCamera != null && isValidPoint(actualCamera)) {
            lastAppliedCenter = actualCamera
            stationaryAnchor = actualCamera
        }
        if (detached || userGestureActive || userGestureSettling || !followEnabled) {
            return BrowseCameraAction.None
        }
        return resumeFromCamera(actualCamera, markerPos, nowMs, allowSmooth)
    }

    /** Explicitly re-enables browse following (e.g. collapsing to home without restore animation). */
    fun reattach(
        actualCamera: BrowseMarkerPoint?,
        markerPos: BrowseMarkerPoint?,
        nowMs: Long,
        allowSmooth: Boolean,
    ): BrowseCameraAction {
        detached = false
        userGestureActive = false
        userGestureSettling = false
        holdingInDeadband = false
        if (externalAnimActive || !followEnabled) {
            return BrowseCameraAction.None
        }
        return resumeFromCamera(actualCamera, markerPos, nowMs, allowSmooth)
    }

    /**
     * Evaluates a new GPS sample (and current display marker coordinate) in browse/cruise mode.
     * Never inspects per-frame displacement deltas so high-speed frame drops cannot trigger lag.
     */
    fun onSample(
        rawTarget: BrowseMarkerPoint,
        markerPos: BrowseMarkerPoint,
        actualCamera: BrowseMarkerPoint?,
        follow: Boolean,
        isMoving: Boolean,
        accuracyM: Float,
        nowMs: Long,
        allowSmooth: Boolean,
    ): BrowseCameraAction {
        if (!isValidPoint(rawTarget) || !isValidPoint(markerPos)) {
            return BrowseCameraAction.None
        }
        val wasFollow = followEnabled
        followEnabled = follow
        if (!follow) {
            clearConvergence()
            return BrowseCameraAction.None
        }
        if (detached || userGestureActive || userGestureSettling || externalAnimActive) {
            return BrowseCameraAction.None
        }

        val useDeadband = shouldUseStationaryDeadband(isMoving = isMoving, accuracyM = accuracyM)
        if (useDeadband) {
            val anchor = stationaryAnchor ?: actualCamera?.takeIf(::isValidPoint) ?: lastAppliedCenter
            if (anchor == null) {
                stationaryAnchor = rawTarget
                lastAppliedCenter = markerPos
                holdingInDeadband = false
                clearConvergence()
                return BrowseCameraAction.Snap(markerPos)
            }
            val movedM = BaiduMappers.haversine(anchor.lat, anchor.lng, rawTarget.lat, rawTarget.lng)
            val deadbandM = stationaryDeadbandM(accuracyM)
            if (movedM.isFinite() && movedM < deadbandM) {
                if (converging) {
                    return BrowseCameraAction.Converge
                }
                holdingInDeadband = true
                return BrowseCameraAction.None
            }
            val fromCam = actualCamera?.takeIf(::isValidPoint) ?: lastAppliedCenter ?: anchor
            stationaryAnchor = rawTarget
            holdingInDeadband = false
            return startConvergeOrSnap(fromCam, markerPos, nowMs, allowSmooth)
        }

        // Moving or good outdoor GNSS: zero deadband.
        stationaryAnchor = rawTarget
        val needResume = holdingInDeadband || !wasFollow || lastAppliedCenter == null
        holdingInDeadband = false
        if (needResume) {
            val fromCam = actualCamera?.takeIf(::isValidPoint) ?: lastAppliedCenter
            if (fromCam == null) {
                lastAppliedCenter = markerPos
                clearConvergence()
                return BrowseCameraAction.Snap(markerPos)
            }
            return startConvergeOrSnap(fromCam, markerPos, nowMs, allowSmooth)
        }

        // Guard against teleports while a residual convergence was still running.
        if (converging) {
            val prev = lastAppliedCenter
            if (prev != null) {
                val jumpM = BaiduMappers.haversine(prev.lat, prev.lng, markerPos.lat, markerPos.lng)
                if (!jumpM.isFinite() || jumpM > MAX_CONVERGE_DISTANCE_M || !allowSmooth) {
                    clearConvergence()
                    lastAppliedCenter = markerPos
                    return BrowseCameraAction.Snap(markerPos)
                }
            }
            return BrowseCameraAction.Converge
        }

        if (!allowSmooth) {
            lastAppliedCenter = markerPos
            return BrowseCameraAction.Snap(markerPos)
        }
        return BrowseCameraAction.Follow
    }

    /**
     * Evaluates the display-layer camera center for the current VSync frame given [markerPos].
     * Returns `null` when the follower should not touch the camera.
     */
    fun sampleAt(nowMs: Long, markerPos: BrowseMarkerPoint): BrowseMarkerPoint? {
        if (!canDriveCamera || !isValidPoint(markerPos)) {
            return null
        }
        if (!converging) {
            lastAppliedCenter = markerPos
            return markerPos
        }
        val elapsedMs = (nowMs - convergeStartMs).coerceAtLeast(0L)
        val fraction = (elapsedMs.toDouble() / CONVERGE_DURATION_MS.toDouble()).coerceIn(0.0, 1.0)
        val inv = 1.0 - fraction
        val remainingFactor = inv * inv * inv
        val next = BrowseMarkerPoint(
            lat = markerPos.lat + convergeStartOffsetLat * remainingFactor,
            lng = markerPos.lng + convergeStartOffsetLng * remainingFactor,
        )
        lastAppliedCenter = next
        if (fraction >= 1.0) {
            clearConvergence()
        }
        return next
    }

    /** Clears transient animation/gesture state on pause/background while preserving [detached]. */
    fun onPaused() {
        userGestureActive = false
        userGestureSettling = false
        externalAnimActive = false
        holdingInDeadband = false
        lastAppliedCenter = null
        stationaryAnchor = null
        clearConvergence()
    }

    /** Full reset on navigation entry, preview mode, or map destruction. */
    fun reset() {
        detached = false
        followEnabled = false
        onPaused()
    }

    private fun resumeFromCamera(
        actualCamera: BrowseMarkerPoint?,
        markerPos: BrowseMarkerPoint?,
        nowMs: Long,
        allowSmooth: Boolean,
    ): BrowseCameraAction {
        if (markerPos == null || !isValidPoint(markerPos)) {
            clearConvergence()
            return BrowseCameraAction.None
        }
        holdingInDeadband = false
        val fromCam = actualCamera?.takeIf(::isValidPoint) ?: lastAppliedCenter
        if (fromCam == null) {
            lastAppliedCenter = markerPos
            stationaryAnchor = markerPos
            clearConvergence()
            return BrowseCameraAction.Snap(markerPos)
        }
        stationaryAnchor = markerPos
        return startConvergeOrSnap(fromCam, markerPos, nowMs, allowSmooth)
    }

    private fun startConvergeOrSnap(
        fromCam: BrowseMarkerPoint,
        markerPos: BrowseMarkerPoint,
        nowMs: Long,
        allowSmooth: Boolean,
    ): BrowseCameraAction {
        val distM = BaiduMappers.haversine(fromCam.lat, fromCam.lng, markerPos.lat, markerPos.lng)
        if (!distM.isFinite() || distM < CONVERGE_EPS_M) {
            clearConvergence()
            lastAppliedCenter = markerPos
            return BrowseCameraAction.Follow
        }
        if (!allowSmooth || distM > MAX_CONVERGE_DISTANCE_M) {
            clearConvergence()
            lastAppliedCenter = markerPos
            return BrowseCameraAction.Snap(markerPos)
        }
        convergeStartOffsetLat = fromCam.lat - markerPos.lat
        convergeStartOffsetLng = fromCam.lng - markerPos.lng
        convergeStartMs = nowMs
        converging = true
        lastAppliedCenter = fromCam
        return BrowseCameraAction.Converge
    }

    private fun clearConvergence() {
        converging = false
        convergeStartOffsetLat = 0.0
        convergeStartOffsetLng = 0.0
        convergeStartMs = 0L
    }

    companion object {
        const val GOOD_OUTDOOR_ACCURACY_M = 25f
        const val STATIONARY_DEADBAND_MIN_M = 20.0
        const val STATIONARY_ACCURACY_FACTOR = 0.8
        const val CONVERGE_DURATION_MS = 420L
        const val CONVERGE_EPS_M = 0.3
        const val MAX_CONVERGE_DISTANCE_M = 200.0
        const val MOVING_SPEED_THRESHOLD_KMH = 3

        internal fun shouldUseStationaryDeadband(isMoving: Boolean, accuracyM: Float): Boolean {
            if (isMoving) return false
            if (accuracyM.isFinite() && accuracyM > 0f && accuracyM <= GOOD_OUTDOOR_ACCURACY_M) {
                return false
            }
            return true
        }

        internal fun stationaryDeadbandM(accuracyM: Float): Double {
            val acc = if (accuracyM.isFinite() && accuracyM > 0f) accuracyM.toDouble() else 0.0
            return maxOf(STATIONARY_DEADBAND_MIN_M, acc * STATIONARY_ACCURACY_FACTOR)
        }

        private fun isValidPoint(pt: BrowseMarkerPoint): Boolean =
            pt.lat.isFinite() && pt.lng.isFinite() && pt.lat in -90.0..90.0 && pt.lng in -180.0..180.0
    }
}

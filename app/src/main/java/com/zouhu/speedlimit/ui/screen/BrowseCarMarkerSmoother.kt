package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers

/** Display-only GCJ-02 coordinate produced by [BrowseCarMarkerSmoother] for the browse blue dot. */
internal data class BrowseMarkerPoint(
    val lat: Double,
    val lng: Double,
)

/**
 * Pure display-layer linear interpolator for the cruise/browse blue car dot (`!navActive`) (CE-019).
 *
 * Smooths 1–2 s GPS cadence jumps on both home mini-map and expanded browse map while obeying strict
 * safety and power boundaries:
 *  - Only animates steps within `0.8..200 m` arriving within `<= 5 s` of the previous sample;
 *  - Adapts glide duration to the measured GPS cadence (`350..1500 ms`);
 *  - Snaps immediately on micro-jitter (`< 0.8 m`), teleports (`> 200 m`), background resume
 *    (`> 5 s` gap), reduced-motion accessibility mode, or mode transitions (`navActive` / `preview`);
 *  - Display-only: interpolated coordinates MUST NEVER feed speed, limit, camera, or route logic.
 */
internal class BrowseCarMarkerSmoother {
    private var displayed: BrowseMarkerPoint? = null
    private var from: BrowseMarkerPoint? = null
    private var to: BrowseMarkerPoint? = null
    private var startMs: Long = 0L
    private var durationMs: Long = 0L
    private var lastSampleMs: Long = 0L
    private var animating: Boolean = false

    val isAnimating: Boolean get() = animating
    val current: BrowseMarkerPoint? get() = displayed

    /**
     * Submits a new GCJ-02 display target observed at monotonic [nowMs].
     * Returns `true` when smooth interpolation is active (caller should run a frame loop),
     * or `false` when the marker snapped directly to the target.
     */
    fun submit(
        lat: Double,
        lng: Double,
        nowMs: Long,
        allowSmooth: Boolean,
    ): Boolean {
        if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            return false
        }
        val target = BrowseMarkerPoint(lat = lat, lng = lng)
        val cur = if (animating) sampleAt(nowMs) else displayed
        val prevSampleMs = lastSampleMs
        val gapMs = if (prevSampleMs > 0L) (nowMs - prevSampleMs).coerceAtLeast(0L) else -1L
        lastSampleMs = nowMs

        if (cur == null || !allowSmooth || gapMs < 0L || gapMs > MAX_SAMPLE_GAP_MS) {
            snapInternal(target)
            return false
        }

        val distM = BaiduMappers.haversine(cur.lat, cur.lng, target.lat, target.lng)
        if (!distM.isFinite() || distM < MIN_SMOOTH_DISTANCE_M || distM > MAX_SMOOTH_DISTANCE_M) {
            snapInternal(target)
            return false
        }

        val dur = resolveDurationMs(gapMs)
        from = cur
        to = target
        startMs = nowMs
        durationMs = dur
        animating = true
        displayed = cur
        return true
    }

    /** Evaluates the current display coordinate at monotonic [nowMs]. */
    fun sampleAt(nowMs: Long): BrowseMarkerPoint? {
        val startPt = from
        val endPt = to
        if (!animating || startPt == null || endPt == null || durationMs <= 0L) {
            return displayed
        }
        val elapsedMs = (nowMs - startMs).coerceAtLeast(0L)
        val fraction = (elapsedMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0)
        val next = BrowseMarkerPoint(
            lat = startPt.lat + (endPt.lat - startPt.lat) * fraction,
            lng = startPt.lng + (endPt.lng - startPt.lng) * fraction,
        )
        displayed = next
        if (fraction >= 1.0) {
            animating = false
            from = endPt
        }
        return next
    }

    fun reset() {
        displayed = null
        from = null
        to = null
        startMs = 0L
        durationMs = 0L
        lastSampleMs = 0L
        animating = false
    }

    private fun snapInternal(target: BrowseMarkerPoint) {
        displayed = target
        from = target
        to = target
        startMs = 0L
        durationMs = 0L
        animating = false
    }

    companion object {
        const val MIN_SMOOTH_DISTANCE_M = 0.8
        const val MAX_SMOOTH_DISTANCE_M = 200.0
        const val MAX_SAMPLE_GAP_MS = 5_000L
        const val MIN_DURATION_MS = 350L
        const val MAX_DURATION_MS = 1_500L
        const val DEFAULT_DURATION_MS = 1_000L
        private const val DURATION_CUSHION_MS = 60L

        internal fun resolveDurationMs(gapMs: Long): Long {
            if (gapMs <= 0L) return DEFAULT_DURATION_MS
            return (gapMs + DURATION_CUSHION_MS).coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        }
    }
}

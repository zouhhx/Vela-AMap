package com.zouhu.speedlimit.data.nav

/**
 * Pure configuration and camera-state decision rules for navigation camera height (zoom).
 *
 * Baidu Navi SDK 9.0.2 supports zoom levels `15..21` during guidance (`NAV_MIN_SCALE_LEVEL_GUIDE`
 * to `NAV_MAX_SCALE_LEVEL_GUIDE`), with native fixed-level locking via
 * `IBNProfessionalNaviSetting.setFixedLevelEnable` / `setFixedLevel` and dynamic speed/junction
 * scaling via `setAutoScale`.
 */
object NavCameraConfig {
    const val MODE_AUTO = "auto"
    const val MODE_HIGH = "high"
    const val MODE_STANDARD = "standard"
    const val MODE_CLOSE = "close"

    /** Fixed zoom levels tuned for Baidu's standard vector map rendering tiers. */
    const val ZOOM_HIGH = 16.8f
    const val ZOOM_STANDARD = 18.2f
    const val ZOOM_CLOSE = 20.0f
    const val DEFAULT_FALLBACK_ZOOM = 19.0f

    data class Option(
        val id: String,
        val label: String,
        val fixedZoom: Float?,
    )

    val OPTIONS: List<Option> = listOf(
        Option(id = MODE_AUTO, label = "自动", fixedZoom = null),
        Option(id = MODE_HIGH, label = "高视角", fixedZoom = ZOOM_HIGH),
        Option(id = MODE_STANDARD, label = "标准", fixedZoom = ZOOM_STANDARD),
        Option(id = MODE_CLOSE, label = "近景", fixedZoom = ZOOM_CLOSE),
    )

    val VALID_MODES: Set<String> = OPTIONS.mapTo(linkedSetOf()) { it.id }

    fun normalize(raw: String?): String = when (raw?.trim()?.lowercase()) {
        MODE_HIGH -> MODE_HIGH
        MODE_STANDARD -> MODE_STANDARD
        MODE_CLOSE -> MODE_CLOSE
        else -> MODE_AUTO
    }

    /** Returns the fixed zoom level for fixed presets, or `null` when dynamic auto-scale is active. */
    fun fixedZoomFor(mode: String?): Float? = when (normalize(mode)) {
        MODE_HIGH -> ZOOM_HIGH
        MODE_STANDARD -> ZOOM_STANDARD
        MODE_CLOSE -> ZOOM_CLOSE
        else -> null
    }

    /**
     * Target zoom level when gliding back from overview or manual/auto recenter.
     *
     * Fixed height modes always anchor to their configured zoom level; `MODE_AUTO` restores
     * the pristine driving snapshot captured before any manual gesture.
     */
    fun resolveReturnZoom(
        mode: String?,
        savedZoom: Float?,
        fallbackZoom: Float = DEFAULT_FALLBACK_ZOOM,
    ): Float = fixedZoomFor(mode) ?: savedZoom ?: fallbackZoom

    /**
     * Guard against polluting the saved 3D driving pose with a temporary pinched/panned camera.
     *
     * Overwrite the saved snapshot only while in genuine follow mode (`!wasDetached`) and not
     * already in overview or mid-glide, unless no baseline snapshot exists yet.
     */
    fun shouldCaptureDrivingPose(
        wasFullView: Boolean,
        wasDetached: Boolean,
        isGliding: Boolean,
        hasExistingSnapshot: Boolean,
    ): Boolean {
        if (wasFullView || isGliding) return false
        return !wasDetached || !hasExistingSnapshot
    }

    /**
     * Guard for the post-exit-overview settle runnable in [BaiduNavSource].
     *
     * Never re-lock the C++ engine or re-pin the view if the user has already unlocked browse
     * mode (`nativeBrowseStatus != false`) to pan or zoom the map.
     */
    fun shouldApplyPostExitPin(
        sameSession: Boolean,
        guideActive: Boolean,
        inFullView: Boolean,
        nativeBrowseStatus: Boolean?,
    ): Boolean = sameSession && guideActive && !inFullView && nativeBrowseStatus == false
}

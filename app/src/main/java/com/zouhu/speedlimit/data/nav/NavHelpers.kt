package com.zouhu.speedlimit.data.nav

import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.domain.model.NavManeuver

internal fun parseNavManeuver(turnIconName: String?): NavManeuver {
    val raw = turnIconName.orEmpty().substringAfterLast('/').trim().lowercase()
    if (raw.isBlank()) return NavManeuver.STRAIGHT
    val body = raw
        .removeSuffix(".png")
        .removeSuffix(".webp")
        .removeSuffix("_dark")
        .removePrefix("nsdk_drawable_rg_ic_turn_")
        .removePrefix("nsdk_drawable_rg_hud_turn_")
        .removePrefix("nsdk_ic_turn_")
        .removePrefix("turn_")
    return when {
        body.startsWith("dest") || body.contains("arrive") -> NavManeuver.ARRIVE
        body.startsWith("ring") || body.startsWith("na_ring") || body.contains("round") -> NavManeuver.ROUNDABOUT
        body == "lb_not_back" -> NavManeuver.LEFT
        body == "rb_not_back" -> NavManeuver.RIGHT
        body.startsWith("back") ||
            body.startsWith("left_back") ||
            body.startsWith("right_back") ||
            body.startsWith("lb_") ||
            body.startsWith("rb_") ||
            body.contains("uturn") -> NavManeuver.UTURN
        body.startsWith("front") ||
            body.startsWith("along") ||
            body.startsWith("branch_center") ||
            body.startsWith("start") ||
            body.startsWith("tollgate") ||
            body.startsWith("inferry") ||
            body.startsWith("outferry") ||
            body.startsWith("via") -> NavManeuver.STRAIGHT
        body.startsWith("left_front") ||
            body.startsWith("lf_") ||
            body.startsWith("slight_left") ||
            body.startsWith("left_side") ||
            body.startsWith("left_straight") ||
            body.startsWith("branch_left_straight") -> NavManeuver.SLIGHT_LEFT
        body.startsWith("right_front") ||
            body.startsWith("near_right_front") ||
            body.startsWith("rf_") ||
            body.startsWith("slight_right") ||
            body.startsWith("right_side") ||
            body.startsWith("right_straight") ||
            body.startsWith("branch_right_straight") -> NavManeuver.SLIGHT_RIGHT
        body.startsWith("left") || body.startsWith("branch_left") -> NavManeuver.LEFT
        body.startsWith("right") || body.startsWith("branch_right") -> NavManeuver.RIGHT
        else -> NavManeuver.STRAIGHT
    }
}

private val AUTH_SECRET_PATTERN =
    Regex("(\"(?:ak|sk|token|uid)\"\\s*:\\s*\")[^\"]*(\")")

internal fun redactAuthMessage(msg: String?): String {
    if (msg.isNullOrBlank()) return ""
    val jsonSafe = msg.replace(AUTH_SECRET_PATTERN) { m ->
        m.groupValues[1] + "***" + m.groupValues[2]
    }
    return SecretRedaction.redact(jsonSafe)
}

internal inline fun runGuardedRouteCallback(
    isCurrent: () -> Boolean,
    onStale: () -> Unit = {},
    block: () -> Unit,
    onFailure: (error: Throwable, stillCurrent: Boolean) -> Unit,
) {
    try {
        if (!isCurrent()) {
            onStale()
            return
        }
        block()
    } catch (t: Throwable) {
        onFailure(t, isCurrent())
    }
}

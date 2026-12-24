package com.zouhu.speedlimit.data.tts

import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavUiState

enum class NavVoicePriority {
    /** Standard turn approach announcement. */
    NORMAL,
    /** Close-range turn announcement (<= 100 m); may preempt a different turn's cue. */
    URGENT,
    /** Arrival / reroute; always preempts immediately. */
    CRITICAL,
}

/**
 * One spoken navigation cue.
 *
 * [key] is the dedupe identity: same key means "already announced, do not repeat".
 * It deliberately contains the distance *node*, not the raw distance, so a turn does
 * not re-announce on every metre change (Q-27 option B).
 */
data class NavVoiceCue(
    val key: String,
    val text: String,
    val turnKey: String = key,
    val distanceM: Int? = null,
    val nodeM: Int? = null,
    val priority: NavVoicePriority = NavVoicePriority.NORMAL,
)

/** Wide-spaced four-band announcement nodes (1000 / 500 / 200 / 50 m). */
private const val MAX_VOICE_DISTANCE_M = 1000
internal const val FINAL_VOICE_NODE_M = 50
internal const val URGENT_TURN_DISTANCE_M = 100

/**
 * Resolve `(dedupeNode, spokenDistanceM)` for a turn distance (CE-014).
 *
 * Uses four wide-spaced dedupe bands (`1000 / 500 / 200 / 50 m`) and rounds the spoken
 * distance to the true nearby value instead of over-reporting upper bucket bounds:
 * - `> 1000 m`: silent until entering the first band.
 * - `550..1000 m`: node `1000`, nearest 100 m (`600..1000`).
 * - `501..549 m`: folds into node `500` (`500 m`) to avoid double-announcing at 500 m.
 * - `225..500 m`: node `500`, nearest 50 m (`250..500`, e.g. `314 m -> 300 m`, `244 m -> 250 m`).
 * - `200..224 m`: folds into node `200` (`200 m`) to avoid double-announcing at 200 m.
 * - `100..199 m`: node `200`, nearest 50 m (`100..200`, e.g. `133 m -> 150 m`).
 * - `65..99 m`: node `200`, nearest 10 m (`70..100`, e.g. `90 m -> 90 m`, `65 m -> 70 m`).
 * - `0..64 m` (`51..64 m` folded into `50`): node `50` (`50 m`).
 */
internal fun resolveVoiceDistance(distanceM: Int): Pair<Int, Int>? {
    if (distanceM > MAX_VOICE_DISTANCE_M) return null
    val meters = distanceM.coerceAtLeast(0)
    return when {
        meters >= 550 -> {
            val spoken = (((meters + 50) / 100) * 100).coerceIn(600, 1000)
            1000 to spoken
        }
        meters > 500 -> 500 to 500
        meters >= 225 -> {
            val spoken = (((meters + 25) / 50) * 50).coerceIn(250, 500)
            500 to spoken
        }
        meters >= 200 -> 200 to 200
        meters >= 100 -> {
            val spoken = (((meters + 25) / 50) * 50).coerceIn(100, 200)
            200 to spoken
        }
        meters >= 65 -> {
            val spoken = (((meters + 5) / 10) * 10).coerceIn(70, 100)
            200 to spoken
        }
        else -> FINAL_VOICE_NODE_M to FINAL_VOICE_NODE_M
    }
}

/**
 * Navigation instruction, independent of Compose.
 *
 * Moving this out of `CruiseScreen` is what lets the voice path keep running when the
 * Activity is stopped or the screen is locked (VA-F03).
 */
fun navVoiceCue(nav: NavUiState): NavVoiceCue? {
    if (nav.arrived) {
        return NavVoiceCue(
            key = "arrive",
            text = "已到达目的地",
            turnKey = "arrive",
            priority = NavVoicePriority.CRITICAL,
        )
    }
    if (nav.reroute) {
        return NavVoiceCue(
            key = "reroute",
            text = "偏航，正在重新规划路线",
            turnKey = "reroute",
            priority = NavVoicePriority.CRITICAL,
        )
    }
    val turn = nav.turn ?: return null
    val rawDistanceM = turn.distanceM.coerceAtLeast(0)
    val (node, spokenM) = resolveVoiceDistance(rawDistanceM) ?: return null
    val arrival = turn.maneuver == NavManeuver.ARRIVE
    val road = if (arrival) "目的地" else turn.roadName.trim()
    val turnKey = "turn|${turn.maneuver}|$road"
    // Insert a comma pause after the distance phrase so generative TTS models do not merge
    // `米 (mǐ, 3rd) + 左 (zuǒ, 3rd) + 转 (zhuǎn, 3rd)` into a continuous triple-3rd-tone cluster
    // that drifts `转` into 4th tone (`zhuàn`).
    val text = when {
        arrival -> "前方${spokenM}米，到达目的地"
        road.isNotEmpty() -> "前方${spokenM}米，${maneuverText(turn.maneuver)}进入$road"
        else -> "前方${spokenM}米，${maneuverText(turn.maneuver)}"
    }
    val priority = if (rawDistanceM <= URGENT_TURN_DISTANCE_M) {
        NavVoicePriority.URGENT
    } else {
        NavVoicePriority.NORMAL
    }
    return NavVoiceCue(
        key = "$turnKey|$node",
        text = text,
        turnKey = turnKey,
        distanceM = rawDistanceM,
        nodeM = node,
        priority = priority,
    )
}

fun maneuverText(m: NavManeuver): String = when (m) {
    NavManeuver.LEFT -> "左转"
    NavManeuver.RIGHT -> "右转"
    NavManeuver.UTURN -> "掉头"
    NavManeuver.SLIGHT_LEFT -> "稍向左转"
    NavManeuver.SLIGHT_RIGHT -> "稍向右转"
    NavManeuver.ROUNDABOUT -> "进入环岛"
    NavManeuver.ARRIVE -> "到达"
    NavManeuver.STRAIGHT -> "直行"
}

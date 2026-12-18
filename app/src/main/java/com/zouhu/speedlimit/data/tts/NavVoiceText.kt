package com.zouhu.speedlimit.data.tts

import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavUiState

/**
 * One spoken navigation cue.
 *
 * [key] is the dedupe identity: same key means "already announced, do not repeat".
 * It deliberately contains the distance *node*, not the raw distance, so a turn does
 * not re-announce on every metre change (Q-27 option B).
 */
data class NavVoiceCue(val key: String, val text: String)

/** Fixed announcement nodes below/at 500 m, plus the 550..1000 m far-approach band. */
private val DISTANCE_NODES = intArrayOf(1000, 500, 300, 100, 50)

/**
 * Resolve `(dedupeNode, spokenDistanceM)` for a turn distance.
 *
 * - Above 1000 m: silent until the first announcement band.
 * - 550..1000 m: keep a single dedupe bucket (`1000`) so continuous driving announces once
 *   upon entering the band and stays quiet until 500 m, while rounding the spoken distance
 *   to the nearest 100 m (600/700/800/900/1000 m). Starting at ~620 m therefore speaks
 *   "前方600米" instead of a misleading "前方1000米".
 * - 501..549 m: fold directly into the `500` bucket ("前方500米") so starting at ~520 m
 *   announces 500 m once and never double-announces upon crossing 500 m.
 * - 0..500 m: exact fixed nodes 500 / 300 / 100 / 50 m.
 */
internal fun resolveVoiceDistance(distanceM: Int): Pair<Int, Int>? {
    if (distanceM > DISTANCE_NODES.first()) return null
    val meters = distanceM.coerceAtLeast(0)
    if (meters >= 550) {
        val spoken = ((meters + 50) / 100) * 100
        return 1000 to spoken.coerceIn(600, 1000)
    }
    if (meters > 500) {
        return 500 to 500
    }
    val node = DISTANCE_NODES.lastOrNull { meters <= it } ?: return null
    return node to node
}

/**
 * Navigation instruction, independent of Compose.
 *
 * Moving this out of `CruiseScreen` is what lets the voice path keep running when the
 * Activity is stopped or the screen is locked (VA-F03).
 */
fun navVoiceCue(nav: NavUiState): NavVoiceCue? {
    if (nav.arrived) return NavVoiceCue("arrive", "已到达目的地")
    if (nav.reroute) return NavVoiceCue("reroute", "偏航，正在重新规划路线")
    val turn = nav.turn ?: return null
    val (node, spokenM) = resolveVoiceDistance(turn.distanceM) ?: return null
    val arrival = turn.maneuver == NavManeuver.ARRIVE
    val road = if (arrival) "目的地" else turn.roadName.trim()
    // Insert a comma pause after the distance phrase so generative TTS models do not merge
    // `米 (mǐ, 3rd) + 左 (zuǒ, 3rd) + 转 (zhuǎn, 3rd)` into a continuous triple-3rd-tone cluster
    // that drifts `转` into 4th tone (`zhuàn`).
    val text = when {
        arrival -> "前方${spokenM}米，到达目的地"
        road.isNotEmpty() -> "前方${spokenM}米，${maneuverText(turn.maneuver)}进入$road"
        else -> "前方${spokenM}米，${maneuverText(turn.maneuver)}"
    }
    return NavVoiceCue(
        key = "turn|${turn.maneuver}|$road|$node",
        text = text,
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

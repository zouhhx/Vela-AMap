package com.zouhu.speedlimit.data.nav

import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavLane

/**
 * Baidu navi exposes lanes via drawable resource names (`nsdk_ic_lane_*` from
 * `com.baidu.navisdk.ui.routeguide.model.m`). Derive structured directions and recommendation
 * strictly from the verified 9.0.2 lookup table:
 *
 * - Composite `2cross` / `3cross` names omit unhighlighted direction tokens in their filenames:
 *   - `2cross_turn_left` (`011001000000000`) = LEFT + STRAIGHT (left highlighted);
 *   - `2cross_turn_right` (`000111000000000`) = STRAIGHT + RIGHT (right highlighted);
 *   - `3cross_*` (`010101...`) = LEFT + STRAIGHT + RIGHT (for `_gray`, `_turn_left`,
 *     `_turn_right`, `_straight`).
 * - Recommendation bitmask verified across all 125 directional entries in `model.m`:
 *   every `_gray` entry (34/34) has zero highlight bits (`recommended = false`), while every
 *   non-`_gray` directional entry (71 plain + 20 `_bright`) has at least one highlight bit set
 *   (`recommended = true`). Special non-directional lanes (`hov`/`variable`/`changable`/`tidal`)
 *   use plain vs `_bright` in `model.m.c`, so only `_bright` marks those as recommended.
 */
object LaneDrawableMapper {
    private const val BRIGHT = "_bright"
    private const val GRAY = "_gray"
    private val LANE_PREFIXES = listOf("nsdk_ic_lane_", "nsdk_np_ic_lane_", "ba_ic_lane_")

    /** `resName` is a platform type from the SDK and can be null; drop it, never throw. */
    fun fromResourceNames(names: List<String?>): List<NavLane> =
        names.filterNotNull().mapNotNull { parse(it) }

    fun parse(rawName: String): NavLane? {
        val name = rawName.substringAfterLast('/').trim().lowercase()
        val prefix = LANE_PREFIXES.firstOrNull { name.startsWith(it) } ?: return null
        // Separator lines and text-only badges (dotted_line, bus_text, tidal_text, etc.)
        // are not directional lane cells.
        if (name.contains("dotted_line") || name.endsWith("_text") || name.contains("_text_")) {
            return null
        }
        val clean = name
            .removeSuffix(".png")
            .removeSuffix(".webp")
            .removeSuffix("_night")
        val isGray = clean.endsWith(GRAY)
        val isBright = clean.endsWith(BRIGHT)
        val body = clean
            .removePrefix(prefix)
            .removeSuffix(BRIGHT)
            .removeSuffix(GRAY)
        val normalized = body
            .replace("turn_around_left", "uturn")
            .replace("turn_around_right", "uturn")
            .replace("right_and_back", "uturn")
            .replace("around_left_and_", "uturn_and_")
            .replace("_and_around_left", "_and_uturn")
            .replace("around_right_and_", "uturn_and_")
            .replace("_and_around_right", "_and_uturn")
            .replace("slight_left", "slightleft")
            .replace("left_front", "slightleft")
            .replace("slight_right", "slightright")
            .replace("right_front", "slightright")
        val tokens = normalized.split('_')
        val dirs = ArrayList<LaneDirection>(4)
        // Decode Baidu 2cross / 3cross composite shorthand before token scanning so
        // omitted straight/side arms (e.g. `2cross_turn_left`, `3cross_gray`) are preserved.
        when {
            body == "3cross" || body.startsWith("3cross_") -> {
                dirs.add(LaneDirection.LEFT)
                dirs.add(LaneDirection.STRAIGHT)
                dirs.add(LaneDirection.RIGHT)
            }
            body == "2cross_turn_left" -> {
                dirs.add(LaneDirection.LEFT)
                dirs.add(LaneDirection.STRAIGHT)
            }
            body == "2cross_turn_right" -> {
                dirs.add(LaneDirection.STRAIGHT)
                dirs.add(LaneDirection.RIGHT)
            }
        }
        for (token in tokens) {
            when (token) {
                "uturn", "around", "back" -> dirs.add(LaneDirection.UTURN)
                "slightleft" -> dirs.add(LaneDirection.SLIGHT_LEFT)
                "slightright" -> dirs.add(LaneDirection.SLIGHT_RIGHT)
                "left" -> dirs.add(LaneDirection.LEFT)
                "right" -> dirs.add(LaneDirection.RIGHT)
                "straight", "front" -> dirs.add(LaneDirection.STRAIGHT)
            }
        }
        val specialLane = dirs.isEmpty()
        if (specialLane) {
            when {
                "hov" in tokens -> dirs.add(LaneDirection.HOV)
                "variable" in tokens || "changable" in tokens -> dirs.add(LaneDirection.VARIABLE)
                "tidal" in tokens -> dirs.add(LaneDirection.TIDAL)
                "bus" in tokens -> dirs.add(LaneDirection.BUS)
                else -> return null
            }
        }
        val recommended = if (specialLane) isBright else !isGray
        // Fixed display order: uturn -> left -> straight -> right.
        val ordered = dirs.distinct().sortedBy { orderOf(it) }
        return NavLane(ordered, recommended)
    }

    private fun orderOf(d: LaneDirection): Int = when (d) {
        LaneDirection.UTURN -> 0
        LaneDirection.LEFT -> 1
        LaneDirection.SLIGHT_LEFT -> 2
        LaneDirection.STRAIGHT -> 3
        LaneDirection.SLIGHT_RIGHT -> 4
        LaneDirection.RIGHT -> 5
        else -> 6
    }
}

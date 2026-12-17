package com.zouhu.speedlimit.ui.nav

import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.ui.component.LaneBranch
import com.zouhu.speedlimit.ui.component.SharedLaneGlyph
import com.zouhu.speedlimit.ui.component.laneCellMinWidthFor
import com.zouhu.speedlimit.ui.component.laneGlyphAspectRatio
import com.zouhu.speedlimit.ui.component.resolveHighlightedLaneBranches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane shape mapping is a safety surface: drawing "left+right" as "straight+right" points
 * the driver the wrong way, and silently collapsing an unknown mix to a straight arrow
 * removes information.
 */
class LaneGlyphTest {
    private val L = LaneDirection.LEFT
    private val R = LaneDirection.RIGHT
    private val S = LaneDirection.STRAIGHT
    private val U = LaneDirection.UTURN
    private val SL = LaneDirection.SLIGHT_LEFT
    private val SR = LaneDirection.SLIGHT_RIGHT

    @Test
    fun singleDirections() {
        assertEquals(LaneGlyph.LEFT, laneGlyphFor(listOf(L)))
        assertEquals(LaneGlyph.RIGHT, laneGlyphFor(listOf(R)))
        assertEquals(LaneGlyph.STRAIGHT, laneGlyphFor(listOf(S)))
        assertEquals(LaneGlyph.UTURN, laneGlyphFor(listOf(U)))
        assertEquals(LaneGlyph.SLIGHT_LEFT, laneGlyphFor(listOf(SL)))
        assertEquals(LaneGlyph.SLIGHT_RIGHT, laneGlyphFor(listOf(SR)))
        assertEquals(LaneGlyph.STRAIGHT, laneGlyphFor(emptyList()))
    }

    @Test
    fun twoWayCombinations() {
        assertEquals(LaneGlyph.FORK_RIGHT, laneGlyphFor(listOf(S, R)))
        assertEquals(LaneGlyph.FORK_LEFT, laneGlyphFor(listOf(S, L)))
        // The regression: left+right used to be drawn as straight+right.
        assertEquals(LaneGlyph.DOUBLE_BRANCH, laneGlyphFor(listOf(L, R)))
        // Slight variants join the same semantics.
        assertEquals(LaneGlyph.FORK_RIGHT, laneGlyphFor(listOf(S, SR)))
        assertEquals(LaneGlyph.DOUBLE_BRANCH, laneGlyphFor(listOf(SL, SR)))
    }

    @Test
    fun threeWayCombination() {
        assertEquals(LaneGlyph.FORK_BOTH, laneGlyphFor(listOf(S, L, R)))
        assertEquals(LaneGlyph.FORK_BOTH, laneGlyphFor(listOf(S, SL, SR)))
    }

    @Test
    fun uTurnCombinationsKeepBothDirections() {
        assertEquals(LaneGlyph.UTURN_COMBO, laneGlyphFor(listOf(U, L)))
        assertEquals(LaneGlyph.UTURN_COMBO, laneGlyphFor(listOf(U, S)))
        assertEquals(LaneGlyph.UTURN_COMBO, laneGlyphFor(listOf(U, S, R)))
    }

    @Test
    fun orderDoesNotMatter() {
        assertEquals(laneGlyphFor(listOf(S, R)), laneGlyphFor(listOf(R, S)))
        assertEquals(laneGlyphFor(listOf(L, R)), laneGlyphFor(listOf(R, L)))
    }

    @Test
    fun threeWayGlyphGetsWiderCanvasWhileOtherGlyphsStaySquare() {
        assertTrue(laneGlyphAspectRatio(SharedLaneGlyph.FORK_BOTH) > 1.2f)
        for (glyph in SharedLaneGlyph.entries) {
            if (glyph != SharedLaneGlyph.FORK_BOTH) {
                assertEquals(1f, laneGlyphAspectRatio(glyph), 0.0001f)
            }
        }
    }

    @Test
    fun threeWayCellExpandsOnlyModeratelyWhileOtherCellsStayUnchanged() {
        val baseEmbeddedMin = 44.dp
        val embeddedIconHeight = 28.52.dp
        val forkBothWidth = laneCellMinWidthFor(SharedLaneGlyph.FORK_BOTH, baseEmbeddedMin, embeddedIconHeight)
        assertTrue(forkBothWidth > baseEmbeddedMin)
        assertTrue(forkBothWidth <= 52.dp)

        assertEquals(baseEmbeddedMin, laneCellMinWidthFor(null, baseEmbeddedMin, embeddedIconHeight))
        for (glyph in SharedLaneGlyph.entries) {
            if (glyph != SharedLaneGlyph.FORK_BOTH) {
                assertEquals(baseEmbeddedMin, laneCellMinWidthFor(glyph, baseEmbeddedMin, embeddedIconHeight))
            }
        }
    }

    @Test
    fun compoundLaneHighlightsOnlyRecommendedBranchesFromFrontLane() {
        assertEquals(
            setOf(LaneBranch.STRAIGHT),
            resolveHighlightedLaneBranches(SharedLaneGlyph.FORK_RIGHT, listOf(S, R), listOf(S), recommended = true),
        )
        assertEquals(
            setOf(LaneBranch.RIGHT),
            resolveHighlightedLaneBranches(SharedLaneGlyph.DOUBLE_BRANCH, listOf(L, R), listOf(R), recommended = true),
        )
        assertEquals(
            setOf(LaneBranch.LEFT),
            resolveHighlightedLaneBranches(SharedLaneGlyph.FORK_BOTH, listOf(S, L, R), listOf(L), recommended = true),
        )
        assertEquals(
            setOf(LaneBranch.STRAIGHT, LaneBranch.LEFT),
            resolveHighlightedLaneBranches(SharedLaneGlyph.FORK_BOTH, listOf(S, L, R), listOf(S, L), recommended = true),
        )
        assertEquals(
            setOf(LaneBranch.UTURN),
            resolveHighlightedLaneBranches(SharedLaneGlyph.UTURN_COMBO, listOf(U, L), listOf(U), recommended = true),
        )
    }

    @Test
    fun uniformHighlightFallbackAppliesWhenAllOrNoBranchesMatch() {
        // Full-coverage recommendation (fg == bg) renders uniformly bright.
        assertNull(
            resolveHighlightedLaneBranches(SharedLaneGlyph.DOUBLE_BRANCH, listOf(L, R), listOf(L, R), recommended = true),
        )
        // Non-recommended or empty recommendedDirections falls back to uniform rendering.
        assertNull(
            resolveHighlightedLaneBranches(SharedLaneGlyph.FORK_RIGHT, listOf(S, R), listOf(S), recommended = false),
        )
        assertNull(
            resolveHighlightedLaneBranches(SharedLaneGlyph.FORK_RIGHT, listOf(S, R), emptyList(), recommended = true),
        )
        // Single-direction lane never splits into partial branches.
        assertNull(
            resolveHighlightedLaneBranches(SharedLaneGlyph.RIGHT, listOf(R), listOf(R), recommended = true),
        )
        // Disjoint defensive case falls back to uniform highlight instead of dimming whole lane.
        assertNull(
            resolveHighlightedLaneBranches(SharedLaneGlyph.FORK_RIGHT, listOf(S, R), listOf(L), recommended = true),
        )
    }
}

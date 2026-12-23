package com.zouhu.speedlimit.ui.screen

import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.component.CRUISE_LANE_ICON_RATIO
import com.zouhu.speedlimit.ui.component.EMBEDDED_LANE_ICON_RATIO
import com.zouhu.speedlimit.ui.component.SPEED_GAUGE_MAX_KMH
import com.zouhu.speedlimit.ui.component.speedGaugeAngleDeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CruiseLayoutMetricsTest {

    @Test
    fun `speed gauge uses 160 full scale with 80 at exact mid-left 180 degrees`() {
        assertEquals(160f, SPEED_GAUGE_MAX_KMH, 0.001f)
        assertEquals(45f, speedGaugeAngleDeg(0f), 0.01f)
        assertEquals(112.5f, speedGaugeAngleDeg(40f), 0.01f)
        assertEquals(180f, speedGaugeAngleDeg(80f), 0.01f)
        assertEquals(247.5f, speedGaugeAngleDeg(120f), 0.01f)
        assertEquals(315f, speedGaugeAngleDeg(160f), 0.01f)
        // Clamps above full scale rather than wrapping past 315°.
        assertEquals(315f, speedGaugeAngleDeg(200f), 0.01f)
    }

    @Test
    fun `lower metrics enlarge when space is abundant and enforce readability floors under concurrency`() {
        // Single camera capsule on standard phone -> SPACIOUS
        val singleCam = resolveCruiseLowerMetrics(
            belowHeight = 265.dp,
            showAvg = false,
            hasLanes = false,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.SPACIOUS, singleCam.tier)
        assertTrue(singleCam.spaciousCapsules)
        assertFalse(singleCam.compactCapsules)

        // Interval avg + camera -> BALANCED
        val avgAndCam = resolveCruiseLowerMetrics(
            belowHeight = 265.dp,
            showAvg = true,
            hasLanes = false,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.BALANCED, avgAndCam.tier)
        assertEquals(116.dp, avgAndCam.avgDiameter)
        assertFalse(avgAndCam.compactCapsules)

        // Realistic max (avg + lanes + camera) -> COMPACT with floors respected
        val realisticMax = resolveCruiseLowerMetrics(
            belowHeight = 265.dp,
            showAvg = true,
            hasLanes = true,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.COMPACT, realisticMax.tier)
        assertFalse(realisticMax.pairAvgAndLight)
        assertTrue(realisticMax.avgDiameter >= 84.dp)
        assertTrue(realisticMax.laneCellHeight >= 40.dp)
        assertTrue(realisticMax.laneCellMinWidth >= 36.dp)

        // Extreme concurrency on short screen -> pairs avg & light and still respects floors
        val extremeShort = resolveCruiseLowerMetrics(
            belowHeight = 200.dp,
            showAvg = true,
            hasLanes = true,
            hasCamera = true,
            hasTrafficLight = true,
            multiDirLight = true,
        )
        assertEquals(CruiseLowerTier.COMPACT, extremeShort.tier)
        assertTrue(extremeShort.pairAvgAndLight)
        assertTrue(extremeShort.avgDiameter >= 84.dp)
        assertTrue(extremeShort.laneCellHeight >= 40.dp)
        assertTrue(extremeShort.laneCellMinWidth >= 36.dp)
    }

    @Test
    fun `standard 360x780 portrait phones stay SPACIOUS for 1-2 non-avg slots and compact only when truly tight`() {
        // Common 360x780dp phone has belowHeight ~205dp: single camera capsule or single lane row
        // must stay SPACIOUS rather than being crushed into COMPACT (CE-013).
        val stdSingleCam = resolveCruiseLowerMetrics(
            belowHeight = 205.dp,
            showAvg = false,
            hasLanes = false,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.SPACIOUS, stdSingleCam.tier)
        assertTrue(stdSingleCam.spaciousCapsules)
        assertFalse(stdSingleCam.compactCapsules)
        assertEquals(68.dp, stdSingleCam.laneCellHeight)
        assertEquals(58.dp, stdSingleCam.laneCellMinWidth)

        val stdDualNonAvg = resolveCruiseLowerMetrics(
            belowHeight = 205.dp,
            showAvg = false,
            hasLanes = true,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.SPACIOUS, stdDualNonAvg.tier)
        assertTrue(stdDualNonAvg.spaciousCapsules)

        // Moderately short screen (185dp) with 2 non-avg slots steps gently down to BALANCED (58x50dp).
        val shortDualNonAvg = resolveCruiseLowerMetrics(
            belowHeight = 185.dp,
            showAvg = false,
            hasLanes = true,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.BALANCED, shortDualNonAvg.tier)
        assertEquals(58.dp, shortDualNonAvg.laneCellHeight)
        assertEquals(50.dp, shortDualNonAvg.laneCellMinWidth)

        // Interval avg + camera with belowHeight < 210dp enters COMPACT (48x42dp).
        val tightAvgStack = resolveCruiseLowerMetrics(
            belowHeight = 205.dp,
            showAvg = true,
            hasLanes = false,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.COMPACT, tightAvgStack.tier)
        assertEquals(48.dp, tightAvgStack.laneCellHeight)
        assertEquals(42.dp, tightAvgStack.laneCellMinWidth)

        // Truly short screen (< 170dp) enters COMPACT even for a single slot.
        val veryShortSingle = resolveCruiseLowerMetrics(
            belowHeight = 165.dp,
            showAvg = false,
            hasLanes = false,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.COMPACT, veryShortSingle.tier)
        assertEquals(48.dp, veryShortSingle.laneCellHeight)
        assertEquals(42.dp, veryShortSingle.laneCellMinWidth)

        // Cruise lane arrow ratio is enlarged to 0.64f while embedded nav lane ratio stays 0.62f.
        assertEquals(0.64f, CRUISE_LANE_ICON_RATIO, 0.001f)
        assertEquals(0.62f, EMBEDDED_LANE_ICON_RATIO, 0.001f)
    }
}

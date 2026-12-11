package com.zouhu.speedlimit.data.nav

import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavManeuver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaneDrawableMapperTest {
    @Test
    fun parsesG0Sample() {
        val lanes = LaneDrawableMapper.fromResourceNames(
            listOf(
                "nsdk_ic_lane_turn_left_90_gray",
                "nsdk_ic_lane_2cross_left_straight_gray",
                "nsdk_ic_lane_turn_right_90",
            ),
        )
        assertEquals(3, lanes.size)
        assertEquals(listOf(LaneDirection.LEFT), lanes[0].directions)
        assertFalse(lanes[0].recommended)
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT), lanes[1].directions)
        assertFalse(lanes[1].recommended)
        assertEquals(listOf(LaneDirection.RIGHT), lanes[2].directions)
        // Per carnavi 9.0.2 model.m bitmask, non-_gray directional lanes (000110000000000) are highlighted.
        assertTrue(lanes[2].recommended)
    }

    @Test
    fun directionalLanesHighlightNonGrayWhileSpecialLanesRequireBright() {
        val directional = LaneDrawableMapper.fromResourceNames(
            listOf("nsdk_ic_lane_turn_left_90_gray", "nsdk_ic_lane_straight", "nsdk_ic_lane_2cross_right_straight"),
        )
        assertFalse(directional[0].recommended)
        assertTrue(directional[1].recommended)
        assertTrue(directional[2].recommended)

        val special = LaneDrawableMapper.fromResourceNames(
            listOf("nsdk_ic_lane_variable", "nsdk_ic_lane_variable_bright", "nsdk_ic_lane_hov", "nsdk_ic_lane_hov_bright"),
        )
        assertFalse(special[0].recommended)
        assertTrue(special[1].recommended)
        assertFalse(special[2].recommended)
        assertTrue(special[3].recommended)
    }

    @Test
    fun decodes2CrossAnd3CrossShorthandDirectionsFromModelM() {
        val twoLeft = LaneDrawableMapper.parse("nsdk_ic_lane_2cross_turn_left")
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT), twoLeft?.directions)
        assertTrue(twoLeft?.recommended == true)

        val twoRight = LaneDrawableMapper.parse("nsdk_ic_lane_2cross_turn_right")
        assertEquals(listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT), twoRight?.directions)
        assertTrue(twoRight?.recommended == true)

        val threeGray = LaneDrawableMapper.parse("nsdk_ic_lane_3cross_gray")
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT, LaneDirection.RIGHT), threeGray?.directions)
        assertFalse(threeGray?.recommended == true)

        val threeLeft = LaneDrawableMapper.parse("nsdk_ic_lane_3cross_turn_left")
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT, LaneDirection.RIGHT), threeLeft?.directions)
        assertTrue(threeLeft?.recommended == true)

        val threeRight = LaneDrawableMapper.parse("nsdk_ic_lane_3cross_turn_right")
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT, LaneDirection.RIGHT), threeRight?.directions)
        assertTrue(threeRight?.recommended == true)

        val threeStraight = LaneDrawableMapper.parse("nsdk_ic_lane_3cross_straight")
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT, LaneDirection.RIGHT), threeStraight?.directions)
        assertTrue(threeStraight?.recommended == true)
    }

    @Test
    fun combinedDirectionsKeepStableOrder() {
        val lane = LaneDrawableMapper.parse("nsdk_ic_lane_straight_and_right_bright")
        assertEquals(listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT), lane?.directions)
        val tJunction = LaneDrawableMapper.parse("nsdk_ic_lane_right_and_left")
        assertEquals(listOf(LaneDirection.LEFT, LaneDirection.RIGHT), tJunction?.directions)
        assertTrue(tJunction?.recommended == true)
    }

    @Test
    fun ignoresNonLaneResources() {
        assertNull(LaneDrawableMapper.parse("nsdk_ic_turn_right"))
        assertNull(LaneDrawableMapper.parse("nsdk_ic_lane_dotted_line"))
        assertNull(LaneDrawableMapper.parse("nsdk_ic_lane_bus_text"))
        assertNull(LaneDrawableMapper.parse("abc"))
    }

    @Test
    fun parsesRealCarnavi902DrawablesAccurately() {
        assertEquals(
            listOf(LaneDirection.UTURN),
            LaneDrawableMapper.parse("nsdk_ic_lane_turn_around_left_bright")?.directions,
        )
        assertEquals(
            listOf(LaneDirection.UTURN),
            LaneDrawableMapper.parse("nsdk_ic_lane_right_and_back_bright")?.directions,
        )
        assertEquals(
            listOf(LaneDirection.UTURN, LaneDirection.STRAIGHT),
            LaneDrawableMapper.parse("nsdk_ic_lane_around_and_straight")?.directions,
        )
        assertEquals(
            listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT),
            LaneDrawableMapper.parse("nsdk_ic_lane_2cross_turn_left")?.directions,
        )
        assertEquals(
            listOf(LaneDirection.LEFT, LaneDirection.SLIGHT_LEFT),
            LaneDrawableMapper.parse("nsdk_ic_lane_left_and_left_front")?.directions,
        )
        assertEquals(
            listOf(LaneDirection.UTURN),
            LaneDrawableMapper.parse("nsdk_ic_lane_bus_back")?.directions,
        )
        assertEquals(
            listOf(LaneDirection.LEFT, LaneDirection.RIGHT),
            LaneDrawableMapper.parse("nsdk_np_ic_lane_left_and_right")?.directions,
        )
    }

    @Test
    fun emptyWhenNoNames() {
        assertTrue(LaneDrawableMapper.fromResourceNames(emptyList()).isEmpty())
    }
}

class NavSentinelsTest {
    @Test
    fun limitSentinels() {
        assertNull(NavSentinels.limit(500))
        assertNull(NavSentinels.limit(0))
        assertNull(NavSentinels.limit(-1))
        assertEquals(60, NavSentinels.limit(60))
    }

    @Test
    fun speedSentinels() {
        assertNull(NavSentinels.speed(-1))
        assertEquals(0, NavSentinels.speed(0))
        assertEquals(62, NavSentinels.speed(62))
    }
}

class NavManeuverParserTest {
    @Test
    fun parsesRealCarnavi902TurnResourceNames() {
        assertEquals(NavManeuver.UTURN, parseNavManeuver("nsdk_drawable_rg_ic_turn_back"))
        assertEquals(NavManeuver.UTURN, parseNavManeuver("nsdk_drawable_rg_ic_turn_back_right_dark"))
        assertEquals(NavManeuver.UTURN, parseNavManeuver("nsdk_drawable_rg_ic_turn_left_back"))
        assertEquals(NavManeuver.ROUNDABOUT, parseNavManeuver("nsdk_drawable_rg_ic_turn_ring_out"))
        assertEquals(NavManeuver.ARRIVE, parseNavManeuver("nsdk_drawable_rg_ic_turn_dest_s"))
        assertEquals(NavManeuver.STRAIGHT, parseNavManeuver("nsdk_drawable_rg_ic_turn_front_2branch_left"))
        assertEquals(NavManeuver.STRAIGHT, parseNavManeuver("nsdk_drawable_rg_ic_turn_front_2branch_right_dark"))
        assertEquals(NavManeuver.SLIGHT_LEFT, parseNavManeuver("nsdk_drawable_rg_ic_turn_left_front"))
        assertEquals(NavManeuver.SLIGHT_LEFT, parseNavManeuver("nsdk_drawable_rg_ic_turn_lf_2branch_right"))
        assertEquals(NavManeuver.SLIGHT_RIGHT, parseNavManeuver("nsdk_drawable_rg_ic_turn_right_front"))
        assertEquals(NavManeuver.LEFT, parseNavManeuver("nsdk_drawable_rg_ic_turn_left_2branch_right"))
        assertEquals(NavManeuver.RIGHT, parseNavManeuver("nsdk_drawable_rg_ic_turn_right"))
    }

    @Test
    fun parsesRuntimeBNaviInfoTurnPngFilenames() {
        assertEquals(NavManeuver.LEFT, parseNavManeuver("turn_left.png"))
        assertEquals(NavManeuver.RIGHT, parseNavManeuver("turn_right.png"))
        assertEquals(NavManeuver.STRAIGHT, parseNavManeuver("turn_front.png"))
        assertEquals(NavManeuver.SLIGHT_LEFT, parseNavManeuver("turn_left_front.png"))
        assertEquals(NavManeuver.SLIGHT_RIGHT, parseNavManeuver("turn_right_front.png"))
        assertEquals(NavManeuver.SLIGHT_RIGHT, parseNavManeuver("turn_near_right_front.png"))
        assertEquals(NavManeuver.SLIGHT_LEFT, parseNavManeuver("turn_left_straight.png"))
        assertEquals(NavManeuver.SLIGHT_RIGHT, parseNavManeuver("turn_branch_right_straight.png"))
        assertEquals(NavManeuver.LEFT, parseNavManeuver("turn_branch_left.png"))
        assertEquals(NavManeuver.RIGHT, parseNavManeuver("turn_branch_right.png"))
        assertEquals(NavManeuver.LEFT, parseNavManeuver("turn_left_2branch_right.png"))
        assertEquals(NavManeuver.RIGHT, parseNavManeuver("turn_right_3branch_left.png"))
        assertEquals(NavManeuver.UTURN, parseNavManeuver("turn_back.png"))
        assertEquals(NavManeuver.UTURN, parseNavManeuver("turn_back_right.png"))
        assertEquals(NavManeuver.LEFT, parseNavManeuver("turn_lb_not_back.png"))
        assertEquals(NavManeuver.RIGHT, parseNavManeuver("turn_rb_not_back.png"))
        assertEquals(NavManeuver.ROUNDABOUT, parseNavManeuver("turn_ring.png"))
        assertEquals(NavManeuver.ROUNDABOUT, parseNavManeuver("turn_na_ring.png"))
        assertEquals(NavManeuver.ROUNDABOUT, parseNavManeuver("turn_ring_na_right.png"))
        assertEquals(NavManeuver.ARRIVE, parseNavManeuver("turn_dest.png"))
        assertEquals(NavManeuver.STRAIGHT, parseNavManeuver("turn_tollgate.png"))
    }
}
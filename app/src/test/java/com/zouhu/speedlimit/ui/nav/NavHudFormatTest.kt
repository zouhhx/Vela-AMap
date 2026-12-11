package com.zouhu.speedlimit.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavHudFormatTest {

    @Test
    fun navRecenterButtonShowsOnlyWhenDetachedOutsideOverview() {
        assertFalse(shouldShowNavRecenter(navDetached = false, fullView = false))
        assertTrue(shouldShowNavRecenter(navDetached = true, fullView = false))
        assertFalse(shouldShowNavRecenter(navDetached = false, fullView = true))
        assertFalse(shouldShowNavRecenter(navDetached = true, fullView = true))
    }

    @Test
    fun turnDistanceUsesMetersBelowOneKilometerAndKilometersAbove() {
        assertEquals("0" to " 米", formatNavTurnDistance(-10))
        assertEquals("315" to " 米", formatNavTurnDistance(315))
        assertEquals("999" to " 米", formatNavTurnDistance(999))
        assertEquals("1.0" to " 公里", formatNavTurnDistance(1_000))
        assertEquals("12.5" to " 公里", formatNavTurnDistance(12_500))
    }

    @Test
    fun etaDurationFormatsSubMinuteMinutesAndHoursConcisely() {
        assertEquals("0 分钟", formatNavEtaDuration(0))
        assertEquals("0 分钟", formatNavEtaDuration(-5))
        assertEquals("<1 分钟", formatNavEtaDuration(45))
        assertEquals("40 分钟", formatNavEtaDuration(40 * 60))
        assertEquals("1 小时", formatNavEtaDuration(60 * 60))
        assertEquals("1 小时 25 分钟", formatNavEtaDuration(85 * 60))
    }

    @Test
    fun etaDistanceFormatsMetersAndKilometers() {
        assertEquals("0 米", formatNavEtaDistance(-1))
        assertEquals("450 米", formatNavEtaDistance(450))
        assertEquals("1.0 公里", formatNavEtaDistance(1_000))
        assertEquals("50.9 公里", formatNavEtaDistance(50_900))
    }
}

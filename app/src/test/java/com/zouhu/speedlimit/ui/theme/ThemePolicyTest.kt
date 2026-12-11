package com.zouhu.speedlimit.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePolicyTest {

    @Test
    fun normalizeMigratesLegacyDayNightValues() {
        assertEquals(ThemePolicy.MODE_LIGHT, ThemePolicy.normalize("day"))
        assertEquals(ThemePolicy.MODE_DARK, ThemePolicy.normalize("night"))
        assertEquals(ThemePolicy.MODE_LIGHT, ThemePolicy.normalize("light"))
        assertEquals(ThemePolicy.MODE_DARK, ThemePolicy.normalize("dark"))
        assertEquals(ThemePolicy.MODE_SYSTEM, ThemePolicy.normalize("system"))
        assertEquals(ThemePolicy.MODE_SYSTEM, ThemePolicy.normalize(null))
        assertEquals(ThemePolicy.MODE_SYSTEM, ThemePolicy.normalize("unknown"))
    }

    @Test
    fun nightHourWindowIs18To06() {
        assertTrue(ThemePolicy.isNightHour(18))
        assertTrue(ThemePolicy.isNightHour(23))
        assertTrue(ThemePolicy.isNightHour(0))
        assertTrue(ThemePolicy.isNightHour(5))
        assertFalse(ThemePolicy.isNightHour(6))
        assertFalse(ThemePolicy.isNightHour(12))
        assertFalse(ThemePolicy.isNightHour(17))
    }

    @Test
    fun darkModeForcesAppAndNavDarkAllDayEvenIfSdkSaysDay() {
        val cruise = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_DARK,
            systemDark = false,
            navActive = false,
            hourOfDay = 12,
            sdkNightMode = false,
        )
        assertTrue(cruise.appDark)
        assertTrue(cruise.navDark)
        assertFalse(cruise.naviAutoMode)
        assertTrue(cruise.mapDark)

        val nav = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_DARK,
            systemDark = false,
            navActive = true,
            hourOfDay = 10,
            sdkNightMode = false,
        )
        assertTrue(nav.appDark)
        assertTrue(nav.navDark)
        assertFalse(nav.naviAutoMode)
        assertTrue(nav.mapDark)
    }

    @Test
    fun lightModeKeepsUiLightAndAutoDarkensNavAtNight() {
        // Daytime navigation stays light
        val dayNav = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_LIGHT,
            systemDark = true,
            navActive = true,
            hourOfDay = 14,
            sdkNightMode = null,
        )
        assertFalse(dayNav.appDark)
        assertFalse(dayNav.navDark)
        assertTrue(dayNav.naviAutoMode)
        assertFalse(dayNav.mapDark)

        // Nighttime navigation switches nav & map dark while keeping appDark false
        val nightNav = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_LIGHT,
            systemDark = false,
            navActive = true,
            hourOfDay = 21,
            sdkNightMode = null,
        )
        assertFalse(nightNav.appDark)
        assertTrue(nightNav.navDark)
        assertTrue(nightNav.naviAutoMode)
        assertTrue(nightNav.mapDark)

        // Exiting navigation at night returns mapDark to light
        val nightCruise = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_LIGHT,
            systemDark = false,
            navActive = false,
            hourOfDay = 21,
            sdkNightMode = null,
        )
        assertFalse(nightCruise.appDark)
        assertFalse(nightCruise.mapDark)
    }

    @Test
    fun lightModeRespectsSdkAutoNightOverrideDuringNavigation() {
        // E.g. tunnel or early winter sunset reported by Baidu SDK at 17:00
        val tunnelNav = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_LIGHT,
            systemDark = false,
            navActive = true,
            hourOfDay = 17,
            sdkNightMode = true,
        )
        assertFalse(tunnelNav.appDark)
        assertTrue(tunnelNav.navDark)
        assertTrue(tunnelNav.naviAutoMode)
        assertTrue(tunnelNav.mapDark)

        // Summer daylight reported by Baidu SDK at 18:30
        val brightNav = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_LIGHT,
            systemDark = false,
            navActive = true,
            hourOfDay = 18,
            sdkNightMode = false,
        )
        assertFalse(brightNav.appDark)
        assertFalse(brightNav.navDark)
        assertTrue(brightNav.naviAutoMode)
        assertFalse(brightNav.mapDark)
    }

    @Test
    fun systemModeFollowsSystemAndAppliesNightAntiGlareWhenSystemIsLight() {
        // System dark -> locked dark all day
        val sysDarkDayNav = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_SYSTEM,
            systemDark = true,
            navActive = true,
            hourOfDay = 11,
            sdkNightMode = false,
        )
        assertTrue(sysDarkDayNav.appDark)
        assertTrue(sysDarkDayNav.navDark)
        assertFalse(sysDarkDayNav.naviAutoMode)
        assertTrue(sysDarkDayNav.mapDark)

        // System light at night -> app light, nav dark anti-glare
        val sysLightNightNav = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_SYSTEM,
            systemDark = false,
            navActive = true,
            hourOfDay = 22,
            sdkNightMode = null,
        )
        assertFalse(sysLightNightNav.appDark)
        assertTrue(sysLightNightNav.navDark)
        assertTrue(sysLightNightNav.naviAutoMode)
        assertTrue(sysLightNightNav.mapDark)

        // System light after exiting nav at night -> app & cruise map light
        val sysLightNightCruise = ThemePolicy.resolve(
            mode = ThemePolicy.MODE_SYSTEM,
            systemDark = false,
            navActive = false,
            hourOfDay = 22,
            sdkNightMode = null,
        )
        assertFalse(sysLightNightCruise.appDark)
        assertFalse(sysLightNightCruise.mapDark)
    }
}

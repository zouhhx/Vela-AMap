package com.zouhu.speedlimit.ui.theme

/**
 * Resolves the global UI theme and Baidu navigation / map day-night state from the user's
 * appearance preference.
 *
 * Product rules:
 * - [MODE_DARK]: force dark UI + dark navigation/map all day.
 * - [MODE_LIGHT]: keep app UI light; during navigation, keep day map in daytime and switch
 *   to dark navigation/map at night (18:00–06:00 fallback or Baidu SDK auto day/night).
 * - [MODE_SYSTEM]: follow system dark mode; if the system is light at night, entering
 *   navigation still applies the same night anti-glare fallback.
 */
object ThemePolicy {
    const val MODE_SYSTEM = "system"
    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"

    const val NIGHT_START_HOUR = 18
    const val NIGHT_END_HOUR = 6

    val VALID_MODES = setOf(MODE_SYSTEM, MODE_LIGHT, MODE_DARK)

    /** Normalizes stored values including legacy `"day"` / `"night"` keys. */
    fun normalize(raw: String?): String = when (raw) {
        MODE_LIGHT, "day" -> MODE_LIGHT
        MODE_DARK, "night" -> MODE_DARK
        MODE_SYSTEM -> MODE_SYSTEM
        else -> MODE_SYSTEM
    }

    fun isNightHour(hourOfDay: Int): Boolean {
        val h = ((hourOfDay % 24) + 24) % 24
        return h >= NIGHT_START_HOUR || h < NIGHT_END_HOUR
    }

    fun isAppDark(mode: String, systemDark: Boolean): Boolean = when (normalize(mode)) {
        MODE_DARK -> true
        MODE_LIGHT -> false
        else -> systemDark
    }

    fun resolve(
        mode: String,
        systemDark: Boolean,
        navActive: Boolean,
        hourOfDay: Int,
        sdkNightMode: Boolean? = null,
    ): ResolvedTheme {
        val appDark = isAppDark(mode, systemDark)
        val naviAutoMode = !appDark
        val navDark = if (appDark) {
            true
        } else {
            sdkNightMode ?: isNightHour(hourOfDay)
        }
        val mapDark = if (navActive) navDark else appDark
        return ResolvedTheme(
            appDark = appDark,
            navDark = navDark,
            naviAutoMode = naviAutoMode,
            mapDark = mapDark,
        )
    }
}

data class ResolvedTheme(
    val appDark: Boolean,
    val navDark: Boolean,
    val naviAutoMode: Boolean,
    val mapDark: Boolean,
)

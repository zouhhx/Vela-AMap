package com.zouhu.speedlimit.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.zouhu.speedlimit.R

/**
 * Inter Latin + numeric subset (SIL OFL 1.1) with OpenType tabular figures (`tnum`).
 * CJK glyphs fall back seamlessly to the system sans-serif family.
 */
val SlmFontFamily: FontFamily = FontFamily(
    Font(R.font.inter_extralight, FontWeight.ExtraLight),
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val SlmPlatformStyle = PlatformTextStyle(includeFontPadding = false)

object SlmTypeTokens {
    /** Base style for live-updating numeric telemetry (speed, timers, distances, countdowns). */
    val tabular: TextStyle = TextStyle(
        fontFamily = SlmFontFamily,
        fontFeatureSettings = "tnum",
        platformStyle = SlmPlatformStyle,
    )

    /** Hero numeric readout style (SpeedGauge / AccelGauge) with tight negative tracking and 0.95em line height. */
    fun heroNumber(
        fontSize: TextUnit,
        fontWeight: FontWeight = FontWeight.Light,
    ): TextStyle = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = fontSize,
        lineHeight = if (fontSize.isSp) (fontSize.value * 0.95f).sp else fontSize,
        fontWeight = fontWeight,
        letterSpacing = (-0.04f).em,
        fontFeatureSettings = "tnum",
        platformStyle = SlmPlatformStyle,
    )
}

val SlmTypography: Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 40.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.03f).em,
        fontFeatureSettings = "tnum",
        platformStyle = SlmPlatformStyle,
    ),
    headlineMedium = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.015f).em,
        platformStyle = SlmPlatformStyle,
    ),
    titleMedium = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        platformStyle = SlmPlatformStyle,
    ),
    bodyLarge = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        platformStyle = SlmPlatformStyle,
    ),
    bodyMedium = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        platformStyle = SlmPlatformStyle,
    ),
    labelLarge = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        platformStyle = SlmPlatformStyle,
    ),
    bodySmall = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        platformStyle = SlmPlatformStyle,
    ),
    labelSmall = TextStyle(
        fontFamily = SlmFontFamily,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        platformStyle = SlmPlatformStyle,
    ),
)

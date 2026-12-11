package com.zouhu.speedlimit.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalSlmColors = compositionLocalOf { DarkSlmColors }
val LocalSlmDarkTheme = staticCompositionLocalOf { true }

@Composable
fun SpeedLimitMeterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val target = if (darkTheme) DarkSlmColors else LightSlmColors
    val reducedMotion = rememberReducedMotion()
    val spec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)

    val bg by animateColorAsState(target.bg, spec, label = "themeBg")
    val surface by animateColorAsState(target.surface, spec, label = "themeSurface")
    val surface2 by animateColorAsState(target.surface2, spec, label = "themeSurface2")
    val surface3 by animateColorAsState(target.surface3, spec, label = "themeSurface3")
    val gaugeTrack by animateColorAsState(target.gaugeTrack, spec, label = "themeGaugeTrack")
    val text by animateColorAsState(target.text, spec, label = "themeText")
    val muted by animateColorAsState(target.muted, spec, label = "themeMuted")
    val dim by animateColorAsState(target.dim, spec, label = "themeDim")
    val mint by animateColorAsState(target.mint, spec, label = "themeMint")
    val amber by animateColorAsState(target.amber, spec, label = "themeAmber")
    val red by animateColorAsState(target.red, spec, label = "themeRed")
    val sign by animateColorAsState(target.sign, spec, label = "themeSign")
    val blue by animateColorAsState(target.blue, spec, label = "themeBlue")
    val green by animateColorAsState(target.green, spec, label = "themeGreen")
    val hairline by animateColorAsState(target.hairline, spec, label = "themeHairline")
    val hairlineStrong by animateColorAsState(target.hairlineStrong, spec, label = "themeHairlineStrong")
    val mintDim by animateColorAsState(target.mintDim, spec, label = "themeMintDim")
    val redDim by animateColorAsState(target.redDim, spec, label = "themeRedDim")
    val amberDim by animateColorAsState(target.amberDim, spec, label = "themeAmberDim")
    val greenDim by animateColorAsState(target.greenDim, spec, label = "themeGreenDim")

    val slm = target.copy(
        bg = bg,
        surface = surface,
        surface2 = surface2,
        surface3 = surface3,
        gaugeTrack = gaugeTrack,
        text = text,
        muted = muted,
        dim = dim,
        mint = mint,
        amber = amber,
        red = red,
        sign = sign,
        blue = blue,
        green = green,
        hairline = hairline,
        hairlineStrong = hairlineStrong,
        mintDim = mintDim,
        redDim = redDim,
        amberDim = amberDim,
        greenDim = greenDim,
        signInk = target.signInk,
    )

    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = slm.mint,
            onPrimary = Color.White,
            background = slm.bg,
            onBackground = slm.text,
            surface = slm.surface,
            onSurface = slm.text,
            surfaceVariant = slm.surface2,
            onSurfaceVariant = slm.muted,
            surfaceContainerHigh = slm.surface,
            outline = slm.hairlineStrong,
            error = slm.red,
        )
    } else {
        lightColorScheme(
            primary = slm.mint,
            onPrimary = Color.White,
            background = slm.bg,
            onBackground = slm.text,
            surface = slm.surface,
            onSurface = slm.text,
            surfaceVariant = slm.surface2,
            onSurfaceVariant = slm.muted,
            surfaceContainerHigh = slm.surface,
            outline = slm.hairlineStrong,
            error = slm.red,
        )
    }

    CompositionLocalProvider(
        LocalSlmColors provides slm,
        LocalSlmDarkTheme provides darkTheme,
    ) {
        MaterialTheme(colorScheme = scheme, typography = SlmTypography, content = content)
    }
}

package com.zouhu.speedlimit.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class SlmColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val gaugeTrack: Color,
    val text: Color,
    val muted: Color,
    val dim: Color,
    val mint: Color,
    val amber: Color,
    val red: Color,
    val sign: Color,
    val blue: Color,
    val green: Color,
    val mapBg: Color,
    val mapRoad: Color,
    val mapRoad2: Color,
    val mapPark: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val mintDim: Color,
    val redDim: Color,
    val amberDim: Color,
    val greenDim: Color,
    /** Numeral ink printed on the white speed-limit sign face (theme-invariant). */
    val signInk: Color,
) {
    /** Semantic alias for the primary brand accent (currently iOS system blue, kept alongside `mint` for compatibility). */
    val accent: Color get() = mint

    /** Subtle tinted fill for accent badges, active pills, and recommended lane highlights. */
    val accentDim: Color get() = mintDim
}

val DarkSlmColors = SlmColors(
    bg = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    surface2 = Color(0xFF2C2C2E),
    surface3 = Color(0xFF3A3A3C),
    gaugeTrack = Color(0xFF1F1F21),
    text = Color(0xFFFFFFFF),
    muted = Color(0xFF98989D),
    dim = Color(0xFF7C7C80),
    mint = Color(0xFF0A84FF),
    amber = Color(0xFFFF9F0A),
    red = Color(0xFFFF453A),
    sign = Color(0xFFFF3B30),
    blue = Color(0xFF64D2FF),
    green = Color(0xFF30D158),
    mapBg = Color(0xFF0A0A0C),
    mapRoad = Color(0xFF2C2C2E),
    mapRoad2 = Color(0xFF232325),
    mapPark = Color(0xFF1C2A1E),
    hairline = Color.White.copy(alpha = 0.10f),
    hairlineStrong = Color.White.copy(alpha = 0.18f),
    mintDim = Color(0xFF0A84FF).copy(alpha = 0.16f),
    redDim = Color(0xFFFF453A).copy(alpha = 0.18f),
    amberDim = Color(0xFFFF9F0A).copy(alpha = 0.18f),
    greenDim = Color(0xFF30D158).copy(alpha = 0.18f),
    signInk = Color(0xFF1A1C20),
)

val LightSlmColors = SlmColors(
    bg = Color(0xFFF2F2F7),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF2F2F7),
    surface3 = Color(0xFFE5E5EA),
    gaugeTrack = Color(0xFFD1D1D8),
    text = Color(0xFF000000),
    muted = Color(0xFF6E6E73),
    dim = Color(0xFF84848A),
    mint = Color(0xFF007AFF),
    amber = Color(0xFFFF9500),
    red = Color(0xFFFF3B30),
    sign = Color(0xFFFF3B30),
    blue = Color(0xFF32ADE6),
    green = Color(0xFF34C759),
    mapBg = Color(0xFFE8E8ED),
    mapRoad = Color(0xFFC7C7CC),
    mapRoad2 = Color(0xFFD8D8DC),
    mapPark = Color(0xFFDCE8DC),
    hairline = Color.Black.copy(alpha = 0.06f),
    hairlineStrong = Color.Black.copy(alpha = 0.12f),
    mintDim = Color(0xFF007AFF).copy(alpha = 0.10f),
    redDim = Color(0xFFFF3B30).copy(alpha = 0.12f),
    amberDim = Color(0xFFFF9500).copy(alpha = 0.12f),
    greenDim = Color(0xFF34C759).copy(alpha = 0.12f),
    signInk = Color(0xFF1A1C20),
)

package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.data.nav.AmapNavSource
import com.zouhu.speedlimit.domain.model.NavPoint

/**
 * Debug-only configuration & public landmark presets for AMap `NaviType.EMULATOR` testing.
 *
 * Keeps route definitions and origin fallback rules pure so JVM tests in `app/src/testDebug/`
 * can verify clamping, preset validity, and indoor fallback behavior directly.
 */
object AmapEmulatorConfig {
    const val DEFAULT_SPEED_KMH = AmapNavSource.DEFAULT_EMULATOR_SPEED_KMH
    val SPEED_PRESETS: List<Int> = listOf(60, 80, 100, 120)

    /** Driving pitch comparison presets (`58°` production default vs `45°` legacy / `62°` steep). */
    const val DEFAULT_TILT_DEG = 58
    val TILT_PRESETS: List<Int> = listOf(45, 58, 62)

    fun clampTilt(tiltDeg: Int): Int = tiltDeg.coerceIn(0, 74)

    fun formatCrossProbeSummary(probe: AmapNavSource.CrossProbeSnapshot): String {
        val total = probe.modelShowCount + probe.realShowCount
        if (total == 0) return "路口图: 未触发"
        val parts = buildList {
            if (probe.modelShowCount > 0) {
                val kb = (probe.lastModelBytes + 512) / 1024
                add("3D×${probe.modelShowCount}(${kb}KB)")
            }
            if (probe.realShowCount > 0) {
                add("实景×${probe.realShowCount}(${probe.lastRealWidth}×${probe.lastRealHeight})")
            }
        }
        val activeTag = when (probe.activeKind) {
            "model" -> " · 3D显示中"
            "real" -> " · 实景显示中"
            else -> ""
        }
        return "路口图: ${parts.joinToString(" / ")}$activeTag"
    }

    /** Public landmark WGS-84 fallback used when indoors with no live GPS fix. */
    val INDOOR_FALLBACK_WGS84 = NavPoint(lat = 32.0415, lng = 118.7841)
    const val INDOOR_FALLBACK_LABEL = "南京新街口（室内默认起点）"

    data class PresetRoute(
        val id: String,
        val title: String,
        val subtitle: String,
        val startGcj02: NavPoint,
        val endGcj02: NavPoint,
        val endName: String,
    )

    /** Public landmark GCJ-02 routes for 1-tap indoor emulator verification. */
    val PRESET_ROUTES: List<PresetRoute> = listOf(
        PresetRoute(
            id = "nj_expressway",
            title = "新街口 → 南京南站",
            subtitle = "城市快速路 · 车道与测速点",
            startGcj02 = NavPoint(lat = 32.0418, lng = 118.7841),
            endGcj02 = NavPoint(lat = 31.9688, lng = 118.7980),
            endName = "南京南站",
        ),
        PresetRoute(
            id = "nj_airport",
            title = "南京南站 → 禄口机场",
            subtitle = "机场高速 · 长段巡航与限速",
            startGcj02 = NavPoint(lat = 31.9688, lng = 118.7980),
            endGcj02 = NavPoint(lat = 31.7420, lng = 118.8620),
            endName = "南京禄口国际机场",
        ),
        PresetRoute(
            id = "sh_pudong",
            title = "人民广场 → 浦东机场",
            subtitle = "高架与高速 · 多岔口引导",
            startGcj02 = NavPoint(lat = 31.2304, lng = 121.4737),
            endGcj02 = NavPoint(lat = 31.1443, lng = 121.8083),
            endName = "上海浦东国际机场",
        ),
    )

    fun clampSpeed(speedKmh: Int): Int = AmapNavSource.clampEmulatorSpeed(speedKmh)

    data class EffectiveOrigin(
        val pointWgs84: NavPoint,
        val liveGps: Boolean,
        val label: String,
    )

    fun resolveOrigin(
        hasLivePosition: Boolean,
        liveLat: Double,
        liveLng: Double,
    ): EffectiveOrigin = if (
        hasLivePosition &&
        liveLat.isFinite() &&
        liveLng.isFinite() &&
        (liveLat != 0.0 || liveLng != 0.0)
    ) {
        EffectiveOrigin(
            pointWgs84 = NavPoint(liveLat, liveLng),
            liveGps = true,
            label = "当前定位",
        )
    } else {
        EffectiveOrigin(
            pointWgs84 = INDOOR_FALLBACK_WGS84,
            liveGps = false,
            label = INDOOR_FALLBACK_LABEL,
        )
    }
}

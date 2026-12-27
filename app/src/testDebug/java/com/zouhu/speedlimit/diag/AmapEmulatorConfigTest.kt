package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.data.nav.AmapNavSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapEmulatorConfigTest {
    @Test
    fun `resolveOrigin prefers live GPS and falls back indoors`() {
        val live = AmapEmulatorConfig.resolveOrigin(
            hasLivePosition = true,
            liveLat = 31.2304,
            liveLng = 121.4737,
        )
        assertTrue(live.liveGps)
        assertEquals(31.2304, live.pointWgs84.lat, 1e-6)
        assertEquals(121.4737, live.pointWgs84.lng, 1e-6)

        val indoor = AmapEmulatorConfig.resolveOrigin(
            hasLivePosition = false,
            liveLat = 0.0,
            liveLng = 0.0,
        )
        assertFalse(indoor.liveGps)
        assertEquals(AmapEmulatorConfig.INDOOR_FALLBACK_WGS84, indoor.pointWgs84)
    }

    @Test
    fun `preset routes carry valid coordinates and speeds clamp safely`() {
        assertTrue(AmapEmulatorConfig.PRESET_ROUTES.isNotEmpty())
        AmapEmulatorConfig.PRESET_ROUTES.forEach { r ->
            assertTrue(r.startGcj02.lat in -90.0..90.0 && r.startGcj02.lng in -180.0..180.0)
            assertTrue(r.endGcj02.lat in -90.0..90.0 && r.endGcj02.lng in -180.0..180.0)
            assertTrue(r.endName.isNotBlank())
        }
        assertEquals(30, AmapEmulatorConfig.clampSpeed(10))
        assertEquals(80, AmapEmulatorConfig.clampSpeed(80))
        assertEquals(150, AmapEmulatorConfig.clampSpeed(220))
    }

    @Test
    fun `tilt presets clamp safely and cross probe summary formats redacted counts`() {
        assertEquals(58, AmapEmulatorConfig.DEFAULT_TILT_DEG)
        assertEquals(listOf(45, 58, 62), AmapEmulatorConfig.TILT_PRESETS)
        assertEquals(0, AmapEmulatorConfig.clampTilt(-10))
        assertEquals(58, AmapEmulatorConfig.clampTilt(58))
        assertEquals(74, AmapEmulatorConfig.clampTilt(90))

        assertEquals(
            "路口图: 未触发",
            AmapEmulatorConfig.formatCrossProbeSummary(AmapNavSource.CrossProbeSnapshot()),
        )
        assertEquals(
            "路口图: 3D×2(14KB) · 3D显示中",
            AmapEmulatorConfig.formatCrossProbeSummary(
                AmapNavSource.CrossProbeSnapshot(
                    activeKind = "model",
                    modelShowCount = 2,
                    lastModelBytes = 14_300,
                ),
            ),
        )
        assertEquals(
            "路口图: 3D×1(8KB) / 实景×1(400×260)",
            AmapEmulatorConfig.formatCrossProbeSummary(
                AmapNavSource.CrossProbeSnapshot(
                    activeKind = "none",
                    modelShowCount = 1,
                    realShowCount = 1,
                    lastModelBytes = 8_192,
                    lastRealWidth = 400,
                    lastRealHeight = 260,
                ),
            ),
        )
    }
}

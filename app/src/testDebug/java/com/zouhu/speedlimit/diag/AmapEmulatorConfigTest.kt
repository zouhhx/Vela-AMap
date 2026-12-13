package com.zouhu.speedlimit.diag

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
}

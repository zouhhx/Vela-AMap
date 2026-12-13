package com.zouhu.speedlimit.data.nav

import com.amap.api.navi.enums.NaviType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapNavSourcePolicyTest {
    @Test
    fun `release builds strictly force GPS even if emulator is requested`() {
        val plan = AmapNavSource.resolveNaviStartPlan(
            debugBuild = false,
            emulatorRequested = true,
            requestedSpeedKmh = 90,
        )
        assertEquals(NaviType.GPS, plan.naviType)
        assertNull(plan.emulatorSpeedKmh)
    }

    @Test
    fun `debug builds allow EMULATOR with clamped speed`() {
        val low = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = true,
            requestedSpeedKmh = 5,
        )
        assertEquals(NaviType.EMULATOR, low.naviType)
        assertEquals(AmapNavSource.EMULATOR_MIN_SPEED_KMH, low.emulatorSpeedKmh)

        val normal = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = true,
            requestedSpeedKmh = 80,
        )
        assertEquals(NaviType.EMULATOR, normal.naviType)
        assertEquals(80, normal.emulatorSpeedKmh)

        val high = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = true,
            requestedSpeedKmh = 300,
        )
        assertEquals(NaviType.EMULATOR, high.naviType)
        assertEquals(AmapNavSource.EMULATOR_MAX_SPEED_KMH, high.emulatorSpeedKmh)
    }

    @Test
    fun `debug GPS request stays on NaviType GPS`() {
        val plan = AmapNavSource.resolveNaviStartPlan(
            debugBuild = true,
            emulatorRequested = false,
            requestedSpeedKmh = 80,
        )
        assertEquals(NaviType.GPS, plan.naviType)
        assertNull(plan.emulatorSpeedKmh)
    }

    @Test
    fun `route callback guard isolates idle main nav source from emulator planning`() {
        assertFalse(AmapNavSource.shouldConsumeRouteCallback(planInFlight = false, guideActive = false))
        assertTrue(AmapNavSource.shouldConsumeRouteCallback(planInFlight = true, guideActive = false))
        assertTrue(AmapNavSource.shouldConsumeRouteCallback(planInFlight = false, guideActive = true))
        assertTrue(AmapNavSource.shouldConsumeRouteCallback(planInFlight = true, guideActive = true))
    }
}

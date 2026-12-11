package com.zouhu.speedlimit.ui.screen

import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.ui.CruiseUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch B: first-expand smoothness gates (deferred Navi SDK init, MapChrome pre-warm, shell isolation). */
class MapExpandPolicyTest {

    @Test
    fun `navi init stays deferred during first expand spring until settled`() {
        // Home idle
        assertFalse(
            shouldTriggerNaviInit(
                mapExpanded = false,
                mapSettled = false,
                showSearch = false,
                navActive = false,
            ),
        )
        // Mid-flight first expand spring: must NOT run BaiduNaviManager.init() on Frame 0
        assertFalse(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = false,
                showSearch = false,
                navActive = false,
            ),
        )
        // Expand spring settled: safe to initialize Navi SDK quietly
        assertTrue(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = true,
                showSearch = false,
                navActive = false,
            ),
        )
    }

    @Test
    fun `early search tap or active nav triggers navi init even before map settles`() {
        assertTrue(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = false,
                showSearch = true,
                navActive = false,
            ),
        )
        assertTrue(
            shouldTriggerNaviInit(
                mapExpanded = true,
                mapSettled = false,
                showSearch = false,
                navActive = true,
            ),
        )
    }

    @Test
    fun `MapChrome mounts lazily after prewarm or immediately on instant tap`() {
        // Cold start Frame 0: not mounted (zero cold-start cost)
        val coldVisible = isMapChromeVisible(mapExpanded = false, chromeAlpha = 0f)
        assertFalse(coldVisible)
        assertFalse(shouldMountMapChrome(chromeVisible = coldVisible, prewarmed = false))

        // Instant tap right after cold start (before prewarm timer fires): mounted & visible immediately
        val instantTapVisible = isMapChromeVisible(mapExpanded = true, chromeAlpha = 0f)
        assertTrue(instantTapVisible)
        assertTrue(shouldMountMapChrome(chromeVisible = instantTapVisible, prewarmed = false))

        // Idle home after prewarm delay: mounted off-layout, not visible
        assertTrue(shouldMountMapChrome(chromeVisible = false, prewarmed = true))

        // Collapsing fade-out tail stays visible until alpha reaches 0
        assertTrue(isMapChromeVisible(mapExpanded = false, chromeAlpha = 0.25f))
        assertFalse(isMapChromeVisible(mapExpanded = false, chromeAlpha = 0.0005f))
    }

    @Test
    fun `CruiseShellSettings ignores 1Hz telemetry updates and reacts only to shell config`() {
        val base = CruiseUiState(
            speedKmh = 0,
            limit = 60,
            latitude = 31.2300,
            longitude = 121.4700,
            showSpeed = false,
            cameraAhead = false,
            overSpeed = OverSpeedState.NORMAL,
        )
        val driving = base.copy(
            speedKmh = 82,
            limit = 80,
            latitude = 31.2355,
            longitude = 121.4788,
            showSpeed = true,
            cameraAhead = true,
            cameraType = CameraType.SPEED,
            overSpeed = OverSpeedState.OVER,
        )
        assertEquals(CruiseShellSettings.from(base), CruiseShellSettings.from(driving))

        val trafficToggled = driving.copy(mapTrafficEnabled = true)
        assertNotEquals(CruiseShellSettings.from(driving), CruiseShellSettings.from(trafficToggled))
    }
}

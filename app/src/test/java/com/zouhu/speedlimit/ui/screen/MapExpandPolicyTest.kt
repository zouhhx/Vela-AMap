package com.zouhu.speedlimit.ui.screen

import com.amap.api.maps.AMap
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavEta
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.ui.CruiseUiState
import com.zouhu.speedlimit.ui.nav.PlanPhase
import com.zouhu.speedlimit.ui.nav.PreviewRevealState
import com.zouhu.speedlimit.ui.nav.resolvePreviewRevealState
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

    @Test
    fun `CruiseShellNavState ignores 1Hz guidance ticks and reacts only to route or fullView changes`() {
        val routeA = listOf(NavPoint(31.23, 121.47), NavPoint(31.24, 121.48))
        val tick1 = NavUiState(
            navState = NavState.TURN,
            speedKmh = 48,
            speedLimit = 60,
            turn = NavTurn(490, "中山路", NavManeuver.RIGHT),
            eta = NavEta(remainingSec = 600, distanceM = 5_000, arrivalEpoch = 1_700_000_600_000L),
            camera = NavCamera(CameraType.SPEED, 320, 60),
            route = routeA,
            fullView = false,
        )
        val tick2 = tick1.copy(
            speedKmh = 52,
            speedLimit = 80,
            turn = NavTurn(475, "中山路", NavManeuver.RIGHT),
            eta = NavEta(remainingSec = 599, distanceM = 4_985, arrivalEpoch = 1_700_000_599_000L),
            camera = NavCamera(CameraType.SPEED, 305, 60),
        )
        assertEquals(CruiseShellNavState.from(tick1), CruiseShellNavState.from(tick2))

        val overview = tick2.copy(fullView = true)
        assertNotEquals(CruiseShellNavState.from(tick2), CruiseShellNavState.from(overview))

        val rerouted = tick2.copy(route = listOf(NavPoint(31.23, 121.47), NavPoint(31.25, 121.49)))
        assertNotEquals(CruiseShellNavState.from(tick2), CruiseShellNavState.from(rerouted))
    }

    @Test
    fun `CruiseLayer stays visible through exit fade and hides once fully expanded`() {
        assertTrue(isCruiseLayerVisible(mapExpanded = false, cruiseAlpha = 1f))
        assertTrue(isCruiseLayerVisible(mapExpanded = false, cruiseAlpha = 0f))
        assertTrue(isCruiseLayerVisible(mapExpanded = true, cruiseAlpha = 0.25f))
        assertFalse(isCruiseLayerVisible(mapExpanded = true, cruiseAlpha = 0.0005f))
    }

    @Test
    fun `shouldRestoreHomeCamera skips animation when user did not move map`() {
        assertFalse(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM + 0.03f,
                currentTilt = 0f,
                currentBearing = 359.6f,
                currentLat = 31.23000,
                currentLng = 121.47000,
                targetLat = 31.23005,
                targetLng = 121.47005,
            ),
        )
        // Zoomed away
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = 14.5f,
                currentTilt = 0f,
                currentBearing = 0f,
                currentLat = 31.23000,
                currentLng = 121.47000,
                targetLat = 31.23000,
                targetLng = 121.47000,
            ),
        )
        // Rotated away
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM,
                currentTilt = 0f,
                currentBearing = 12f,
                currentLat = 31.23000,
                currentLng = 121.47000,
                targetLat = 31.23000,
                targetLng = 121.47000,
            ),
        )
        // Panned far away (> 25 m)
        assertTrue(
            shouldRestoreHomeCamera(
                currentZoom = MAP_DEFAULT_ZOOM,
                currentTilt = 0f,
                currentBearing = 0f,
                currentLat = 31.23200,
                currentLng = 121.47000,
                targetLat = 31.23000,
                targetLng = 121.47000,
            ),
        )
    }

    @Test
    fun `resolveDesiredTraffic avoids toggling traffic layer mid-transition`() {
        // Mid-expand (neither settled expanded nor settled home): preserve previous off state
        assertFalse(
            resolveDesiredTraffic(
                trafficEnabled = true,
                interactive = false,
                homeSettled = false,
                navActive = false,
                preview = false,
                lastApplied = false,
            ),
        )
        // Settled expanded: enable traffic
        assertTrue(
            resolveDesiredTraffic(
                trafficEnabled = true,
                interactive = true,
                homeSettled = false,
                navActive = false,
                preview = false,
                lastApplied = false,
            ),
        )
        // Mid-collapse: preserve previous on state until settled home
        assertTrue(
            resolveDesiredTraffic(
                trafficEnabled = true,
                interactive = false,
                homeSettled = false,
                navActive = false,
                preview = false,
                lastApplied = true,
            ),
        )
        // Settled home: turn off cleanly
        assertFalse(
            resolveDesiredTraffic(
                trafficEnabled = true,
                interactive = false,
                homeSettled = true,
                navActive = false,
                preview = false,
                lastApplied = true,
            ),
        )
    }

    @Test
    fun `shouldUseContinuousMapRender boosts only during active drag, fling, or camera animation`() {
        // Home idle & expanded idle: must stay WHEN_DIRTY (no background GPU spin)
        assertFalse(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = false,
            ),
        )
        assertFalse(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = true,
                navActive = false,
            ),
        )
        // Finger down / drag on expanded map: boost ON
        assertTrue(
            shouldUseContinuousMapRender(
                touchActive = true,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = true,
                navActive = false,
            ),
        )
        // Post-lift inertial fling (touchActive=false, cameraMoving=true): keep boost ON
        assertTrue(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = true,
                cameraAnimating = false,
                interactive = true,
                navActive = false,
            ),
        )
        // Explicit camera animation (recenter / collapse restore): boost ON even while collapsing
        assertTrue(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = true,
                interactive = false,
                navActive = false,
            ),
        )
        // Route preview initial tile settle behind placeholder cover: boost ON until ready/timeout
        assertTrue(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = true,
                navActive = false,
                previewSettling = true,
            ),
        )
        // Cross-mode two-phase style switch behind frozen cover: boost ON so GL drains both phases
        assertTrue(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = false,
                styleSwitching = true,
            ),
        )
        // VSync driving interpolation: boost ON while actively navigating, OFF outside navigation
        assertTrue(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = true,
                drivingInterpolating = true,
            ),
        )
        assertFalse(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = false,
                drivingInterpolating = true,
            ),
        )
        // Browse/cruise blue-dot interpolation (CE-019): boost ON only outside navigation
        assertTrue(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = false,
                browseMarkerInterpolating = true,
            ),
        )
        assertFalse(
            shouldUseContinuousMapRender(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = true,
                browseMarkerInterpolating = true,
            ),
        )
    }

    @Test
    fun `resolveContinuousRenderFps caps home-only dot glide to 60 fps and keeps 120 fps for gestures and nav`() {
        // Home mini-map dot glide only -> 60 fps power-friendly cap
        assertEquals(
            60,
            resolveContinuousRenderFps(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = false,
                browseMarkerInterpolating = true,
            ),
        )
        // Home mini-map dot + lockstep browse camera glide -> stays capped at 60 fps even when
        // programmatic moveCamera flips cameraMoving=true (CE-025).
        assertEquals(
            60,
            resolveContinuousRenderFps(
                touchActive = false,
                cameraMoving = true,
                cameraAnimating = false,
                interactive = false,
                navActive = false,
                browseMarkerInterpolating = true,
            ),
        )
        // Explicit collapse restore animation on home mini-map -> full 120 fps
        assertEquals(
            120,
            resolveContinuousRenderFps(
                touchActive = false,
                cameraMoving = true,
                cameraAnimating = true,
                interactive = false,
                navActive = false,
                browseMarkerInterpolating = true,
            ),
        )
        // Expanded browse map dot + camera glide -> full 120 fps
        assertEquals(
            120,
            resolveContinuousRenderFps(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = true,
                navActive = false,
                browseMarkerInterpolating = true,
            ),
        )
        // Active touch / camera animation / navigation -> full 120 fps
        assertEquals(
            120,
            resolveContinuousRenderFps(
                touchActive = true,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = false,
                browseMarkerInterpolating = true,
            ),
        )
        assertEquals(
            120,
            resolveContinuousRenderFps(
                touchActive = false,
                cameraMoving = false,
                cameraAnimating = false,
                interactive = false,
                navActive = true,
                drivingInterpolating = true,
            ),
        )
    }

    @Test
    fun `shouldScheduleHomeEdgeSnapshot suppresses mid-drive readbacks and restores cleanly when settled`() {
        // Settled idle home mini-map -> allow snapshot
        assertTrue(
            shouldScheduleHomeEdgeSnapshot(
                active = true,
                detail = false,
                homeSettled = true,
                navActive = false,
                preview = false,
                paused = false,
                cameraMoving = false,
                cameraAnimating = false,
                browseCameraFollowing = false,
                firstFrame = true,
                hasPositionOrRevealed = true,
            ),
        )
        // Active browse camera following on home mini-map -> suppress GL readback
        assertFalse(
            shouldScheduleHomeEdgeSnapshot(
                active = true,
                detail = false,
                homeSettled = true,
                navActive = false,
                preview = false,
                paused = false,
                cameraMoving = false,
                cameraAnimating = false,
                browseCameraFollowing = true,
                firstFrame = true,
                hasPositionOrRevealed = true,
            ),
        )
        // Paused (search/page switch/background), expanded, animating, or camera still moving -> suppress
        assertFalse(
            shouldScheduleHomeEdgeSnapshot(
                active = true,
                detail = false,
                homeSettled = true,
                navActive = false,
                preview = false,
                paused = true,
                cameraMoving = false,
                cameraAnimating = false,
                browseCameraFollowing = false,
                firstFrame = true,
                hasPositionOrRevealed = true,
            ),
        )
        assertFalse(
            shouldScheduleHomeEdgeSnapshot(
                active = true,
                detail = true,
                homeSettled = false,
                navActive = false,
                preview = false,
                paused = false,
                cameraMoving = false,
                cameraAnimating = false,
                browseCameraFollowing = false,
                firstFrame = true,
                hasPositionOrRevealed = true,
            ),
        )
        assertFalse(
            shouldScheduleHomeEdgeSnapshot(
                active = true,
                detail = false,
                homeSettled = true,
                navActive = false,
                preview = false,
                paused = false,
                cameraMoving = true,
                cameraAnimating = false,
                browseCameraFollowing = false,
                firstFrame = true,
                hasPositionOrRevealed = true,
            ),
        )
        assertFalse(
            shouldScheduleHomeEdgeSnapshot(
                active = true,
                detail = false,
                homeSettled = true,
                navActive = false,
                preview = false,
                paused = false,
                cameraMoving = false,
                cameraAnimating = true,
                browseCameraFollowing = false,
                firstFrame = true,
                hasPositionOrRevealed = true,
            ),
        )
    }

    @Test
    fun `AmapMapStyle resolves offline custom light and dark assets plus built-in styles`() {
        assertEquals(AmapMapStyle.STYLE_VELORA, AmapMapStyle.normalize(null))
        assertEquals(AmapMapStyle.STYLE_VELORA, AmapMapStyle.normalize("unknown"))
        assertEquals(AmapMapStyle.STYLE_NAVI, AmapMapStyle.normalize("navi"))

        val lightBrowse = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = false, navActive = false)
        assertEquals("map_styles/velora_light", lightBrowse.customAssetDir)
        assertEquals(AMap.MAP_TYPE_NORMAL, lightBrowse.customMapType)

        val lightNavi = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = false, navActive = true)
        assertEquals("map_styles/velora_light", lightNavi.customAssetDir)
        assertEquals(AMap.MAP_TYPE_NORMAL, lightNavi.customMapType)
        assertEquals(lightBrowse.signature, lightNavi.signature)

        val darkBrowse = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = true, navActive = false)
        assertEquals("map_styles/velora_dark", darkBrowse.customAssetDir)
        assertEquals(AMap.MAP_TYPE_NIGHT, darkBrowse.mapType)
        assertEquals(AMap.MAP_TYPE_NORMAL, darkBrowse.customMapType)

        val darkNavi = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = true, navActive = true)
        assertEquals(null, darkNavi.customAssetDir)
        assertEquals(AMap.MAP_TYPE_NAVI_NIGHT, darkNavi.mapType)
        assertEquals(AMap.MAP_TYPE_NAVI_NIGHT, darkNavi.effectiveEngineMapType)

        val builtInNavi = AmapMapStyle.resolve(AmapMapStyle.STYLE_NAVI, darkMap = false, navActive = false)
        assertEquals(null, builtInNavi.customAssetDir)
        assertEquals(AMap.MAP_TYPE_NAVI, builtInNavi.mapType)

        val builtInStd = AmapMapStyle.resolve(AmapMapStyle.STYLE_STANDARD, darkMap = true, navActive = false)
        assertEquals(null, builtInStd.customAssetDir)
        assertEquals(AMap.MAP_TYPE_NIGHT, builtInStd.mapType)

        val builtInNaviNight = AmapMapStyle.resolve(AmapMapStyle.STYLE_NAVI, darkMap = true, navActive = false)
        assertEquals(null, builtInNaviNight.customAssetDir)
        assertEquals(AMap.MAP_TYPE_NAVI_NIGHT, builtInNaviNight.mapType)

        val builtInStdDay = AmapMapStyle.resolve(AmapMapStyle.STYLE_STANDARD, darkMap = false, navActive = false)
        assertEquals(AMap.MAP_TYPE_NORMAL, builtInStdDay.mapType)

        val builtInStdNav = AmapMapStyle.resolve(AmapMapStyle.STYLE_STANDARD, darkMap = false, navActive = true)
        assertEquals(AMap.MAP_TYPE_NAVI, builtInStdNav.mapType)

        assertEquals(
            listOf(
                AmapMapStyle.STYLE_VELORA to "极简自定义",
                AmapMapStyle.STYLE_STANDARD to "高德标准",
                AmapMapStyle.STYLE_NAVI to "高德导航",
            ),
            AmapMapStyle.OPTIONS.map { it.id to it.menuLabel },
        )
    }

    @Test
    fun `style popover closes automatically whenever map chrome becomes inactive`() {
        assertTrue(resolveStyleMenuOpen(currentlyOpen = true, chromeActive = true))
        assertFalse(resolveStyleMenuOpen(currentlyOpen = true, chromeActive = false))
        assertFalse(resolveStyleMenuOpen(currentlyOpen = false, chromeActive = true))
        assertFalse(resolveStyleMenuOpen(currentlyOpen = false, chromeActive = false))
    }

    @Test
    fun `AmapMapStyle keeps Velora browse-to-nav transitions single-phase and uses two-phase across engine modes`() {
        val veloraLight = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = false, navActive = false)
        val veloraDark = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = true, navActive = false)
        val veloraLightNavi = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = false, navActive = true)
        val veloraDarkNavi = AmapMapStyle.resolve(AmapMapStyle.STYLE_VELORA, darkMap = true, navActive = true)
        val stdDay = AmapMapStyle.resolve(AmapMapStyle.STYLE_STANDARD, darkMap = false, navActive = false)
        val stdNight = AmapMapStyle.resolve(AmapMapStyle.STYLE_STANDARD, darkMap = true, navActive = false)
        val builtInNavi = AmapMapStyle.resolve(AmapMapStyle.STYLE_NAVI, darkMap = false, navActive = false)

        // Fresh view cold start (previous == null): single-step
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(null, veloraLight))
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(null, veloraLightNavi))

        // Same-mode custom transitions stay single-step
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraLight, veloraDark))
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraDark, veloraLight))
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraLight, veloraLightNavi))
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraLightNavi, veloraLight))
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(stdDay, veloraLight))

        // Night nav uses built-in MAP_TYPE_NAVI_NIGHT: single-step on entry, two-phase behind
        // frozen-frame cover when exiting back to custom MAP_TYPE_NORMAL so AMap's native C++
        // mode reload never clobbers the custom style and standard-map frames stay invisible.
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraLight, veloraDarkNavi))
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraDark, veloraDarkNavi))
        assertTrue(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraDarkNavi, veloraLight))
        assertTrue(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraDarkNavi, veloraDark))

        // Built-in NIGHT or NAVI -> custom NORMAL: underlying engine mapType differs -> two-phase
        assertTrue(AmapMapStyle.needsTwoPhaseStyleSwitch(stdNight, veloraDark))
        assertTrue(AmapMapStyle.needsTwoPhaseStyleSwitch(builtInNavi, veloraLight))

        // Switching to built-in styles (disabling custom): single-step
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraLight, stdDay))
        assertFalse(AmapMapStyle.needsTwoPhaseStyleSwitch(veloraLight, builtInNavi))
    }

    @Test
    fun `resolvePreviewRevealState keeps neutral placeholder until both route and tiles are ready`() {
        // Still planning (even if stale route lingered): LOADING
        assertEquals(
            PreviewRevealState.LOADING,
            resolvePreviewRevealState(planPhase = PlanPhase.PLANNING, hasRoute = false, previewMapReady = false),
        )
        assertEquals(
            PreviewRevealState.LOADING,
            resolvePreviewRevealState(planPhase = PlanPhase.PLANNING, hasRoute = true, previewMapReady = true),
        )
        // Route arrived, map tiles still settling: LOADING
        assertEquals(
            PreviewRevealState.LOADING,
            resolvePreviewRevealState(planPhase = PlanPhase.IDLE, hasRoute = true, previewMapReady = false),
        )
        // Both route and initial tiles ready: READY
        assertEquals(
            PreviewRevealState.READY,
            resolvePreviewRevealState(planPhase = PlanPhase.IDLE, hasRoute = true, previewMapReady = true),
        )
        // Failed or no position: ERROR (never stuck in LOADING)
        assertEquals(
            PreviewRevealState.ERROR,
            resolvePreviewRevealState(planPhase = PlanPhase.FAILED, hasRoute = false, previewMapReady = false),
        )
        assertEquals(
            PreviewRevealState.ERROR,
            resolvePreviewRevealState(planPhase = PlanPhase.NO_POSITION, hasRoute = false, previewMapReady = false),
        )
    }

    @Test
    fun `isMapEdgeReady never blocks cold-start home mini-map, preview, nav, or expanded map`() {
        // Corner mini-map blends via zero-latency MapFeatherCurtains while MapEdgeBlur fades in
        // independently -> never block initial reveal waiting on getMapScreenShot.
        assertTrue(
            isMapEdgeReady(
                sdkInt = 34,
                preview = false,
                navActive = false,
                loadStatic = false,
                hasSnapshot = false,
            ),
        )
        assertTrue(isMapEdgeReady(sdkInt = 34, preview = true, navActive = false, loadStatic = true, hasSnapshot = false))
        assertTrue(isMapEdgeReady(sdkInt = 34, preview = false, navActive = true, loadStatic = true, hasSnapshot = false))
        assertTrue(isMapEdgeReady(sdkInt = 30, preview = false, navActive = false, loadStatic = false, hasSnapshot = false))
    }

    @Test
    fun `shouldConsumeNavRecenterTrigger consumes each recenter tap exactly once`() {
        assertFalse(shouldConsumeNavRecenterTrigger(currentKey = 0, lastHandledKey = 0))
        assertTrue(shouldConsumeNavRecenterTrigger(currentKey = 1, lastHandledKey = 0))
        // After consuming key 1, subsequent recompositions/ticks must NOT re-trigger recenter.
        assertFalse(shouldConsumeNavRecenterTrigger(currentKey = 1, lastHandledKey = 1))
        assertTrue(shouldConsumeNavRecenterTrigger(currentKey = 2, lastHandledKey = 1))
    }
}

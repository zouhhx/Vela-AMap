package com.zouhu.speedlimit.data.nav

import android.os.Bundle
import com.baidu.mapapi.map.BMThemeMode
import com.baidu.mapapi.map.TextureMapView
import com.baidu.mapsdkplatform.comapi.commonutils.DayNightModeManager
import com.baidu.navisdk.adapter.BaiduNaviManagerFactory
import com.baidu.navisdk.adapter.IBNOuterSettingParams
import com.baidu.navisdk.comapi.mapcontrol.BNMapController
import com.baidu.navisdk.comapi.mapcontrol.NavMapManager
import com.baidu.navisdk.comapi.mapcontrol.NavMapModeManager
import com.baidu.navisdk.comapi.routeguide.BNRouteGuider
import com.baidu.navisdk.ui.routeguide.fsm.RouteGuideFSM
import com.baidu.platform.comapi.map.MapController

/**
 * Controls the *shared* Baidu map engine that both the map-SDK view and the navi engine
 * render into.
 *
 * Confirmed on device (2026-11-15/16):
 *  - Navigation switches the engine into a "nav scene": tilted camera, navi palette,
 *    highlighted route layer and the navi car logo. `onDestroy(false)` does not undo it,
 *    so the cruise map (and the home corner map) kept rendering the nav scene — dark,
 *    with a leftover green route and the car cursor.
 *  - The palette is ours to choose via [BNMapController.setDayNightMode]; the SDK's own
 *    day/night logic re-decides by wall-clock time unless we re-assert.
 *  - `onDestroy(false)` does NOT remove the route/alternative-route/comparison layers
 *    either (confirmed 2026-11-17: the route survived an explicit exit). Those are engine
 *    layers, so they must be cleared here and the layer mode returned to BROWSE_MAP.
 */
object MapSceneController {
    // com.baidu.navisdk.comapi.mapcontrol.MapParams.Const.MapStyleMode
    private const val STYLE_MAP_DAY = 2
    private const val STYLE_MAP_NIGHT = 3
    private const val STYLE_NAV_DAY = 4
    private const val STYLE_NAV_NIGHT = 5

    // NavMapManager.handleMapThemeAndScene / setNaviMapMode:
    // 0 = normal browse map (mapToNav=false); 1 = pro navi (MapTypeEnum.NORMAL);
    // 2 = slight navi; 5 = route result.
    private const val NAVI_MAP_MODE_BROWSE = 0

    // MapController.forceSetMapThemeScene / switchDayOrDarkTheme:
    // theme 1 = BMThemeMode.MapThemeModeDefault, theme 21 = BMThemeMode.MapThemeModeDark,
    // scene 0 = normal browse.
    private const val MAP_THEME_NORMAL = 1
    private const val MAP_THEME_DARK = 21
    private const val MAP_SCENE_NORMAL = 0

    // MapParams.Const.LayerMode / LayerType
    private const val LAYER_MODE_BROWSE_MAP = 0
    private const val LAYER_MODE_ROUTE_GUIDE = 3
    private const val LAYER_TYPE_POI = 3
    private const val LAYER_TYPE_POI_BKG = 4
    private const val LAYER_TYPE_ROUTE = 10
    private const val LAYER_TYPE_POPUP = 11
    private const val LAYER_TYPE_BASE_POI = 12
    private const val LAYER_TYPE_ROUTE_SPEC = 13
    private const val LAYER_TYPE_AVOIDLINE = 17
    private const val LAYER_TYPE_UGC_POPUP = 31
    private const val LAYER_TYPE_UGC_REROUTE_POPUP = 32
    private const val LAYER_TYPE_ROUTE_UGC = 6016

    private val ROUTE_POPUP_LAYERS = listOf(
        LAYER_TYPE_POPUP,
        LAYER_TYPE_ROUTE_SPEC,
        LAYER_TYPE_AVOIDLINE,
        LAYER_TYPE_UGC_POPUP,
        LAYER_TYPE_UGC_REROUTE_POPUP,
        LAYER_TYPE_ROUTE_UGC,
    )

    /**
     * Apply day/dark base-map theme directly to our own [TextureMapView].
     *
     * Because guidance runs with `ADD_MAP = false`, Baidu's internal `maplayer` helper
     * cannot reach our [TextureMapView]. Calling both the public [BMThemeMode] API
     * (theme 21 vs 1) and `MapController.switchDayOrDarkTheme` switches the actual
     * rendered map tiles and background reliably in both browse and guidance modes.
     */
    fun applyMapTheme(view: TextureMapView, dark: Boolean): Boolean {
        val themeMode = if (dark) BMThemeMode.MapThemeModeDark else BMThemeMode.MapThemeModeDefault
        val themeId = if (dark) MAP_THEME_DARK else MAP_THEME_NORMAL
        var ok = false
        runCatching {
            view.map.setMapThemeMode(themeMode)
            ok = true
        }.onFailure {
            NavTrace.log("SCENE", "setMapThemeMode($themeMode) threw ${it.javaClass.simpleName}")
        }
        runCatching {
            view.map.mapTextureView?.controller?.switchDayOrDarkTheme(themeId, dark)
            ok = true
        }.onFailure {
            NavTrace.log("SCENE", "switchDayOrDarkTheme($themeId,$dark) threw ${it.javaClass.simpleName}")
        }
        NavTrace.log("SCENE", "applyMapTheme dark=$dark themeId=$themeId ok=$ok")
        return ok
    }

    /**
     * Entering navigation: the engine is shared with cruise and the previous session left
     * it flat, so clear the 2D flag and restore the car visuals before the guide renders
     * its first frame.
     */
    fun enterNaviScene() {
        val c = controller() ?: return
        runCatching { c.setMap2DLook(false) }
            .onFailure { NavTrace.log("SCENE", "enter: setMap2DLook threw ${it.javaClass.simpleName}") }
        runCatching { c.setCarLogoVisible(true) }
        runCatching { c.showCarResultLayer(true) }
        // Restore visibility and car-lock that restoreCruiseScene() explicitly cleared on the
        // previous exit, so a second guidance session starts with route & follow intact.
        runCatching { c.showLayer(LAYER_TYPE_ROUTE, true) }
        runCatching { c.setEndNodeIconVisible(true) }
        runCatching { c.setEndNodeNameVisible(true) }
        setNavBrowseStatus(false)
        NavTrace.log("SCENE", "enter nav scene 2d=false carLogo=true routeLayer=true browse=false")
    }

    /**
     * Apply day/night mode to the Baidu navigation engine.
     *
     * Uses the official 9.0.2 `IBNProfessionalNaviSetting.setDayNightMode` API
     * (`DAY_NIGHT_MODE_AUTO = 1`, `DAY_NIGHT_MODE_DAY = 2`, `DAY_NIGHT_MODE_NIGHT = 3`)
     * together with `BNMapController.setNightMode` and `setDayNightMode` so both the
     * SDK's internal auto-day-night state machine and native nav layers stay aligned.
     */
    fun applyNaviDayNight(dark: Boolean, autoMode: Boolean): Boolean {
        val settingMode = when {
            autoMode -> IBNOuterSettingParams.DayNightMode.DAY_NIGHT_MODE_AUTO
            dark -> IBNOuterSettingParams.DayNightMode.DAY_NIGHT_MODE_NIGHT
            else -> IBNOuterSettingParams.DayNightMode.DAY_NIGHT_MODE_DAY
        }
        val settingOk = runCatching {
            BaiduNaviManagerFactory.getProfessionalNaviSettingManager()
                .setDayNightMode(settingMode, 0)
            true
        }.onFailure {
            NavTrace.log("SCENE", "proSetting.setDayNightMode($settingMode) threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)

        val style = if (dark) STYLE_NAV_NIGHT else STYLE_NAV_DAY
        val c = controller()
        val nightOk = runCatching { c?.setNightMode(dark) ?: false }
            .onFailure { NavTrace.log("SCENE", "setNightMode($dark) threw ${it.javaClass.simpleName}") }
            .getOrDefault(false)
        val styleOk = runCatching { c?.setDayNightMode(style) ?: false }
            .onFailure { NavTrace.log("SCENE", "setDayNightMode($style) threw ${it.javaClass.simpleName}") }
            .getOrDefault(false)
        NavTrace.log(
            "SCENE",
            "navi dayNight dark=$dark auto=$autoMode settingMode=$settingMode " +
                "settingOk=$settingOk nightOk=$nightOk style=$style styleOk=$styleOk mapSdkMode=${mapSdkMode()}",
        )
        return settingOk || nightOk || styleOk
    }

    /**
     * Hand the engine back to cruise. Called twice per session on purpose (P1 timing):
     *  - `pre-destroy`: while the engine still accepts layer calls;
     *  - `post-destroy`: after teardown, because the SDK's async teardown can put the car
     *    logo / navi palette back.
     *
     * Route cleanup is the important part here: `onDestroy(false)` does NOT drop the
     * highlighted route, the alternative-route lines or the comparison bubbles — they are
     * engine layers, which is exactly what stayed on screen after an exit. Leaving the
     * guide layer mode is also what restores single-finger panning.
     */
    fun restoreCruiseScene(stage: String, dark: Boolean = false) {
        val c = controller()
        if (c == null) {
            NavTrace.log("SCENE", "restore($stage) skipped: controller unavailable")
            return
        }
        val modeBefore = runCatching { c.layerMode }.getOrNull()
        val logo = runCatching { c.setCarLogoVisible(false) }.getOrDefault(false)
        runCatching { c.showCarResultLayer(false) }
            .onFailure { NavTrace.log("SCENE", "restore($stage) showCarResultLayer threw ${it.javaClass.simpleName}") }
        // Layer mode first: ROUTE_GUIDE(3) keeps the guide overlay stack alive;
        // BROWSE_MAP(0) is the plain map mode.
        runCatching { c.setLayerMode(LAYER_MODE_BROWSE_MAP) }
            .onFailure { NavTrace.log("SCENE", "restore($stage) setLayerMode threw ${it.javaClass.simpleName}") }
        // Detach the navi map listener added by IBNRouteGuideManager.onCreate() and exit
        // navi map mode explicitly with 0 (normal browse map). Note: MapTypeEnum.NORMAL=1
        // and handleMapThemeAndScene(1) are PRO-NAVI mode (mapToNav=true), NOT browse map.
        val listenerRemoved = runCatching {
            NavMapManager.getInstance().removeNaviMapListener()
            true
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) removeNaviMapListener threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        val roadCondOff = runCatching {
            NavMapManager.getInstance().handleRoadCondition(NAVI_MAP_MODE_BROWSE)
            true
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) handleRoadCondition threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        val themeScene = runCatching {
            NavMapManager.getInstance().handleMapThemeAndScene(NAVI_MAP_MODE_BROWSE, 0)
            true
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) handleMapThemeAndScene(0,0) threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        val mapMode = runCatching {
            NavMapManager.getInstance().setNaviMapMode(NAVI_MAP_MODE_BROWSE)
            true
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) setNaviMapMode(0) threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        val modeRestored = runCatching {
            NavMapModeManager.getInstance().restoreMapMode()
            true
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) restoreMapMode threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        // Re-show overlays that the navi engine hid on entry (POI, etc.).
        val overlays = runCatching {
            NavMapManager.getInstance().resetMapOverlays()
            true
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) resetMapOverlays threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        val browseReleased = runCatching {
            BNRouteGuider.getInstance().setBrowseStatus(true)
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) setBrowseStatus(true) threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        // Reversible belt-and-braces for the route layer itself (bubbles may live in
        // POPUP/ROUTE_SPEC, which is why the layer-mode reset is the primary action).
        runCatching { c.showLayer(LAYER_TYPE_ROUTE, false) }
            .onFailure { NavTrace.log("SCENE", "restore($stage) showLayer threw ${it.javaClass.simpleName}") }
        // Official route-layer cleanup: the AAR implementation calls
        // BNRouteGuider.removeRoute(0) and hides the car-result layer. This is stronger
        // than showLayer(ROUTE,false) for the native route-plan result.
        val routeClear = runCatching {
            BaiduNaviManagerFactory.getMapManager()?.clearRouteLayer()
            true
        }.onFailure {
            NavTrace.log("SCENE", "restore($stage) clearRouteLayer threw ${it.javaClass.simpleName}")
        }.getOrDefault(false)
        // Comparison cards ("走文宗路/大路多 时间相近") are native POPUP/ROUTE_SPEC/UGC
        // layers, not the main route polyline. Clear each known route-popup layer.
        val popupCleared = clearRoutePopupLayers()
        // The destination pin is its own node layer — that is the marker that survived on
        // screen after an exit even when the route line was gone.
        runCatching { c.setEndNodeIconVisible(false) }
        runCatching { c.setEndNodeNameVisible(false) }
        runCatching { c.setMap2DLook(true) }
            .onFailure { NavTrace.log("SCENE", "restore($stage) setMap2DLook threw ${it.javaClass.simpleName}") }
        val browseStyle = if (dark) STYLE_MAP_NIGHT else STYLE_MAP_DAY
        runCatching { c.setNightMode(dark) }
        val day = runCatching { c.setDayNightMode(browseStyle) }.getOrDefault(false)
        // Apply style first, then the layer switches: a style change can reset POI/traffic
        // flags, and the last write must be the browse state.
        val trafficOff = runCatching { c.showTrafficMap(false) }.isSuccess
        val poiScene = runCatching { c.setMapPoiScene(true) }.isSuccess
        val poiLayers = listOf(LAYER_TYPE_POI, LAYER_TYPE_POI_BKG, LAYER_TYPE_BASE_POI)
            .map { type -> runCatching { c.showLayer(type, true) }.getOrDefault(false) }
        val modeAfter = runCatching { c.layerMode }.getOrNull()
        NavTrace.log(
            "SCENE",
            "restore($stage) layerMode=$modeBefore->$modeAfter carLogoOff=$logo " +
                "map2d=true mapDay=$day listenerOff=$listenerRemoved roadCondOff=$roadCondOff " +
                "mapMode0=$mapMode themeScene0=$themeScene modeRestored=$modeRestored " +
                "overlays=$overlays browse=$browseReleased " +
                "routeClear=$routeClear popup=$popupCleared " +
                "trafficOff=$trafficOff poi=$poiScene poiLayers=$poiLayers mapSdkMode=${mapSdkMode()}",
        )
    }

    /**
     * Reset the TextureMapView's own MapController theme/scene/control mode back to
     * normal browse after a navigation session ends.
     */
    fun restoreTextureMapController(view: TextureMapView, dark: Boolean = false) {
        runCatching {
            val ctrl = view.map.mapTextureView?.controller
            if (ctrl == null) {
                NavTrace.log("SCENE", "textureCtrl restore skipped: controller null")
                return
            }
            val themeId = if (dark) MAP_THEME_DARK else MAP_THEME_NORMAL
            val before = "navi=${ctrl.isNaviMode} theme=${ctrl.mapTheme} scene=${ctrl.mapScene}"
            val themeOk = ctrl.forceSetMapThemeScene(themeId, MAP_SCENE_NORMAL, Bundle())
            val modeRet = ctrl.setMapControlMode(MapController.MapControlMode.DEFAULT)
            applyMapTheme(view, dark)
            val after = "navi=${ctrl.isNaviMode} theme=${ctrl.mapTheme} scene=${ctrl.mapScene}"
            NavTrace.log(
                "SCENE",
                "textureCtrl restore dark=$dark before=($before) themeOk=$themeOk modeRet=$modeRet after=($after)",
            )
        }.onFailure {
            NavTrace.log("SCENE", "textureCtrl restore threw ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** Clear native alternative-route comparison cards and UGC popup layers. */
    fun clearRoutePopupLayers(): List<Boolean> {
        val c = controller() ?: return emptyList()
        return ROUTE_POPUP_LAYERS.map { type ->
            runCatching { c.clearLayer(type) }.getOrDefault(false)
        }
    }

    /**
     * Toggle the native route-guide browse flag.
     *
     * While `false` (default in guidance), the C++ engine re-locks the camera onto the car
     * every frame; setting `true` unlocks single-finger panning, and restoring `false`
     * hands car-lock back to the engine.
     */
    fun setNavBrowseStatus(browse: Boolean): Boolean {
        val ok = runCatching { BNRouteGuider.getInstance().setBrowseStatus(browse) }
            .onFailure { NavTrace.log("GESTURE", "setBrowseStatus($browse) threw ${it.javaClass.simpleName}") }
            .getOrDefault(false)
        val now = isNavBrowseStatus()
        NavTrace.log("GESTURE", "setBrowseStatus($browse) ok=$ok now=$now")
        return ok
    }

    fun isNavBrowseStatus(): Boolean? = runCatching {
        BNRouteGuider.getInstance().isBrowseStatus()
    }.getOrNull()

    /**
     * Navi guidance zoom. The SDK's own guidance default is level 18
     * (`MapParams.Const.NAV_DEFAULT_SCALE_LEVEL_GUIDE`); the map was instead sitting at
     * the minimum guide level (~15), which is exactly where the lane-level road detail
     * disappears. Applied a couple of times at start, never continuously.
     */
    fun applyNaviZoom(level: Float = 18f): Boolean {
        val c = controller() ?: return false
        val ok = runCatching { c.setLevel(level) }
            .onFailure { NavTrace.log("SCENE", "setLevel threw ${it.javaClass.simpleName}") }
            .isSuccess
        val now = runCatching { c.mapLevel }.getOrNull()
        NavTrace.log("SCENE", "navi level=$level applied=$ok now=$now")
        return ok
    }

    /**
     * Stop the guidance camera from pulling itself back out.
     *
     * Symptoms this targets: the map opens zoomed out, and any manual zoom-in is
     * reverted a moment later. Both point at the engine's overview/auto-zoom logic
     * rather than at our own camera writes (which are disabled during guidance).
     */
    /**
     * Turn the engine's "zoom back out to the overview" behaviour on or off.
     *
     * On while driving (so a manual zoom is not reverted), off while the user is in the
     * explicit 总览 mode (so the overview itself is allowed to fit the whole route).
     */
    fun setOverviewAutoZoomInterrupted(interrupted: Boolean) {
        val c = controller() ?: return
        runCatching { c.setInterruptOverviewAutoZoom(interrupted) }
            .onFailure { NavTrace.log("SCENE", "interruptOverview threw ${it.javaClass.simpleName}") }
        NavTrace.log("SCENE", "interruptOverviewAutoZoom=$interrupted")
    }

    /**
     * Current RouteGuideFSM glass state (e.g. `"Fullview"`, `"Car3D"`), or null when unavailable.
     * Used on guide start so we only invoke `fullView(false)` when the SDK actually entered
     * overview, avoiding a redundant `RGStateCar3D` camera reset on frame 1.
     */
    fun currentGuideGlassState(): String? = runCatching {
        RouteGuideFSM.getInstance().currentGlassState
    }.getOrNull()

    fun isInGuideFullView(): Boolean =
        currentGuideGlassState()?.equals("Fullview", ignoreCase = true) == true

    /**
     * Apply the user's navigation camera height preference to Baidu's guidance engine.
     *
     * - `fixedZoom == null` (Auto): disables fixed-level locking and enables Baidu's dynamic
     *   speed/junction auto-scale (`setAutoScale(true, 0)`).
     * - `fixedZoom != null` (High / Standard / Close): disables dynamic auto-scale and locks
     *   the native guidance zoom via `IBNProfessionalNaviSetting.setFixedLevel(fixedZoom)`
     *   (which internally enables `setFixedLevelEnable(true)`), with `BNMapController.setLevel`
     *   as a read-back fallback in case the shared-engine view did not immediately adopt it.
     */
    fun applyNaviCameraHeight(fixedZoom: Float?): Boolean {
        val c = controller() ?: return false
        val setting = runCatching { BaiduNaviManagerFactory.getProfessionalNaviSettingManager() }
            .getOrNull()
        val levelBefore = runCatching { c.mapLevel }.getOrNull()
        val applied = if (fixedZoom == null) {
            val fixedOff = if (setting != null) {
                runCatching { setting.setFixedLevelEnable(false) }
                    .onFailure { NavTrace.log("SCENE", "setFixedLevelEnable(false) threw ${it.javaClass.simpleName}") }
                    .getOrDefault(false)
            } else false
            val autoOn = if (setting != null) {
                runCatching { setting.setAutoScale(true, 0) }
                    .onFailure { NavTrace.log("SCENE", "setAutoScale(true) threw ${it.javaClass.simpleName}") }
                    .isSuccess
            } else false
            NavTrace.log(
                "SCENE",
                "cameraHeight mode=auto fixedOff=$fixedOff autoOn=$autoOn level=$levelBefore",
            )
            fixedOff || autoOn
        } else {
            val autoOff = if (setting != null) {
                runCatching { setting.setAutoScale(false, 0) }
                    .onFailure { NavTrace.log("SCENE", "setAutoScale(false) threw ${it.javaClass.simpleName}") }
                    .isSuccess
            } else false
            val fixedOk = if (setting != null) {
                runCatching { setting.setFixedLevel(fixedZoom) }
                    .onFailure { NavTrace.log("SCENE", "setFixedLevel($fixedZoom) threw ${it.javaClass.simpleName}") }
                    .getOrDefault(false)
            } else false
            var levelAfter = runCatching { c.mapLevel }.getOrNull()
            var fallbackSet = false
            if (!fixedOk || levelAfter == null || kotlin.math.abs(levelAfter - fixedZoom) > 0.25f) {
                fallbackSet = runCatching { c.setLevel(fixedZoom) }.isSuccess
                levelAfter = runCatching { c.mapLevel }.getOrNull()
            }
            NavTrace.log(
                "SCENE",
                "cameraHeight mode=fixed target=$fixedZoom autoOff=$autoOff fixedOk=$fixedOk " +
                    "fallback=$fallbackSet level=$levelBefore->$levelAfter",
            )
            fixedOk || fallbackSet
        }
        return applied
    }

    fun pinNaviView(fixedZoom: Float? = null) {
        controller() ?: return
        val setting = runCatching { BaiduNaviManagerFactory.getProfessionalNaviSettingManager() }
            .getOrNull()
        val autoBefore = if (setting != null) {
            runCatching { "${setting.isAutoScale(0)}/${setting.isAutoScale(1)}" }.getOrElse { "n/a" }
        } else "n/a"
        setOverviewAutoZoomInterrupted(true)
        val ok = applyNaviCameraHeight(fixedZoom)
        NavTrace.log("SCENE", "pin autoBefore=$autoBefore fixedZoom=$fixedZoom applied=$ok")
    }

    /** Current guide layer mode: 0 = plain browse map, 3 = route guidance. */
    fun layerMode(): Int? = runCatching { controller()?.layerMode }.getOrNull()

    /**
     * Switch the guide layer mode for the duration of a user drag.
     *
     * Route-guidance mode owns the camera and swallows pans, which is why single-finger
     * dragging does nothing during guidance even though `isScrollGesturesEnabled` is true.
     * Dropping to browse mode while the finger is down gives the map back to the user;
     * the caller restores guidance mode on finger up.
     */
    fun setLayerMode(mode: Int): Boolean {
        val c = controller() ?: return false
        val ok = runCatching { c.setLayerMode(mode) }
            .onFailure { NavTrace.log("SCENE", "setLayerMode($mode) threw ${it.javaClass.simpleName}") }
            .isSuccess
        NavTrace.log("SCENE", "setLayerMode($mode) ok=$ok now=${layerMode()}")
        return ok
    }

    fun browseMode(): Int = LAYER_MODE_BROWSE_MAP

    fun guideMode(): Int = LAYER_MODE_ROUTE_GUIDE

    private fun controller(): BNMapController? = runCatching { BNMapController.getInstance() }
        .onFailure { NavTrace.log("SCENE", "controller unavailable: ${it.javaClass.simpleName}") }
        .getOrNull()

    /** Map-SDK global day/night mode, diagnostics only. 1=day 2=night 3=auto. */
    private fun mapSdkMode(): String = runCatching {
        DayNightModeManager.getInstance().currentMode.toString()
    }.getOrElse { "n/a" }
}

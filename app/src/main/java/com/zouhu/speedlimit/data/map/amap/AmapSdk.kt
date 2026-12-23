package com.zouhu.speedlimit.data.map.amap

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.amap.api.location.AMapLocationClient
import com.amap.api.maps.MapsInitializer
import com.amap.api.navi.AMapNavi
import com.amap.api.navi.NaviSetting
import com.amap.api.navi.enums.AimLessMode
import com.amap.api.navi.enums.BroadcastMode
import com.amap.api.services.core.ServiceSettings
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.settings.SecretStore

import java.util.concurrent.CopyOnWriteArraySet

/**
 * Single initialization point for AMap 3D Map + Navi + Location + Search bundle
 * (`navi-3dmap-location-search` 11.3.x).
 *
 * AMap SDK 8.1.0+ strictly requires calling `updatePrivacyShow(ctx, true, true)` and
 * `updatePrivacyAgree(ctx, true)` on all sub-components before touching any MapView,
 * Navi, Search, or Location API; skipping any of them causes blank map tiles or runtime
 * exceptions.
 */
object AmapSdk {
    private const val TAG = "VeloraAmapSdk"

    @Volatile
    private var ready = false

    val available: Boolean get() = ready

    fun resolveKey(context: Context): String =
        SecretStore.get(context).current().mapAk.ifBlank { BuildConfig.AMAP_API_KEY }.trim()

    fun initialize(context: Context) {
        if (ready) return
        val app = context.applicationContext
        val key = resolveKey(app)
        if (key.isBlank()) {
            Log.w(TAG, "AMap API key is blank; map/navi/cruise disabled")
            return
        }
        runCatching {
            MapsInitializer.updatePrivacyShow(app, true, true)
            MapsInitializer.updatePrivacyAgree(app, true)
            MapsInitializer.setApiKey(key)

            ServiceSettings.updatePrivacyShow(app, true, true)
            ServiceSettings.updatePrivacyAgree(app, true)
            ServiceSettings.getInstance().setApiKey(key)

            AMapLocationClient.updatePrivacyShow(app, true, true)
            AMapLocationClient.updatePrivacyAgree(app, true)
            AMapLocationClient.setApiKey(key)

            NaviSetting.updatePrivacyShow(app, true, true)
            NaviSetting.updatePrivacyAgree(app, true)
            AMapNavi.setApiKey(app, key)
            ready = true
            NavTrace.log("AMAP", "sdk initialized version=${runCatching { MapsInitializer.getVersion() }.getOrNull()}")
        }.onFailure { err ->
            Log.e(TAG, "AMap SDK init failed: ${err.javaClass.simpleName}: ${err.message}")
            NavTrace.log("AMAP", "sdk init failed: ${err.javaClass.simpleName}")
        }
    }
}

/**
 * Coordinates the process-wide [AMapNavi] singleton between AimlessMode (cruise) and
 * turn-by-turn navigation (`startNavi`).
 *
 * AMap's official contract enforces strict mutual exclusion: `startAimlessMode` and
 * `startNavi` cannot run simultaneously on the shared [AMapNavi] engine. All mode
 * transitions are serialized on the main looper here.
 */
object AmapNaviCoordinator {
    enum class AimlessState {
        STOPPED,
        STARTED,
        PAUSED_BY_NAV,
        FAILED,
    }

    interface Listener {
        fun onAimlessStateChanged(state: AimlessState)
        fun onNavigationEntered() {}
    }

    private const val TAG = "VeloraAmapCoord"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    private var naviInstance: AMapNavi? = null

    @Volatile
    private var cruiseDesired = false

    @Volatile
    private var aimlessRunning = false

    @Volatile
    private var navRunning = false

    val isCruiseDesired: Boolean get() = cruiseDesired
    val isAimlessRunning: Boolean get() = aimlessRunning
    val isNavRunning: Boolean get() = navRunning

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyAimlessState(state: AimlessState) {
        listeners.forEach { runCatching { it.onAimlessStateChanged(state) } }
    }

    private fun notifyNavigationEntered() {
        listeners.forEach { runCatching { it.onNavigationEntered() } }
    }

    /** Read-only peek for passive diagnostics; never creates or starts the engine. */
    fun peek(): AMapNavi? = naviInstance

    fun obtain(context: Context): AMapNavi? {
        if (!AmapSdk.available) {
            AmapSdk.initialize(context)
        }
        if (!AmapSdk.available) return null
        naviInstance?.let { return it }
        return synchronized(this) {
            naviInstance ?: runCatching {
                val app = context.applicationContext
                AMapNavi.getInstance(app).also { navi ->
                    // Never play AMap's built-in TTS audio; Velora has zero overspeed beep
                    // and routes navigation speech exclusively through MiMo TtsPlayer.
                    runCatching { navi.setUseInnerVoice(false, true) }
                    runCatching { navi.setCameraInfoUpdateEnabled(true) }
                    runCatching { navi.naviSetting?.setMonitorCameraEnabled(true) }
                    naviInstance = navi
                }
            }.onFailure { err ->
                Log.w(TAG, "AMapNavi.getInstance failed: ${err.javaClass.simpleName}: ${err.message}")
                NavTrace.log("AMAP", "AMapNavi.getInstance failed: ${err.javaClass.simpleName}")
            }.getOrNull()
        }
    }

    fun requestAimlessCruise(context: Context, enable: Boolean) {
        cruiseDesired = enable
        runOnMain {
            if (enable) {
                if (navRunning) {
                    notifyAimlessState(AimlessState.PAUSED_BY_NAV)
                } else {
                    startAimlessLocked(context)
                }
            } else {
                stopAimlessLocked()
                notifyAimlessState(AimlessState.STOPPED)
            }
        }
    }

    fun enterNavigation(context: Context) {
        navRunning = true
        notifyNavigationEntered()
        runOnMain {
            stopAimlessLocked()
            notifyAimlessState(AimlessState.PAUSED_BY_NAV)
        }
    }

    fun exitNavigation(context: Context) {
        navRunning = false
        runOnMain {
            if (cruiseDesired && !navRunning) {
                startAimlessLocked(context)
            }
        }
    }

    private fun startAimlessLocked(context: Context) {
        if (navRunning) {
            notifyAimlessState(AimlessState.PAUSED_BY_NAV)
            return
        }
        if (aimlessRunning) {
            notifyAimlessState(AimlessState.STARTED)
            return
        }
        val navi = obtain(context)
        if (navi == null) {
            notifyAimlessState(AimlessState.FAILED)
            return
        }
        val ok = runCatching {
            navi.setUseInnerVoice(false, true)
            // Restore DETAIL broadcast mode + camera updates before starting AimlessMode so a
            // previous navigation session's MUTE/CONCISE setting cannot linger and suppress
            // cruise electronic-eye or facility callbacks (built-in audio remains muted via
            // setUseInnerVoice(false, true)).
            navi.setBroadcastMode(BroadcastMode.DETAIL)
            navi.setCameraInfoUpdateEnabled(true)
            navi.startAimlessMode(AimLessMode.CAMERA_AND_SPECIALROAD_DETECTED)
            aimlessRunning = true
            NavTrace.log("AMAP", "startAimlessMode(3)")
        }.onFailure { err ->
            aimlessRunning = false
            NavTrace.log("AMAP", "startAimlessMode failed: ${err.javaClass.simpleName}")
        }.isSuccess
        notifyAimlessState(if (ok) AimlessState.STARTED else AimlessState.FAILED)
    }

    private fun stopAimlessLocked() {
        if (!aimlessRunning) return
        runCatching {
            naviInstance?.stopAimlessMode()
            NavTrace.log("AMAP", "stopAimlessMode")
        }.onFailure { err ->
            NavTrace.log("AMAP", "stopAimlessMode failed: ${err.javaClass.simpleName}")
        }
        aimlessRunning = false
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}

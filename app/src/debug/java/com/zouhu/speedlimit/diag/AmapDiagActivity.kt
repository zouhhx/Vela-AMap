package com.zouhu.speedlimit.diag

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.amap.api.maps.MapsInitializer
import com.amap.api.navi.AMapNavi
import com.amap.api.navi.AimlessModeListener
import com.amap.api.navi.model.AMapNaviTrafficFacilityInfo
import com.amap.api.navi.model.AimLessModeCongestionInfo
import com.amap.api.navi.model.AimLessModeStat
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.map.amap.AmapNaviCoordinator
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * Debug-only passive real-time observer for AMap SDK callbacks and state.
 *
 * Strictly read-only with respect to production cruise lifecycle:
 *  - Observes `LocationRepository`, `SettingsRepository`, `AppGraph.providerFlow`, and
 *    `AmapNaviCoordinator` state without calling `startAimlessMode`, `stopAimlessMode`,
 *    `startNavi`, `stopNavi`, or `provider.startCruise/stopCruise`.
 *  - Attaches a passive [AimlessModeListener] only when an existing [AMapNavi] singleton
 *    is already present via [AmapNaviCoordinator.peek], and removes only its own listener
 *    in [onDestroy].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AmapDiagActivity : AppCompatActivity() {
    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var logger: AmapDiagLogger
    private var logFile: File? = null
    private var observedNavi: AMapNavi? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val passiveAimlessListener = object : AimlessModeListener {
        override fun onUpdateTrafficFacility(infos: Array<out AMapNaviTrafficFacilityInfo>?) {
            log("FACILITY", formatFacilities(infos))
        }

        override fun onUpdateAimlessModeElecCameraInfo(cameraInfo: Array<out AMapNaviTrafficFacilityInfo>?) {
            log("CAMERA", formatFacilities(cameraInfo))
        }

        override fun updateAimlessModeStatistics(stat: AimLessModeStat?) {
            val detail = if (stat == null) {
                "null"
            } else {
                "dist=${stat.aimlessModeDistance}m time=${stat.aimlessModeTime}s"
            }
            log("STAT", detail)
        }

        override fun updateAimlessModeCongestionInfo(info: AimLessModeCongestionInfo?) {
            val detail = if (info == null) {
                "null"
            } else {
                "road=${info.roadName.orEmpty()} len=${info.length}m time=${info.time}s status=${info.congestionStatus}"
            }
            log("CONGESTION", detail)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 56, 24, 24)
        }
        statusView = TextView(this).apply {
            text = "高德实时回调诊断（被动观测）"
            textSize = 14f
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val refreshBtn = Button(this).apply { text = "刷新快照" }
        val shareBtn = Button(this).apply { text = "分享日志" }
        actions.addView(refreshBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(shareBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        logView = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
        }
        scrollView = ScrollView(this).apply { addView(logView) }

        root.addView(statusView)
        root.addView(actions)
        root.addView(scrollView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        val dir = getExternalFilesDir("diag") ?: File(filesDir, "diag").apply { mkdirs() }
        val targetFile = File(dir, "amap-diag.log")
        logFile = targetFile
        logger = AmapDiagLogger(targetFile)

        refreshBtn.setOnClickListener { logCurrentSnapshot("SNAPSHOT") }
        shareBtn.setOnClickListener { shareLog() }

        attachPassiveAimlessListener()
        logCurrentSnapshot("INIT")
        observeAppState()
    }

    private fun attachPassiveAimlessListener() {
        val existing = AmapNaviCoordinator.peek()
        if (existing == null) {
            log("ENGINE", "AMapNavi singleton not created yet (passive observer will not force-start)")
            return
        }
        if (observedNavi === existing) return
        runCatching {
            existing.addAimlessModeListener(passiveAimlessListener)
            observedNavi = existing
            log("ENGINE", "attached passive AimlessModeListener")
        }.onFailure { err ->
            log("ENGINE", "attach passive listener failed: ${err.javaClass.simpleName}")
        }
    }

    private fun observeAppState() {
        val settingsRepo = AppGraph.settingsRepository(this)
        val locationRepo = AppGraph.locationRepository(this)

        scope.launch {
            settingsRepo.settings
                .distinctUntilChanged { a, b ->
                    a.mapStyle == b.mapStyle &&
                        a.appearanceMode == b.appearanceMode &&
                        a.mapTrafficEnabled == b.mapTrafficEnabled
                }
                .collect { s ->
                    val resolved = ThemePolicy.resolve(
                        mode = s.appearanceMode,
                        systemDark = isSystemNight(),
                        navActive = AmapNaviCoordinator.isNavRunning,
                        hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                    )
                    log(
                        "STYLE",
                        AmapDiagLogger.formatStyle(
                            styleId = s.mapStyle,
                            appearanceMode = s.appearanceMode,
                            darkMap = resolved.mapDark,
                            navActive = AmapNaviCoordinator.isNavRunning,
                            trafficEnabled = s.mapTrafficEnabled,
                        ),
                    )
                    updateHeader()
                }
        }

        scope.launch {
            combine(locationRepo.latest, locationRepo.status) { gps, status -> gps to status }
                .collect { (gps, status) ->
                    log("LOC", AmapDiagLogger.formatLocation(gps, status))
                    updateHeader()
                }
        }

        scope.launch {
            AppGraph.providerFlow
                .flatMapLatest { provider -> provider.observeRoadData() }
                .collect { road ->
                    attachPassiveAimlessListener()
                    log("ROAD", AmapDiagLogger.formatRoadData(road))
                    updateHeader()
                }
        }
    }

    private fun logCurrentSnapshot(tag: String) {
        attachPassiveAimlessListener()
        val sdkVersion = runCatching { MapsInitializer.getVersion() }.getOrNull() ?: "unknown"
        val providerName = AppGraph.provider.javaClass.simpleName
        log(
            tag,
            "pkg=${BuildConfig.APPLICATION_ID} amapReady=${AmapSdk.available} sdk=$sdkVersion " +
                "provider=$providerName cruiseDesired=${AmapNaviCoordinator.isCruiseDesired} " +
                "aimless=${AmapNaviCoordinator.isAimlessRunning} nav=${AmapNaviCoordinator.isNavRunning} " +
                "passiveHook=${observedNavi != null}",
        )
        updateHeader()
    }

    private fun updateHeader() {
        val summary = "高德实时回调诊断（被动观测）\n" +
            "SDK=${if (AmapSdk.available) "就绪" else "未就绪"} · " +
            "Aimless=${AmapNaviCoordinator.isAimlessRunning} · " +
            "Nav=${AmapNaviCoordinator.isNavRunning} · " +
            "监听=${if (observedNavi != null) "已挂接" else "等待引擎"}"
        runOnUiThread { statusView.text = summary }
    }

    private fun isSystemNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun formatFacilities(infos: Array<out AMapNaviTrafficFacilityInfo>?): String {
        if (infos.isNullOrEmpty()) return "count=0"
        val items = infos.take(6).joinToString("; ") { info ->
            "type=${info.broadcastType} dist=${info.distance}m limit=${info.limitSpeed} " +
                "(${String.format(Locale.US, "%.5f,%.5f", info.coorY, info.coorX)})"
        }
        return "count=${infos.size} [$items]"
    }

    private fun log(tag: String, msg: String) {
        val line = logger.append(tag, msg)
        android.util.Log.i("VeloraAmapDiag", line)
        val snapshot = logger.snapshotText()
        runOnUiThread {
            logView.text = snapshot
            scrollView.post { scrollView.fullScroll(ScrollView.FOCUS_DOWN) }
        }
    }

    private fun shareLog() {
        val f = logFile ?: return
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.probe.fileprovider", f)
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "分享 amap-diag.log",
                ),
            )
        }.onFailure { err ->
            log("SHARE", "${err.javaClass.simpleName}: ${err.message}")
        }
    }

    override fun onDestroy() {
        scope.cancel()
        observedNavi?.let { navi ->
            runCatching { navi.removeAimlessModeListener(passiveAimlessListener) }
        }
        observedNavi = null
        logger.flushAndClose()
        super.onDestroy()
    }
}

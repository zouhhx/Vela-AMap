package com.zouhu.speedlimit.diag

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amap.api.maps.MapsInitializer
import com.amap.api.navi.AMapNavi
import com.amap.api.navi.AimlessModeListener
import com.amap.api.navi.model.AMapNaviTrafficFacilityInfo
import com.amap.api.navi.model.AimLessModeCongestionInfo
import com.amap.api.navi.model.AimLessModeStat
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.location.LocationStatus
import com.zouhu.speedlimit.data.map.amap.AmapNaviCoordinator
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.ui.component.SlmSegmented
import com.zouhu.speedlimit.ui.component.SlmToastHost
import com.zouhu.speedlimit.ui.component.SlmTopBar
import com.zouhu.speedlimit.ui.component.rememberSlmToastState
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.SpeedLimitMeterTheme
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Dedicated FileProvider for sharing redacted diagnostic reports in Debug and Release builds. */
class DiagFileProvider : FileProvider()

/**
 * Unified diagnostics & log center ("诊断与日志"), available via the hidden 7-tap version
 * gesture in both Debug and Release builds (`exported="false"`).
 *
 *  - Tab 0 ("日志"): reads size-bounded rotated `nav-trace.log` (+ `crash.log` summary if present).
 *  - Tab 1 ("实时"): passively observes AMap `AimlessModeListener`, GPS health, road data, and map
 *    style without ever starting/stopping SDK engines or recording raw GPS coordinates.
 *  - Single "分享日志" action bundles runtime status, Android process exits, crash log, nav trace,
 *    and live observer log into one redacted plain-text file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AmapDiagActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settingsRepo = AppGraph.settingsRepository(this)
        val locationRepo = AppGraph.locationRepository(this)

        setContent {
            val settings by settingsRepo.settings.collectAsStateWithLifecycle(initialValue = settingsRepo.latest)
            val locStatus by locationRepo.status.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val resolvedTheme = ThemePolicy.resolve(
                mode = settings.appearanceMode,
                systemDark = systemDark,
                navActive = false,
                hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            )
            LaunchedEffect(resolvedTheme.appDark) {
                window.setBackgroundDrawable(
                    ColorDrawable(if (resolvedTheme.appDark) 0xFF000000.toInt() else 0xFFF2F2F7.toInt()),
                )
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !resolvedTheme.appDark
                    isAppearanceLightNavigationBars = !resolvedTheme.appDark
                }
            }

            SpeedLimitMeterTheme(darkTheme = resolvedTheme.appDark) {
                UnifiedDiagScreen(
                    appearanceMode = settings.appearanceMode,
                    systemDark = systemDark,
                    locStatus = locStatus,
                    onBack = { finish() },
                )
            }
        }
    }
}

private const val LIVE_LOC_THROTTLE_MS = 2_000L

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
private fun UnifiedDiagScreen(
    appearanceMode: String,
    systemDark: Boolean,
    locStatus: LocationStatus,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val colors = LocalSlmColors.current
    val toast = rememberSlmToastState()
    val scope = rememberCoroutineScope()

    val diagDir = remember(appContext) {
        NavTrace.diagDir(appContext)
    }
    val liveLogger = remember(diagDir) {
        AmapDiagLogger(File(diagDir, AmapDiagLogger.AMAP_LIVE_FILE))
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = 日志, 1 = 实时
    var tracePreview by remember { mutableStateOf("") }
    var livePreview by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }

    fun appendLive(tag: String, msg: String) {
        val line = liveLogger.append(tag, msg)
        android.util.Log.i("VeloraAmapDiag", line)
        livePreview = liveLogger.snapshotText()
    }

    suspend fun reloadTracePreview() {
        val text = withContext(Dispatchers.IO) {
            val crash = NavTrace.readCrashTail(appContext, 8_000)
            val trace = NavTrace.readTraceTail(appContext, 28_000)
            buildString {
                if (crash.isNotEmpty()) {
                    appendLine("===== 最近崩溃 =====")
                    appendLine(crash)
                    appendLine()
                }
                append(trace.ifEmpty { "暂无运行日志" })
            }
        }
        tracePreview = text
    }

    // Passive observer for AMap AimlessMode callbacks (strictly read-only on engine lifecycle).
    val passiveHookRef = remember { arrayOfNulls<AMapNavi>(1) }
    val passiveListener = remember {
        object : AimlessModeListener {
            override fun onUpdateTrafficFacility(infos: Array<out AMapNaviTrafficFacilityInfo>?) {
                appendLive("FACILITY", formatFacilities(infos))
            }

            override fun onUpdateAimlessModeElecCameraInfo(cameraInfo: Array<out AMapNaviTrafficFacilityInfo>?) {
                appendLive("CAMERA", formatFacilities(cameraInfo))
            }

            override fun updateAimlessModeStatistics(stat: AimLessModeStat?) {
                val detail = stat?.let { "dist=${it.aimlessModeDistance}m time=${it.aimlessModeTime}s" } ?: "null"
                appendLive("STAT", detail)
            }

            override fun updateAimlessModeCongestionInfo(info: AimLessModeCongestionInfo?) {
                val detail = info?.let {
                    "road=${it.roadName.orEmpty()} len=${it.length}m time=${it.time}s status=${it.congestionStatus}"
                } ?: "null"
                appendLive("CONGESTION", detail)
            }
        }
    }

    fun tryAttachPassiveListener() {
        val existing = AmapNaviCoordinator.peek() ?: return
        if (passiveHookRef[0] === existing) return
        runCatching {
            existing.addAimlessModeListener(passiveListener)
            passiveHookRef[0] = existing
            appendLive("ENGINE", "passive AimlessModeListener attached")
        }
    }

    DisposableEffect(liveLogger) {
        tryAttachPassiveListener()
        val sdkVer = runCatching { MapsInitializer.getVersion() }.getOrNull() ?: "unknown"
        appendLive(
            "INIT",
            "amapReady=${AmapSdk.available} build=${BuildConfig.BUILD_TYPE} sdk=$sdkVer " +
                "aimless=${AmapNaviCoordinator.isAimlessRunning} " +
                "nav=${AmapNaviCoordinator.isNavRunning} hook=${passiveHookRef[0] != null}",
        )
        onDispose {
            passiveHookRef[0]?.let { navi ->
                runCatching { navi.removeAimlessModeListener(passiveListener) }
            }
            passiveHookRef[0] = null
            liveLogger.flushAndClose()
        }
    }

    // Refresh persisted trace preview whenever on the "日志" tab.
    LaunchedEffect(selectedTab) {
        if (selectedTab == 0) {
            while (true) {
                reloadTracePreview()
                delay(1_500L)
            }
        }
    }

    // Collect app state passively for the "实时" tab.
    LaunchedEffect(appContext, appearanceMode, systemDark) {
        val settingsRepo = AppGraph.settingsRepository(appContext)
        val locationRepo = AppGraph.locationRepository(appContext)
        launch {
            settingsRepo.settings
                .distinctUntilChanged { a, b ->
                    a.mapStyle == b.mapStyle &&
                        a.appearanceMode == b.appearanceMode &&
                        a.mapTrafficEnabled == b.mapTrafficEnabled
                }
                .collect { s ->
                    val resolved = ThemePolicy.resolve(
                        mode = s.appearanceMode,
                        systemDark = systemDark,
                        navActive = AmapNaviCoordinator.isNavRunning,
                        hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                    )
                    appendLive(
                        "STYLE",
                        AmapDiagLogger.formatStyle(
                            styleId = s.mapStyle,
                            appearanceMode = s.appearanceMode,
                            darkMap = resolved.mapDark,
                            navActive = AmapNaviCoordinator.isNavRunning,
                            trafficEnabled = s.mapTrafficEnabled,
                        ),
                    )
                }
        }
        launch {
            var lastLocLogAt = 0L
            var lastTierKey = ""
            combine(locationRepo.latest, locationRepo.status) { gps, status -> gps to status }
                .collect { (gps, status) ->
                    val now = System.currentTimeMillis()
                    val tierKey = "${status.tier}:${status.hasPosition}:${status.cruiseData}"
                    if (tierKey == lastTierKey && now - lastLocLogAt < LIVE_LOC_THROTTLE_MS) {
                        return@collect
                    }
                    lastTierKey = tierKey
                    lastLocLogAt = now
                    appendLive("LOC", AmapDiagLogger.formatLocation(gps, status))
                }
        }
        launch {
            AppGraph.providerFlow
                .flatMapLatest { provider -> provider.observeRoadData() }
                .collect { road ->
                    tryAttachPassiveListener()
                    appendLive("ROAD", AmapDiagLogger.formatRoadData(road))
                }
        }
    }

    val logScrollState = rememberScrollState()
    val shownText = if (selectedTab == 0) tracePreview else livePreview.ifBlank { "等待实时回调…" }
    LaunchedEffect(selectedTab, shownText.length) {
        logScrollState.scrollTo(logScrollState.maxValue)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SlmTopBar(title = "诊断与日志", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = SlmSpace.screenH),
                verticalArrangement = Arrangement.spacedBy(SlmSpace.sm),
            ) {
                // Compact live status strip.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SlmShapes.lg)
                        .background(colors.surface)
                        .border(0.5.dp, colors.hairline, SlmShapes.lg)
                        .padding(horizontal = SlmSpace.md, vertical = SlmSpace.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusChip(
                        label = "高德",
                        value = if (AmapSdk.available) "就绪" else "未就绪",
                        ok = AmapSdk.available,
                    )
                    StatusChip(
                        label = "巡航",
                        value = if (AmapNaviCoordinator.isAimlessRunning) "运行" else "待机",
                        ok = AmapNaviCoordinator.isAimlessRunning,
                    )
                    StatusChip(
                        label = "导航",
                        value = if (AmapNaviCoordinator.isNavRunning) "运行" else "空闲",
                        ok = AmapNaviCoordinator.isNavRunning,
                    )
                    StatusChip(
                        label = "定位",
                        value = locStatus.accuracyM?.let { "${it.toInt()}m" } ?: locStatus.tier.name,
                        ok = locStatus.hasPosition,
                    )
                }

                SlmSegmented(
                    options = listOf("日志", "实时"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                )

                // Monospace scrollable log pane.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(SlmShapes.lg)
                        .background(colors.surface)
                        .border(0.5.dp, colors.hairline, SlmShapes.lg)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = shownText,
                            color = colors.text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(logScrollState),
                        )
                    }
                }

                // Minimal bottom actions: Clear + single Share button.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = SlmSpace.md),
                    horizontalArrangement = Arrangement.spacedBy(SlmSpace.sm),
                ) {
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(SlmShapes.pill)
                            .background(colors.surface)
                            .border(0.5.dp, colors.hairlineStrong, SlmShapes.pill)
                            .slmPressable(
                                enabled = !exporting,
                                onClickLabel = "清空诊断日志",
                                onClick = {
                                    liveLogger.clear()
                                    livePreview = ""
                                    tracePreview = "暂无运行日志"
                                    scope.launch(Dispatchers.IO) {
                                        NavTrace.clearPersistedLogs(appContext)
                                        AmapDiagLogger.pruneOldExports(diagDir)
                                    }
                                    toast.show("日志已清空")
                                },
                            )
                            .padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "清空",
                            color = colors.text,
                            style = SlmTypography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(SlmShapes.pill)
                            .background(if (exporting) colors.accent.copy(alpha = 0.5f) else colors.accent)
                            .slmPressable(
                                enabled = !exporting,
                                onClickLabel = "分享诊断日志",
                                onClick = {
                                    if (exporting) return@slmPressable
                                    exporting = true
                                    scope.launch {
                                        val file = withContext(Dispatchers.IO) {
                                            exportUnifiedReport(
                                                context = appContext,
                                                diagDir = diagDir,
                                                liveSnapshot = liveLogger.snapshotText(),
                                            )
                                        }
                                        exporting = false
                                        if (file != null) {
                                            shareDiagnosticFile(context, file) { err ->
                                                toast.show("分享失败：$err")
                                            }
                                        } else {
                                            toast.show("导出失败")
                                        }
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (exporting) "打包中…" else "分享日志",
                            color = Color.White,
                            style = SlmTypography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        SlmToastHost(toast, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun StatusChip(
    label: String,
    value: String,
    ok: Boolean,
) {
    val colors = LocalSlmColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = colors.muted,
            style = SlmTypography.labelSmall,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = value,
            color = if (ok) colors.accent else colors.text,
            style = SlmTypeTokens.tabular.copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun exportUnifiedReport(
    context: Context,
    diagDir: File,
    liveSnapshot: String,
): File? = runCatching {
    val sdkVer = runCatching { MapsInitializer.getVersion() }.getOrNull() ?: "unknown"
    val headers = listOf(
        "time=${Date()}",
        "package=${context.packageName} version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) build=${BuildConfig.BUILD_TYPE}",
        "device=${Build.MANUFACTURER} ${Build.MODEL} android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}",
        "amapReady=${AmapSdk.available} mapSdk=$sdkVer aimless=${AmapNaviCoordinator.isAimlessRunning} " +
            "nav=${AmapNaviCoordinator.isNavRunning} crashHandler=${NavTrace.armedReason}",
    )
    val exits = collectExitSummary(context)
    val report = AmapDiagLogger.buildUnifiedReport(
        headerLines = headers,
        exitSummary = exits,
        diagDir = diagDir,
        liveSnapshot = liveSnapshot,
    )
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val outFile = File(diagDir, "velora-diag-$stamp.txt")
    outFile.writeText(report)
    AmapDiagLogger.pruneOldExports(diagDir, keepFile = outFile)
    outFile
}.getOrNull()

private fun collectExitSummary(context: Context): String {
    if (Build.VERSION.SDK_INT < 30) return "(requires Android 11+)"
    return runCatching {
        val am = context.getSystemService(ActivityManager::class.java)
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 12)
        if (exits.isEmpty()) return "(none)"
        buildString {
            exits.forEach { info ->
                val whenText = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
                    .format(Date(info.timestamp))
                appendLine(
                    "time=$whenText reason=${exitReasonName(info.reason)} status=${info.status} " +
                        "importance=${info.importance} desc=${info.description ?: ""}",
                )
                runCatching {
                    info.traceInputStream?.use { input ->
                        val trace = input.readBytes().toString(Charsets.UTF_8)
                        if (trace.isNotBlank()) {
                            appendLine("--- trace ---")
                            appendLine(trace.take(30_000))
                        }
                    }
                }
            }
        }
    }.getOrElse { "(exit info unavailable: ${it.javaClass.simpleName})" }
}

private fun exitReasonName(reason: Int): String = when (reason) {
    ApplicationExitInfo.REASON_CRASH -> "CRASH"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
    ApplicationExitInfo.REASON_ANR -> "ANR"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
    ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
    ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE"
    else -> "OTHER($reason)"
}

private fun shareDiagnosticFile(
    context: Context,
    file: File,
    onError: (String) -> Unit,
) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.diag.fileprovider", file)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "分享诊断日志",
            ),
        )
    }.onFailure { err ->
        onError(err.javaClass.simpleName)
    }
}

private fun formatFacilities(infos: Array<out AMapNaviTrafficFacilityInfo>?): String {
    if (infos.isNullOrEmpty()) return "count=0"
    val items = infos.take(6).joinToString("; ") { info ->
        "type=${info.broadcastType} dist=${info.distance}m limit=${info.limitSpeed}"
    }
    return "count=${infos.size} [$items]"
}

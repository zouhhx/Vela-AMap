package com.zouhu.speedlimit.ui.screen

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zouhu.speedlimit.data.service.ServiceStatus
import com.zouhu.speedlimit.data.service.ServiceStatusStore
import com.zouhu.speedlimit.data.settings.AppSettings
import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.data.settings.SettingsRepository
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.ui.theme.SpeedLimitMeterTheme
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Dedicated Activity for Settings so entering/exiting uses the exact same native
 * hardware-composited Activity transition as AccelActivity and diagnostic screens,
 * without compositing over a live OpenGL TextureMapView.
 */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighRefreshRate()

        val repo = AppGraph.settingsRepository(this)
        observeKeepScreenOn(repo)

        setContent {
            val state = collectSettingsUi(repo)
            ThemedPageContent(appearanceMode = state.appearanceMode) {
                SettingsScreen(
                    state = state,
                    onThreshold = { v -> lifecycleScope.launch { repo.setThreshold(v) } },
                    onTts = { v -> lifecycleScope.launch { repo.setTtsEnabled(v) } },
                    onNavVoiceSource = { v -> lifecycleScope.launch { repo.setNavVoiceSource(v) } },
                    onBaiduVoiceMode = { v -> lifecycleScope.launch { repo.setBaiduVoiceMode(v) } },
                    onMimoVoice = { v -> lifecycleScope.launch { repo.setMimoVoice(v) } },
                    onKeepScreenOn = { v -> lifecycleScope.launch { repo.setKeepScreenOn(v) } },
                    onAppearanceMode = { v -> lifecycleScope.launch { repo.setAppearanceMode(v) } },
                    onMapStyle = { v -> lifecycleScope.launch { repo.setMapStyle(v) } },
                    onNavCameraHeight = { v -> lifecycleScope.launch { repo.setNavCameraHeight(v) } },
                    onOpenDataServices = {
                        runCatching {
                            startActivity(Intent(this, DataServicesActivity::class.java))
                        }
                    },
                    onClose = { finish() },
                )
            }
        }
    }
}

/**
 * Dedicated Activity for Data Services & Keys so push/pop transitions and back-stack
 * scroll preservation match every other Settings subpage natively.
 */
class DataServicesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestHighRefreshRate()

        val repo = AppGraph.settingsRepository(this)
        observeKeepScreenOn(repo)

        setContent {
            val state = collectSettingsUi(repo)
            ThemedPageContent(appearanceMode = state.appearanceMode) {
                DataServicesPage(
                    state = state,
                    onSaveServerAk = { v -> lifecycleScope.launch { repo.setDirectAk(v) } },
                    onSaveMimoKey = { v -> lifecycleScope.launch { repo.setMimoKey(v) } },
                    onSaveMapAk = { v -> lifecycleScope.launch { repo.setMapAk(v) } },
                    onResetServerAk = { lifecycleScope.launch { repo.resetDirectAk() } },
                    onResetMimoKey = { lifecycleScope.launch { repo.resetMimoKey() } },
                    onResetMapAk = { lifecycleScope.launch { repo.resetMapAk() } },
                    onBack = { finish() },
                )
            }
        }
    }
}

@Composable
private fun ComponentActivity.ThemedPageContent(
    appearanceMode: String,
    content: @Composable () -> Unit,
) {
    val dark = ThemePolicy.isAppDark(appearanceMode, isSystemInDarkTheme())
    LaunchedEffect(dark) {
        window.setBackgroundDrawable(ColorDrawable(if (dark) 0xFF000000.toInt() else 0xFFF2F2F7.toInt()))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    SpeedLimitMeterTheme(darkTheme = dark, content = content)
}

@Composable
private fun collectSettingsUi(repo: SettingsRepository): SettingsUi {
    val initial = remember(repo) { repo.latest.toSettingsUi(ServiceStatusStore.state.value) }
    val flow = remember(repo) {
        combine(repo.settings, ServiceStatusStore.state) { settings, status ->
            settings.toSettingsUi(status)
        }.distinctUntilChanged()
    }
    val state by flow.collectAsStateWithLifecycle(initialValue = initial)
    return state
}

private fun AppSettings.toSettingsUi(serviceStatus: ServiceStatus): SettingsUi = SettingsUi(
    thresholdPct = thresholdPct,
    keepScreenOn = keepScreenOn,
    ttsEnabled = ttsEnabled,
    navVoiceSource = navVoiceSource,
    baiduVoiceMode = baiduVoiceMode,
    mimoVoice = mimoVoice,
    appearanceMode = appearanceMode,
    mapStyle = mapStyle,
    navCameraHeight = navCameraHeight,
    serverAkMasked = SecretRedaction.mask(directAk),
    serverAkConfigured = directAk.isNotBlank(),
    serverSkMasked = SecretRedaction.mask(serverSk),
    serverSkConfigured = serverSk.isNotBlank(),
    mimoMasked = SecretRedaction.mask(mimoKey),
    mimoConfigured = mimoKey.isNotBlank(),
    mapAkMasked = SecretRedaction.mask(mapAk),
    mapAkConfigured = mapAk.isNotBlank(),
    serviceStatus = serviceStatus,
)

private fun ComponentActivity.observeKeepScreenOn(repo: SettingsRepository) {
    lifecycleScope.launch {
        repo.settings.collect { s ->
            if (s.keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun ComponentActivity.requestHighRefreshRate() {
    // Deferred past the first frame: `defaultDisplay` + `supportedModes` + the attributes
    // write are three synchronous binder calls, and running them before the first
    // composition pushed them in front of the page transition.
    window.decorView.post {
        val maxHz = windowManager.defaultDisplay.supportedModes.maxOfOrNull { it.refreshRate }
            ?: return@post
        if (maxHz > 60f) {
            window.attributes = window.attributes.apply { preferredRefreshRate = maxHz }
        }
    }
}

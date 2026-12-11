package com.zouhu.speedlimit.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zouhu.speedlimit.data.map.baidu.BaiduMapSdk
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.service.CruiseService
import com.zouhu.speedlimit.ui.screen.CruiseScreen
import com.zouhu.speedlimit.ui.theme.SpeedLimitMeterTheme
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pendingStart = false
    private var serviceStarted = false

    /**
     * Read-only mirror of the location permission for the UI. It is written from the
     * existing permission paths only; the service-start state machine
     * (`pendingStart` / `serviceStarted` / `startCruiseService`) is deliberately untouched.
     */
    private val locationGranted = MutableStateFlow(false)

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val granted = res[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            res[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        locationGranted.value = granted
        if (granted) {
            // A coarse→fine upgrade must add the GPS/fused listeners to the running
            // location flow; starting the service alone did not re-register them (F07).
            AppGraph.locationRepository(this).refreshPermissions()
            pendingStart = true
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                pendingStart = false
                serviceStarted = true
                startCruiseService()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BaiduMapSdk.initialize(this)
        // Single crash sink. NavTrace also re-arms itself after the navi SDK replaces
        // the default handler at init (that handler exits the process silently).
        NavTrace.init(this)

        if (hasLocationPermission()) {
            pendingStart = true
            locationGranted.value = true
        } else {
            locationGranted.value = false
            val perms = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            permLauncher.launch(perms.toTypedArray())
        }

        val settingsRepo = AppGraph.settingsRepository(this)
        scope.launch {
            settingsRepo.settings.collect { s ->
                if (s.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        setContent {
            val appearanceFlow = remember(settingsRepo) {
                settingsRepo.settings.map { it.appearanceMode }.distinctUntilChanged()
            }
            val appearanceMode by appearanceFlow.collectAsStateWithLifecycle(
                initialValue = settingsRepo.latest.appearanceMode,
            )
            val appDark = ThemePolicy.isAppDark(appearanceMode, isSystemInDarkTheme())
            SideEffect {
                window.setBackgroundDrawable(ColorDrawable(if (appDark) 0xFF000000.toInt() else 0xFFF2F2F7.toInt()))
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !appDark
                    isAppearanceLightNavigationBars = !appDark
                }
            }
            SpeedLimitMeterTheme(darkTheme = appDark) {
                val viewModel: CruiseViewModel = viewModel()
                val granted by locationGranted.collectAsStateWithLifecycle()
                CruiseScreen(viewModel, locationGranted = granted)
            }
        }

        requestHighRefreshRate()
    }

    // Ask the panel for its highest refresh rate so the home⇄map scale transition can
    // run at 120fps on high-refresh displays. Window/UI hint only; the cruise service,
    // location and permission logic are untouched.
    @Suppress("DEPRECATION")
    private fun requestHighRefreshRate() {
        // Deferred past the first frame so the three synchronous binder calls do not sit
        // in front of the first composition.
        window.decorView.post {
            val maxHz = windowManager.defaultDisplay.supportedModes.maxOfOrNull { it.refreshRate }
                ?: return@post
            if (maxHz > 60f) {
                window.attributes = window.attributes.apply { preferredRefreshRate = maxHz }
            }
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onResume() {
        super.onResume()
        val granted = hasLocationPermission()
        locationGranted.value = granted
        if (granted) {
            // Idempotent: adds GPS/fused listeners if the user upgraded Coarse -> Fine in
            // system Settings while away from the Activity (F07).
            AppGraph.locationRepository(this).refreshPermissions()
            // Restart CruiseService if it was stopped while MainActivity stayed in memory
            // (e.g. Android 13+ Quick Settings Active Apps "Stop") or not yet started.
            if (!serviceStarted || pendingStart || !AppGraph.isServiceActive) {
                pendingStart = false
                serviceStarted = true
                startCruiseService()
            }
        }
    }

    private fun startCruiseService() {
        runCatching {
            startForegroundService(Intent(this, CruiseService::class.java))
        }.onFailure {
            NavTrace.log("APP", "startCruiseService failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
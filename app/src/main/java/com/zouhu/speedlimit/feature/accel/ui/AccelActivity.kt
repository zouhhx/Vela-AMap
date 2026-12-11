package com.zouhu.speedlimit.feature.accel.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.feature.accel.AccelViewModel
import com.zouhu.speedlimit.ui.theme.SpeedLimitMeterTheme
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Standalone performance-test host, reached only from Settings.
 *
 * The cruise home is untouched: no zero-to-100 button, overlay or lifecycle change is
 * added to CruiseScreen. This activity reads the app's existing location StateFlow and
 * uses the ported pure-Java acceleration core.
 */
class AccelActivity : AppCompatActivity() {
    private val viewModel: AccelViewModel by viewModels()

    /** Read-only mirror so the screen can distinguish "no permission" from "no satellite". */
    private val locationGranted = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsRepo = AppGraph.settingsRepository(this)
        if (settingsRepo.latest.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        lifecycleScope.launch {
            settingsRepo.settings
                .map { it.keepScreenOn }
                .distinctUntilChanged()
                .collect { keepOn ->
                    if (keepOn) {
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
                val granted by locationGranted.collectAsStateWithLifecycle()
                AccelScreen(
                    viewModel = viewModel,
                    onBack = { finish() },
                    locationGranted = granted,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val granted = hasFine || hasCoarse
        locationGranted.value = granted
        if (granted) {
            AppGraph.locationRepository(this).apply {
                acquire(com.zouhu.speedlimit.data.location.LocationRepository.OWNER_ACCEL)
                refreshPermissions()
            }
        }
        viewModel.onHostStart()
    }

    override fun onStop() {
        viewModel.onHostStop()
        AppGraph.locationRepository(this).release(
            com.zouhu.speedlimit.data.location.LocationRepository.OWNER_ACCEL,
        )
        super.onStop()
    }
}

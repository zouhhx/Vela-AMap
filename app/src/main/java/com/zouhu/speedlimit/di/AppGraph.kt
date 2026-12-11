package com.zouhu.speedlimit.di

import android.content.Context
import com.zouhu.speedlimit.data.location.LocationRepository
import com.zouhu.speedlimit.data.log.CameraTrace
import com.zouhu.speedlimit.data.map.amap.AmapSdk
import com.zouhu.speedlimit.data.service.ServiceStatusStore
import com.zouhu.speedlimit.data.settings.SettingsRepository
import com.zouhu.speedlimit.provider.NoOpProvider
import com.zouhu.speedlimit.provider.SpeedLimitProvider
import com.zouhu.speedlimit.provider.amap.AmapCruiseProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

object AppGraph {
    val providerFlow = MutableStateFlow<SpeedLimitProvider>(NoOpProvider())
    val provider: SpeedLimitProvider get() = providerFlow.value
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile
    private var locationRepo: LocationRepository? = null
    @Volatile
    private var settingsRepo: SettingsRepository? = null
    @Volatile
    private var appContext: Context? = null
    private var initialized = false
    private var uiOwners = 0
    @Volatile
    private var serviceActive = false
    val isServiceActive: Boolean get() = serviceActive
    private val active: Boolean get() = uiOwners > 0 || serviceActive

    fun locationRepository(context: Context): LocationRepository =
        locationRepo ?: synchronized(this) {
            locationRepo ?: LocationRepository(context.applicationContext).also { locationRepo = it }
        }

    fun settingsRepository(context: Context): SettingsRepository =
        settingsRepo ?: synchronized(this) {
            settingsRepo ?: SettingsRepository(context.applicationContext).also { settingsRepo = it }
        }

    private fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        appContext = app
        CameraTrace.init(app)
        scope.launch {
            settingsRepository(app).migrateLegacySecrets()
            settingsRepository(app).settings
                .map { it.mapAk }
                .distinctUntilChanged()
                .collect { key -> useAmap(app, key) }
        }
    }

    private fun startProvider(feedCachedFix: Boolean) {
        provider.connect()
        provider.startCruise()
        if (feedCachedFix) locationRepo?.latest?.value?.let { provider.updateLocation(it) }
    }

    private fun stopIfUnused() {
        if (!active) {
            provider.stopCruise()
            provider.disconnect()
        }
    }

    fun attachUi(context: Context) {
        val wasActive = active
        uiOwners++
        initialize(context.applicationContext)
        if (!wasActive) startProvider(feedCachedFix = serviceActive)
    }

    fun detachUi() {
        uiOwners = (uiOwners - 1).coerceAtLeast(0)
        stopIfUnused()
    }

    fun attachService(context: Context) {
        val wasActive = active
        val wasServiceActive = serviceActive
        serviceActive = true
        initialize(context.applicationContext)
        if (!wasActive) {
            startProvider(feedCachedFix = true)
        } else if (!wasServiceActive) {
            locationRepo?.latest?.value?.let { provider.updateLocation(it) }
        }
    }

    fun detachService() {
        serviceActive = false
        provider.updateLocation(com.zouhu.speedlimit.domain.model.GpsSample())
        stopIfUnused()
    }

    private fun switchProvider(next: SpeedLimitProvider) {
        val old = provider
        if (old === next) return
        old.stopCruise()
        old.disconnect()
        old.close()
        providerFlow.value = next
        ServiceStatusStore.reset(configured = next !is NoOpProvider)
        if (active) startProvider(feedCachedFix = serviceActive)
    }

    private fun useAmap(context: Context, key: String) {
        if (key.isBlank()) {
            android.util.Log.w("VeloraProvider", "AMap key is empty; cruise cameras disabled")
            switchProvider(NoOpProvider())
            return
        }
        AmapSdk.initialize(context)
        if (provider is AmapCruiseProvider) return
        android.util.Log.i("VeloraProvider", "AMap AimlessMode cruise provider active")
        switchProvider(AmapCruiseProvider(context))
    }
}

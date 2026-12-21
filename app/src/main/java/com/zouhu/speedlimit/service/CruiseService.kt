package com.zouhu.speedlimit.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zouhu.speedlimit.R
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.domain.engine.SpeedFilter
import com.zouhu.speedlimit.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class CruiseService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val channelId = "cruise"
    private val notifId = 1
    private var locationJob: Job? = null
    private var attached = false

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(channelId, "巡航测速", NotificationManager.IMPORTANCE_LOW))
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!hasLocationPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(notifId, buildNotification(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(notifId, buildNotification(null))
            }
        } catch (e: Exception) {
            // Notification/FGS restrictions must never crash the app; degrade to stopped.
            stopSelf()
            return START_NOT_STICKY
        }
        if (locationJob?.isActive != true) {
            val locationRepo = AppGraph.locationRepository(this)
            AppGraph.attachService(this)
            attached = true
            locationRepo.acquire(com.zouhu.speedlimit.data.location.LocationRepository.OWNER_SERVICE)
            locationJob = scope.launch {
                // Provider updates follow new samples only, so a status expiry cannot
                // duplicate the same GPS point into the detection track.
                launch {
                    locationRepo.latest.collect { sample ->
                        AppGraph.provider.updateLocation(sample)
                    }
                }
                // The notification must follow the same validity as the gauge, throttled
                // to actual integer speed changes so Binder IPC is not spammed at 1–10 Hz.
                launch {
                    combine(locationRepo.latest, locationRepo.status) { sample, status ->
                        if (status.speed) SpeedFilter.filter(sample.speedKmh).roundToInt() else null
                    }
                        .distinctUntilChanged()
                        .collect { speed ->
                            getSystemService(NotificationManager::class.java)
                                .notify(notifId, buildNotification(speed))
                        }
                }
            }
        }
        // While-in-use location FGS must not auto-restart in background without Activity context.
        return START_NOT_STICKY
    }

    private fun buildNotification(speedKmh: Int?): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this, 0, launchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Vela AMap · 巡航中")
            .setContentText(if (speedKmh != null) "当前车速 $speedKmh km/h" else "限速巡航运行中")
            .setSmallIcon(R.drawable.ic_stat_velora)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (attached) {
            attached = false
            AppGraph.locationRepository(this).release(
                com.zouhu.speedlimit.data.location.LocationRepository.OWNER_SERVICE,
            )
            AppGraph.detachService()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
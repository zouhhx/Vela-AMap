package com.zouhu.speedlimit.data.nav

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock

internal interface NavWakeLockHandle {
    fun acquire(timeoutMs: Long)
    fun release()
}

/**
 * Manages the finite-timeout `PARTIAL_WAKE_LOCK` scoped strictly to active navigation
 * (`startGuide` -> `stop` / start failure / `release`) (CE-015).
 *
 * Crucially, arrival (`onArriveDestination` / `onEndEmulatorNavi`) must NOT release the lock
 * early: it stays held (and refreshed) until `stop()` exits navigation so post-arrival TTS
 * and delayed auto-exit (CE-010) cannot be frozen by screen-off CPU sleep. Free cruise mode
 * never acquires this lock.
 */
internal class NavWakeLockGuard(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val renewIntervalMs: Long = DEFAULT_RENEW_INTERVAL_MS,
) {
    private val lock = Any()
    private var handle: NavWakeLockHandle? = null
    private var held = false
    private var lastAcquiredAtMs = 0L

    val isHeld: Boolean
        get() = synchronized(lock) { held }

    fun acquire(factory: () -> NavWakeLockHandle?) {
        synchronized(lock) {
            val target = handle ?: factory()?.also { handle = it } ?: return
            runCatching {
                target.acquire(timeoutMs)
                held = true
                lastAcquiredAtMs = clockMs()
            }
        }
    }

    fun renewIfDue(force: Boolean = false) {
        synchronized(lock) {
            if (!held) return
            val target = handle ?: return
            val now = clockMs()
            if (!force && (now - lastAcquiredAtMs) < renewIntervalMs) return
            runCatching {
                target.acquire(timeoutMs)
                lastAcquiredAtMs = now
            }
        }
    }

    fun release(clearHandle: Boolean = false) {
        synchronized(lock) {
            val target = handle
            if (held && target != null) {
                runCatching { target.release() }
            }
            held = false
            lastAcquiredAtMs = 0L
            if (clearHandle) {
                handle = null
            }
        }
    }

    companion object {
        const val WAKE_LOCK_TAG = "Velora:amap-nav"
        const val DEFAULT_TIMEOUT_MS = 15 * 60_000L
        const val DEFAULT_RENEW_INTERVAL_MS = 5 * 60_000L

        fun createPlatformHandle(context: Context): NavWakeLockHandle? {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return null
            val wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
            }
            return object : NavWakeLockHandle {
                override fun acquire(timeoutMs: Long) {
                    wakeLock.acquire(timeoutMs)
                }

                override fun release() {
                    if (wakeLock.isHeld) {
                        wakeLock.release()
                    }
                }
            }
        }
    }
}

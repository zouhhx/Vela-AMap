package com.zouhu.speedlimit.feature.accel

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.zouhu.speedlimit.R
import com.zouhu.speedlimit.data.tts.VoiceConfig

/** Pure voice-to-raw-resource resolver for pre-baked local MiMo zero-to-100 clips. */
internal object AccelVoiceAssets {
    /** Default voice strictly for zero-to-100 callouts; independent from navigation TTS settings. */
    const val DEFAULT_VOICE: String = VoiceConfig.MIMO_VOICE_BINGTANG

    data class ClipPair(val res60: Int, val res100: Int)

    fun normalizeVoice(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed in VoiceConfig.VALID_MIMO_VOICES) trimmed else DEFAULT_VOICE
    }

    fun resolve(mimoVoice: String?): ClipPair = when (normalizeVoice(mimoVoice)) {
        VoiceConfig.MIMO_VOICE_DEFAULT -> ClipPair(R.raw.accel_default_60, R.raw.accel_default_100)
        VoiceConfig.MIMO_VOICE_MOLI -> ClipPair(R.raw.accel_moli_60, R.raw.accel_moli_100)
        VoiceConfig.MIMO_VOICE_SUDA -> ClipPair(R.raw.accel_suda_60, R.raw.accel_suda_100)
        VoiceConfig.MIMO_VOICE_BAIHUA -> ClipPair(R.raw.accel_baihua_60, R.raw.accel_baihua_100)
        else -> ClipPair(R.raw.accel_bingtang_60, R.raw.accel_bingtang_100)
    }
}

/**
 * Low-latency (<20 ms) offline SoundPool player for pre-generated MiMo "60" and "100" cues.
 *
 * Only loads the 2 clips matching the user's current MiMo voice selection, uses zero network,
 * writes zero temp files, and automatically releases native audio buffers in [release].
 */
internal class AccelVoiceCuePlayer(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val focusAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
    )
        .setAudioAttributes(focusAttrs)
        .build()
    private val abandonFocusRunnable = Runnable {
        runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
    }
    private val lock = Any()
    private var soundPool: SoundPool? = null
    private var loadedVoice: String? = null
    private var id60: Int = 0
    private var id100: Int = 0
    private val readyIds = HashSet<Int>()
    private var pendingCue: AccelVoiceCue? = null
    private var pendingAtMs: Long = 0L
    private var activeStreamId: Int = 0
    private var released = false

    fun prepare(mimoVoice: String? = AccelVoiceAssets.DEFAULT_VOICE) {
        val normalized = AccelVoiceAssets.normalizeVoice(mimoVoice)
        synchronized(lock) {
            if (released) return
            if (soundPool != null && loadedVoice == normalized && id60 != 0 && id100 != 0) {
                return
            }
            val pool = soundPool ?: createPool().also { soundPool = it }
            if (id60 != 0) {
                runCatching { pool.unload(id60) }
                readyIds.remove(id60)
                id60 = 0
            }
            if (id100 != 0) {
                runCatching { pool.unload(id100) }
                readyIds.remove(id100)
                id100 = 0
            }
            val pair = AccelVoiceAssets.resolve(normalized)
            loadedVoice = normalized
            id60 = runCatching { pool.load(appContext, pair.res60, 1) }.getOrDefault(0)
            id100 = runCatching { pool.load(appContext, pair.res100, 1) }.getOrDefault(0)
        }
    }

    fun play(cue: AccelVoiceCue) {
        synchronized(lock) {
            if (released) return
            val pool = soundPool ?: return
            val sampleId = when (cue) {
                AccelVoiceCue.SPEED_60 -> id60
                AccelVoiceCue.SPEED_100 -> id100
            }
            if (sampleId == 0) return
            if (readyIds.contains(sampleId)) {
                playLocked(pool, sampleId)
            } else {
                pendingCue = cue
                pendingAtMs = SystemClock.elapsedRealtime()
            }
        }
    }

    fun stop() {
        mainHandler.removeCallbacks(abandonFocusRunnable)
        runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
        synchronized(lock) {
            pendingCue = null
            if (activeStreamId != 0) {
                runCatching { soundPool?.stop(activeStreamId) }
                activeStreamId = 0
            }
        }
    }

    fun release() {
        mainHandler.removeCallbacks(abandonFocusRunnable)
        runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
        val pool = synchronized(lock) {
            released = true
            pendingCue = null
            readyIds.clear()
            id60 = 0
            id100 = 0
            activeStreamId = 0
            loadedVoice = null
            soundPool.also { soundPool = null }
        }
        runCatching { pool?.release() }
    }

    private fun createPool(): SoundPool {
        return SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(focusAttrs)
            .build()
            .apply {
                setOnLoadCompleteListener { pool, sampleId, status ->
                    if (status != 0) {
                        Log.w(TAG, "sound load failed id=$sampleId status=$status")
                        return@setOnLoadCompleteListener
                    }
                    synchronized(lock) {
                        if (released || pool !== soundPool) return@setOnLoadCompleteListener
                        readyIds.add(sampleId)
                        val pending = pendingCue
                        val expectedId = when (pending) {
                            AccelVoiceCue.SPEED_60 -> id60
                            AccelVoiceCue.SPEED_100 -> id100
                            null -> 0
                        }
                        val fresh = SystemClock.elapsedRealtime() - pendingAtMs <= PENDING_MAX_AGE_MS
                        if (pending != null && expectedId == sampleId && fresh) {
                            pendingCue = null
                            playLocked(pool, sampleId)
                        }
                    }
                }
            }
    }

    private fun playLocked(pool: SoundPool, sampleId: Int) {
        if (activeStreamId != 0) {
            runCatching { pool.stop(activeStreamId) }
        }
        runCatching { audioManager?.requestAudioFocus(focusRequest) }
        mainHandler.removeCallbacks(abandonFocusRunnable)
        mainHandler.postDelayed(abandonFocusRunnable, FOCUS_HOLD_MS)
        activeStreamId = runCatching {
            pool.play(sampleId, 1.0f, 1.0f, 1, 0, 1.0f)
        }.getOrDefault(0)
    }

    private companion object {
        const val TAG = "VeloraAccelCue"
        const val PENDING_MAX_AGE_MS = 1_000L
        const val FOCUS_HOLD_MS = 1_100L
    }
}

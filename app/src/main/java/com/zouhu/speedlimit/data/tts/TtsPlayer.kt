package com.zouhu.speedlimit.data.tts

import android.content.Context
import android.media.MediaPlayer
import android.os.PowerManager
import android.util.Base64
import android.util.Log
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.nav.NavTrace
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure JVM helper shaping Xiaomi MiMo-V2.5-TTS style instructions and spoken text.
 *
 * Keeps the proven `messages[user, assistant]` JSON schema untouched while:
 *  1. Inserting a clause comma between a distance in meters and a turning verb when absent
 *     (e.g. `300米左转` -> `300米，左转`), breaking the continuous triple-3rd-tone `mǐ-zuǒ-zhuǎn`
 *     cluster that can make generative TTS drift `转` into 4th tone (`zhuàn`);
 *  2. Appending an explicit 3rd-tone pronunciation reminder (`zhuǎn`) to the `user` style
 *     prompt whenever the utterance contains navigation turning words with `转`.
 */
internal object MimoTtsPrompt {
    const val BASE_STYLE_INSTRUCTION = "请用自然、清晰、标准的普通话导航播报语气。"
    const val TURN_PRONUNCIATION_HINT = "注意“左转”“右转”等转向词中的“转”字读第三声（zhuǎn）。"

    private val METER_BEFORE_TURN = Regex("([0-9一二三四五六七八九十百千万]米)(?=(?:稍向|向左|向右|向)?[左右]转)")
    private val TURN_POLYPHONE_WORDS = listOf("左转", "右转", "转弯", "转向", "转入")

    fun normalizeSpokenText(text: String): String =
        METER_BEFORE_TURN.replace(text.trim(), "$1，")

    fun buildStyleInstruction(text: String): String {
        val hasTurnWord = TURN_POLYPHONE_WORDS.any { text.contains(it) }
        return if (hasTurnWord) {
            "$BASE_STYLE_INSTRUCTION$TURN_PRONUNCIATION_HINT"
        } else {
            BASE_STYLE_INSTRUCTION
        }
    }
}

/** Pure JVM cache hygiene helper for temporary TTS WAV files. */
internal object TtsCacheCleaner {
    const val FILE_PREFIX = "velora-tts-"
    const val FILE_SUFFIX = ".wav"

    fun fileName(generation: Int, sequence: Long): String = "$FILE_PREFIX$generation-$sequence$FILE_SUFFIX"

    fun pruneOrphans(cacheDir: File, keepFile: File? = null): Int {
        val files = cacheDir.listFiles { file ->
            file.isFile &&
                file.name.startsWith(FILE_PREFIX) &&
                file.name.endsWith(FILE_SUFFIX)
        } ?: return 0
        var deleted = 0
        for (file in files) {
            if (keepFile != null && file.absolutePath == keepFile.absolutePath) continue
            if (runCatching { file.delete() }.getOrDefault(false)) deleted++
        }
        return deleted
    }
}

/**
 * Navigation voice: phone talks directly to Xiaomi MiMo TTS (no gateway).
 * The key is supplied by the settings repository (encrypted local storage) and
 * falls back to the build-time value for a local checkout. An empty key simply
 * disables speech; it never triggers a request.
 */
class TtsPlayer(
    private val context: Context,
    private val apiKeyProvider: () -> String = { BuildConfig.MIMO_API_KEY },
    private val voiceProvider: () -> String = { VoiceConfig.MIMO_VOICE_DEFAULT },
) : NavSpeaker {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()
    private val playerLock = Any()
    private var player: MediaPlayer? = null
    private var activeFile: File? = null
    private val fileSeq = AtomicLong(0L)
    private val cacheCleaned = AtomicBoolean(false)
    @Volatile
    private var lastText: String? = null
    private var activeCompletion: CancellableContinuation<Boolean>? = null
    private val powerManager =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val callLock = Any()

    @Volatile
    private var activeCall: Call? = null

    /** Incremented by [stop]; a response from an older navigation must not play. */
    @Volatile
    private var generation = 0

    override suspend fun speak(text: String, enabled: Boolean) {
        if (!enabled || text.isBlank() || text == lastText) return
        withWakeLock {
            speakInternal(text, awaitCompletion = false, dedupeLastText = true)
        }
    }

    override suspend fun speakAndWait(text: String, enabled: Boolean): Boolean {
        if (!enabled || text.isBlank()) return false
        return withWakeLock {
            speakInternal(text, awaitCompletion = true, dedupeLastText = false)
        }
    }

    private suspend fun <T> withWakeLock(block: suspend () -> T): T {
        // Screen-off playback needs the CPU to finish the request and start audio.
        // MediaPlayer's wake mode then covers the playback tail (VA-F03).
        val wakeLock = powerManager
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Velora:nav-tts")
            ?.apply {
                setReferenceCounted(false)
                runCatching { acquire(30_000L) }
            }
        return try {
            block()
        } finally {
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
        }
    }

    private suspend fun speakInternal(
        text: String,
        awaitCompletion: Boolean,
        dedupeLastText: Boolean,
    ): Boolean {
        val gen = generation
        val bytes = withContext(Dispatchers.IO) {
            if (cacheCleaned.compareAndSet(false, true)) {
                val keep = synchronized(playerLock) { activeFile }
                TtsCacheCleaner.pruneOrphans(context.cacheDir, keepFile = keep)
            }
            if (gen != generation) return@withContext null
            runCatching { directWav(text, gen) }
                .onFailure {
                    Log.w(TAG, "tts failed: ${it.javaClass.simpleName}")
                    NavTrace.log("TTS", "request failed=${it.javaClass.simpleName}: ${it.message}")
                }
                .getOrNull()
        } ?: return false
        // A navigation may have ended while the request was blocked in execute().
        if (gen != generation) return false
        val seq = fileSeq.incrementAndGet()
        val file = File(context.cacheDir, TtsCacheCleaner.fileName(gen, seq))
        val prepared = withContext(Dispatchers.IO) {
            val written = runCatching {
                file.writeBytes(bytes)
                true
            }.onFailure {
                Log.w(TAG, "tts cache write failed: ${it.javaClass.simpleName}")
            }.getOrDefault(false)
            if (!written || gen != generation) {
                runCatching { file.delete() }
                return@withContext null
            }
            prepareMediaPlayerOffMain(file, gen)
        } ?: return false
        var handedOff = false
        return try {
            if (gen != generation) return false
            withContext(Dispatchers.Main) {
                if (gen != generation) return@withContext false
                if (!awaitCompletion) {
                    handedOff = true
                    val played = startPreparedPlayer(prepared, file, gen, onFinished = null)
                    if (played && dedupeLastText) lastText = text
                    return@withContext played
                }
                suspendCancellableCoroutine { cont ->
                    val prev = synchronized(playerLock) {
                        activeCompletion.also { activeCompletion = cont }
                    }
                    if (prev != null && prev.isActive) prev.resume(false)
                    handedOff = true
                    val started = startPreparedPlayer(prepared, file, gen) { ok ->
                        val target = synchronized(playerLock) {
                            if (activeCompletion === cont) {
                                activeCompletion = null
                                cont
                            } else null
                        }
                        if (target != null && target.isActive) target.resume(ok)
                    }
                    if (!started) {
                        val target = synchronized(playerLock) {
                            if (activeCompletion === cont) {
                                activeCompletion = null
                                cont
                            } else null
                        }
                        if (target != null && target.isActive) target.resume(false)
                    } else {
                        if (dedupeLastText) lastText = text
                        cont.invokeOnCancellation {
                            val (mpToRelease, fileToDelete) = synchronized(playerLock) {
                                if (activeCompletion === cont) activeCompletion = null
                                if (player === prepared) {
                                    val mp = player.also { player = null }
                                    val f = activeFile.also { activeFile = null }
                                    mp to f
                                } else {
                                    null to null
                                }
                            }
                            runCatching { mpToRelease?.stop() }
                            runCatching { mpToRelease?.release() }
                            runCatching { (fileToDelete ?: file).delete() }
                        }
                    }
                }
            }
        } finally {
            if (!handedOff) {
                releasePrepared(prepared, file)
            }
        }
    }

    /**
     * Construct and synchronously prepare MediaPlayer on Dispatchers.IO so file I/O and
     * MediaServer binder IPC never stall Compose frames on the Main thread.
     */
    private fun prepareMediaPlayerOffMain(file: File, gen: Int): MediaPlayer? {
        var mp: MediaPlayer? = null
        return runCatching {
            val created = MediaPlayer()
            mp = created
            created.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            created.setDataSource(file.absolutePath)
            created.prepare()
            if (gen != generation) {
                releasePrepared(created, file)
                null
            } else {
                created
            }
        }.getOrElse {
            releasePrepared(mp, file)
            Log.w(TAG, "tts prepare failed: ${it.message}")
            null
        }
    }

    private fun startPreparedPlayer(
        created: MediaPlayer,
        file: File,
        gen: Int,
        onFinished: ((Boolean) -> Unit)?,
    ): Boolean {
        return runCatching {
            val (oldPlayer, oldFile) = synchronized(playerLock) {
                if (gen != generation) {
                    releasePrepared(created, file)
                    return false
                }
                val mp = player.also { player = null }
                val f = activeFile.also { activeFile = null }
                mp to f
            }
            runCatching { oldPlayer?.stop() }
            runCatching { oldPlayer?.release() }
            if (oldFile != null && oldFile.absolutePath != file.absolutePath) {
                runCatching { oldFile.delete() }
            }
            created.setOnCompletionListener { finished ->
                synchronized(playerLock) {
                    if (player === finished) {
                        player = null
                        if (activeFile?.absolutePath == file.absolutePath) activeFile = null
                    }
                }
                runCatching { finished.release() }
                runCatching { file.delete() }
                onFinished?.invoke(true)
            }
            created.setOnErrorListener { failed, _, _ ->
                synchronized(playerLock) {
                    if (player === failed) {
                        player = null
                        if (activeFile?.absolutePath == file.absolutePath) activeFile = null
                    }
                }
                runCatching { failed.release() }
                runCatching { file.delete() }
                onFinished?.invoke(false)
                true
            }
            val staleAfterRegister = synchronized(playerLock) {
                if (gen != generation) {
                    true
                } else {
                    player = created
                    activeFile = file
                    false
                }
            }
            if (staleAfterRegister) {
                releasePrepared(created, file)
                return false
            }
            created.start()
            true
        }.getOrElse {
            synchronized(playerLock) {
                if (player === created) {
                    player = null
                    if (activeFile?.absolutePath == file.absolutePath) activeFile = null
                }
            }
            releasePrepared(created, file)
            Log.w(TAG, "tts playback failed: ${it.message}")
            false
        }
    }

    private fun releasePrepared(mp: MediaPlayer?, file: File?) {
        runCatching { mp?.release() }
        runCatching { file?.delete() }
    }

    /**
     * Bound to navigation end (VA-N08): cancel the in-flight HTTP call, stop and release
     * the player, clean up its temporary WAV file, and let the next session speak again.
     * Coroutine cancellation alone does not interrupt OkHttp's blocking execute().
     */
    override fun stop() {
        generation++
        val call = synchronized(callLock) {
            activeCall.also { activeCall = null }
        }
        runCatching { call?.cancel() }
        val (mpToRelease, fileToDelete, contToCancel) = synchronized(playerLock) {
            val mp = player.also { player = null }
            val f = activeFile.also { activeFile = null }
            val cont = activeCompletion.also { activeCompletion = null }
            Triple(mp, f, cont)
        }
        runCatching { mpToRelease?.stop() }
        runCatching { mpToRelease?.release() }
        runCatching { fileToDelete?.delete() }
        lastText = null
        if (contToCancel != null && contToCancel.isActive) {
            contToCancel.resume(false)
        }
    }

    private fun directWav(text: String, gen: Int): ByteArray? {
        val key = apiKeyProvider().trim()
        val spokenText = MimoTtsPrompt.normalizeSpokenText(text)
        if (key.isBlank() || spokenText.isBlank() || spokenText.length > 500) return null
        val stylePrompt = MimoTtsPrompt.buildStyleInstruction(spokenText)
        val voice = VoiceConfig.normalizeMimoVoice(voiceProvider())
        val body = JSONObject()
            .put("model", "mimo-v2.5-tts")
            .put(
                "messages",
                JSONArray()
                    // MiMo TTS: user = style instruction, assistant = text to speak.
                    .put(JSONObject().put("role", "user").put("content", stylePrompt))
                    .put(JSONObject().put("role", "assistant").put("content", spokenText)),
            )
            .put("audio", JSONObject().put("format", "wav").put("voice", voice))
            .toString()
            .toRequestBody(JSON)
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $key")
            .post(body)
            .build()
        val call = client.newCall(request)
        synchronized(callLock) {
            if (gen != generation) return null
            activeCall = call
        }
        try {
            return call.execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "tts upstream status=${response.code}")
                    NavTrace.log("TTS", "upstream status=${response.code}")
                    return null
                }
                val json = JSONObject(response.body?.string() ?: return null)
                val base64 = json.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optJSONObject("audio")
                    ?.optString("data")
                    .orEmpty()
                if (base64.isBlank()) return null
                Base64.decode(base64, Base64.DEFAULT)
                    .takeIf { it.isNotEmpty() && it.size <= 2_000_000 }
            }
        } finally {
            synchronized(callLock) {
                if (activeCall === call) activeCall = null
            }
        }
    }

    fun release() {
        stop()
    }

    private companion object {
        const val TAG = "VeloraTts"
        const val ENDPOINT = "https://api.xiaomimimo.com/v1/chat/completions"
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

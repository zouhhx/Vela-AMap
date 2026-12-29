package com.zouhu.speedlimit.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.nav.NavTrace
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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
import java.io.IOException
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

    /**
     * Exact multi-character whole-word pronunciation hints for frequently misread place names
     * (CE-014). Never uses single-character matching so ordinary words are never misfired;
     * hints are placed strictly into the `user` style instruction without altering `assistant` text.
     */
    internal val RARE_PLACE_HINTS: List<Pair<String, String>> = listOf(
        "甪直" to "“甪直”的“甪”读 lù",
        "甪里" to "“甪里”的“甪”读 lù",
        "浒墅关" to "“浒墅关”的“浒”读 xǔ",
        "浒关" to "“浒关”的“浒”读 xǔ",
        "六合" to "“六合”的“六”读 lù",
        "栖霞" to "“栖霞”的“栖”读 qī",
        "盱眙" to "“盱眙”读 xū yí",
        "邳州" to "“邳州”的“邳”读 pī",
        "睢宁" to "“睢宁”的“睢”读 suī",
        "亳州" to "“亳州”的“亳”读 bó",
        "歙县" to "“歙县”的“歙”读 shè",
        "黟县" to "“黟县”的“黟”读 yī",
        "蚌埠" to "“蚌埠”读 bèng bù",
        "六安" to "“六安”的“六”读 lù",
        "台州" to "“台州”的“台”读 tāi",
        "丽水" to "“丽水”的“丽”读 lí",
        "嵊州" to "“嵊州”的“嵊”读 shèng",
        "乐清" to "“乐清”的“乐”读 yuè",
        "衢州" to "“衢州”的“衢”读 qú",
        "鄞州" to "“鄞州”的“鄞”读 yín",
        "番禺" to "“番禺”读 pān yú",
        "东莞" to "“东莞”的“莞”读 guǎn",
        "佛山" to "“佛山”的“佛”读 fó",
        "涪陵" to "“涪陵”的“涪”读 fú",
        "犍为" to "“犍为”读 qián wéi",
        "邛崃" to "“邛崃”读 qióng lái",
        "郫都" to "“郫都”的“郫”读 pí",
        "珲春" to "“珲春”的“珲”读 hún",
        "蔚县" to "“蔚县”的“蔚”读 yù",
        "蔚州" to "“蔚州”的“蔚”读 yù",
        "浚县" to "“浚县”的“浚”读 xùn",
        "洪洞" to "“洪洞”的“洞”读 tóng",
        "大埔" to "“大埔”的“埔”读 bù",
        "黄埔" to "“黄埔”的“埔”读 pǔ",
        "长乐" to "“长乐”的“乐”读 lè",
        "曲阜" to "“曲阜”的“阜”读 fù",
        "单县" to "“单县”的“单”读 shàn",
        "莘县" to "“莘县”的“莘”读 shēn",
        "莘庄" to "“莘庄”的“莘”读 xīn",
        "铅山" to "“铅山”的“铅”读 yán",
        "监利" to "“监利”的“监”读 jiàn",
        "潜江" to "“潜江”的“潜”读 qián",
        "渑池" to "“渑池”的“渑”读 miǎn",
        "泌阳" to "“泌阳”的“泌”读 bì",
        "中牟" to "“中牟”的“牟”读 mù",
        "涡阳" to "“涡阳”的“涡”读 guō",
        "枞阳" to "“枞阳”的“枞”读 zōng",
        "砀山" to "“砀山”的“砀”读 dàng",
        "濉溪" to "“濉溪”的“濉”读 suī",
        "东阿" to "“东阿”的“阿”读 ē",
        "阿房宫" to "“阿房宫”读 ē páng gōng",
        "什刹海" to "“什刹海”读 shí chà hǎi",
        "解州" to "“解州”的“解”读 xiè",
        "大城" to "“大城”的“大”读 dài",
        "重固" to "“重固”的“重”读 chóng",
        "重元寺" to "“重元寺”的“重”读 chóng",
    )

    fun normalizeSpokenText(text: String): String =
        METER_BEFORE_TURN.replace(text.trim(), "$1，")

    fun buildStyleInstruction(text: String, extraHints: List<String> = emptyList()): String {
        val sb = StringBuilder(BASE_STYLE_INSTRUCTION)
        if (TURN_POLYPHONE_WORDS.any { text.contains(it) }) {
            sb.append(TURN_PRONUNCIATION_HINT)
        }
        val hints = LinkedHashSet<String>()
        for ((word, hint) in RARE_PLACE_HINTS) {
            if (text.contains(word)) {
                hints += hint
            }
        }
        for (extra in extraHints) {
            val cleaned = extra.trim()
            if (cleaned.isNotEmpty()) {
                hints += cleaned
            }
        }
        if (hints.isNotEmpty()) {
            sb.append("读音提示：").append(hints.joinToString("；")).append("。")
        }
        return sb.toString()
    }
}

/** Pure JVM retry policy for transient network IOExceptions during MiMo TTS synthesis (CE-015 / CE-022). */
internal object TtsRetryPolicy {
    const val MAX_IO_RETRIES = TtsPlaybackPolicy.MAX_IO_RETRIES
    const val IO_RETRY_DELAY_MS = TtsPlaybackPolicy.IO_RETRY_DELAY_MS

    fun shouldRetryIo(
        attempt: Int,
        isCancelled: Boolean,
        generationMatches: Boolean,
        elapsedMs: Long = 0L,
        isTimeout: Boolean = false,
    ): Boolean = TtsPlaybackPolicy.shouldRetryIo(
        attempt = attempt,
        elapsedMs = elapsedMs,
        isTimeout = isTimeout,
        isCancelled = isCancelled,
        generationMatches = generationMatches,
    )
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
 * Navigation voice: phone talks directly to Xiaomi MiMo TTS (no gateway), with a bounded
 * 4.5 s call timeout, post-synthesis staleness guard, per-stage OkHttp timing telemetry, and
 * automatic offline Android `TextToSpeech` fallback on timeout / failure / blank API key (CE-022).
 */
class TtsPlayer(
    private val context: Context,
    private val apiKeyProvider: () -> String = { BuildConfig.MIMO_API_KEY },
    private val voiceProvider: () -> String = { VoiceConfig.MIMO_VOICE_DEFAULT },
) : NavSpeaker {
    private val client = OkHttpClient.Builder()
        .callTimeout(TtsPlaybackPolicy.CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .connectTimeout(TtsPlaybackPolicy.CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(TtsPlaybackPolicy.READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(TtsPlaybackPolicy.WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .eventListenerFactory { call ->
            TtsHttpTimingListener(call.request().tag(TtsHttpTimingTag::class.java))
        }
        .build()
    private val playerLock = Any()
    private var player: MediaPlayer? = null
    private var activeFile: File? = null
    private var focusOwner: Any? = null
    private val fileSeq = AtomicLong(0L)
    private val cacheCleaned = AtomicBoolean(false)
    @Volatile
    private var lastText: String? = null
    private var activeCompletion: CancellableContinuation<Boolean>? = null
    private val powerManager =
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val navAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
    )
        .setAudioAttributes(navAudioAttributes)
        .build()
    private val localFallback = LocalTtsFallback(
        context = context.applicationContext,
        navAudioAttributes = navAudioAttributes,
        onAcquireAudioFocus = { owner -> acquireNavAudioFocus(owner) },
        onAbandonAudioFocus = { owner -> abandonNavAudioFocusIfOwner(owner) },
    )

    private val callLock = Any()

    @Volatile
    private var activeCall: Call? = null

    /** Incremented by [stop]; a response from an older navigation must not play. */
    @Volatile
    private var generation = 0

    override suspend fun speak(text: String, enabled: Boolean, styleHints: List<String>) {
        if (!enabled || text.isBlank() || text == lastText) return
        withWakeLock {
            speakInternal(text, styleHints, awaitCompletion = false, dedupeLastText = true)
        }
    }

    override suspend fun speakAndWait(
        text: String,
        enabled: Boolean,
        styleHints: List<String>,
    ): Boolean {
        if (!enabled || text.isBlank()) return false
        return withWakeLock {
            speakInternal(text, styleHints, awaitCompletion = true, dedupeLastText = false)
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

    private fun acquireNavAudioFocus(owner: Any) {
        val shouldRequest = synchronized(playerLock) {
            val wasEmpty = focusOwner == null
            focusOwner = owner
            wasEmpty
        }
        if (shouldRequest) {
            runCatching { audioManager?.requestAudioFocus(focusRequest) }
        }
    }

    private fun abandonNavAudioFocusIfOwner(owner: Any?) {
        val shouldAbandon = synchronized(playerLock) {
            when {
                owner == null -> {
                    val had = focusOwner != null
                    focusOwner = null
                    had
                }
                focusOwner === owner -> {
                    focusOwner = null
                    true
                }
                else -> false
            }
        }
        if (shouldAbandon) {
            runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
        }
    }

    private suspend fun speakInternal(
        text: String,
        styleHints: List<String>,
        awaitCompletion: Boolean,
        dedupeLastText: Boolean,
    ): Boolean {
        val gen = generation
        val spokenText = MimoTtsPrompt.normalizeSpokenText(text)
        if (spokenText.isBlank() || spokenText.length > 500) return false
        val startMs = SystemClock.elapsedRealtime()
        val bytes = withContext(Dispatchers.IO) {
            if (cacheCleaned.compareAndSet(false, true)) {
                val keep = synchronized(playerLock) { activeFile }
                TtsCacheCleaner.pruneOrphans(context.cacheDir, keepFile = keep)
            }
            var attempt = 0
            var result: ByteArray? = null
            while (true) {
                if (gen != generation || !isActive) break
                try {
                    result = directWav(spokenText, gen, styleHints)
                    break
                } catch (e: IOException) {
                    val elapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
                    val isTimeout = TtsPlaybackPolicy.isTimeoutException(e)
                    val cancelled = !isActive || gen != generation
                    if (TtsRetryPolicy.shouldRetryIo(
                            attempt = attempt,
                            isCancelled = cancelled,
                            generationMatches = gen == generation,
                            elapsedMs = elapsedMs,
                            isTimeout = isTimeout,
                        )
                    ) {
                        attempt++
                        NavTrace.log("TTS", "retry IOException attempt=$attempt elapsed=${elapsedMs}ms: ${e.javaClass.simpleName}")
                        delay(TtsRetryPolicy.IO_RETRY_DELAY_MS)
                        continue
                    }
                    Log.w(TAG, "tts failed: ${e.javaClass.simpleName}")
                    NavTrace.log("TTS", "request failed=${e.javaClass.simpleName} timeout=$isTimeout elapsed=${elapsedMs}ms")
                    break
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    Log.w(TAG, "tts failed: ${e.javaClass.simpleName}")
                    NavTrace.log("TTS", "request failed=${e.javaClass.simpleName}: ${e.message}")
                    break
                }
            }
            result
        }
        // A navigation may have ended or been preempted while the request was blocked in execute().
        if (gen != generation || !currentCoroutineContext().isActive) return false

        val synthElapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
        if (bytes != null) {
            if (TtsPlaybackPolicy.isStaleAfterSynthesis(synthElapsedMs)) {
                NavTrace.log("TTS", "drop stale after synthesis elapsed=${synthElapsedMs}ms")
                return false
            }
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
            }
            if (prepared != null) {
                val prePlayElapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
                if (gen != generation || TtsPlaybackPolicy.isStaleAfterSynthesis(prePlayElapsedMs)) {
                    releasePrepared(prepared, file)
                    if (gen == generation) {
                        NavTrace.log("TTS", "drop stale after prepare elapsed=${prePlayElapsedMs}ms")
                    }
                    return false
                }
                var handedOff = false
                return try {
                    if (gen != generation) return false
                    withContext(Dispatchers.Main) {
                        if (gen != generation) return@withContext false
                        // Stop any overlapping local fallback utterance before MediaPlayer starts.
                        localFallback.stop()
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
                                    abandonNavAudioFocusIfOwner(prepared)
                                }
                            }
                        }
                    }
                } finally {
                    if (!handedOff) {
                        releasePrepared(prepared, file)
                        abandonNavAudioFocusIfOwner(prepared)
                    } else if (awaitCompletion) {
                        // Guarantee audio focus is always abandoned when speakAndWait finishes or is
                        // cancelled via preemption (CancellationException), without stealing focus from
                        // a newer MediaPlayer that already replaced `prepared`.
                        abandonNavAudioFocusIfOwner(prepared)
                    }
                }
            }
        }

        val fallbackElapsedMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(0L)
        if (!TtsPlaybackPolicy.shouldFallbackToLocal(
                onlineSucceeded = false,
                isCancelled = !currentCoroutineContext().isActive,
                generationMatches = gen == generation,
                elapsedMs = fallbackElapsedMs,
            )
        ) {
            if (gen == generation && currentCoroutineContext().isActive) {
                NavTrace.log("TTS", "drop stale skip fallback elapsed=${fallbackElapsedMs}ms")
            }
            return false
        }
        NavTrace.log("TTS", "fallback local elapsed=${fallbackElapsedMs}ms")
        val localOk = localFallback.speak(spokenText, awaitCompletion = awaitCompletion)
        if (localOk && dedupeLastText && gen == generation) {
            lastText = text
        }
        return localOk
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
            // Must be configured BEFORE prepare() so AudioFlinger routes playback as navigation speech.
            created.setAudioAttributes(navAudioAttributes)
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
                abandonNavAudioFocusIfOwner(finished)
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
                abandonNavAudioFocusIfOwner(failed)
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
            acquireNavAudioFocus(created)
            created.start()
            true
        }.getOrElse {
            synchronized(playerLock) {
                if (player === created) {
                    player = null
                    if (activeFile?.absolutePath == file.absolutePath) activeFile = null
                }
            }
            abandonNavAudioFocusIfOwner(created)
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
     * the player, abandon audio focus, clean up its temporary WAV file, and let the next
     * session speak again. Coroutine cancellation alone does not interrupt OkHttp's blocking execute().
     */
    override fun stop() {
        generation++
        val call = synchronized(callLock) {
            activeCall.also { activeCall = null }
        }
        runCatching { call?.cancel() }
        localFallback.stop()
        val (mpToRelease, fileToDelete, contToCancel) = synchronized(playerLock) {
            val mp = player.also { player = null }
            val f = activeFile.also { activeFile = null }
            val cont = activeCompletion.also { activeCompletion = null }
            Triple(mp, f, cont)
        }
        abandonNavAudioFocusIfOwner(null)
        runCatching { mpToRelease?.stop() }
        runCatching { mpToRelease?.release() }
        runCatching { fileToDelete?.delete() }
        lastText = null
        if (contToCancel != null && contToCancel.isActive) {
            contToCancel.resume(false)
        }
    }

    private fun directWav(spokenText: String, gen: Int, styleHints: List<String>): ByteArray? {
        val key = apiKeyProvider().trim()
        if (key.isBlank() || spokenText.isBlank() || spokenText.length > 500) return null
        val stylePrompt = MimoTtsPrompt.buildStyleInstruction(spokenText, styleHints)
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
        val timingTag = TtsHttpTimingTag()
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $key")
            .tag(TtsHttpTimingTag::class.java, timingTag)
            .post(body)
            .build()
        val call = client.newCall(request)
        synchronized(callLock) {
            if (gen != generation) return null
            activeCall = call
        }
        var responseStatus: Int? = null
        var errorName: String? = null
        try {
            return call.execute().use { response ->
                val status = response.code
                responseStatus = status
                if (!response.isSuccessful) {
                    Log.w(TAG, "tts upstream status=$status")
                    return null
                }
                val rawBody = response.body?.string() ?: return null
                val json = JSONObject(rawBody)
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
        } catch (e: IOException) {
            errorName = e.javaClass.simpleName
            if (call.isCanceled() || gen != generation) return null
            throw e
        } finally {
            NavTrace.log("TTS", timingTag.metrics.formatTrace(status = responseStatus, errorName = errorName))
            synchronized(callLock) {
                if (activeCall === call) activeCall = null
            }
        }
    }

    fun release() {
        stop()
        localFallback.release()
    }

    private companion object {
        const val TAG = "VeloraTts"
        const val ENDPOINT = "https://api.xiaomimimo.com/v1/chat/completions"
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

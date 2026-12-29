package com.zouhu.speedlimit.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.zouhu.speedlimit.data.nav.NavTrace
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * Offline Android system [TextToSpeech] fallback shared with [TtsPlayer] (CE-022).
 *
 * Warms up asynchronously on construction, shares [TtsPlayer]'s navigation [AudioAttributes] and
 * transient-ducking audio-focus ownership token, supports both fire-and-forget and `speakAndWait`,
 * and shuts down cleanly on [release]. Requires `<queries>` `TTS_SERVICE` in `AndroidManifest.xml`
 * on Android 11+.
 */
internal class LocalTtsFallback(
    context: Context,
    private val navAudioAttributes: AudioAttributes,
    private val onAcquireAudioFocus: (Any) -> Unit,
    private val onAbandonAudioFocus: (Any) -> Unit,
) {
    private val lock = Any()
    private val released = AtomicBoolean(false)
    private val utteranceSeq = AtomicLong(0L)
    private val ready = CompletableDeferred<Boolean>()

    private var engine: TextToSpeech? = null
    private var activeUtteranceId: String? = null
    private var activeFocusToken: Any? = null
    private var activeCompletion: CancellableContinuation<Boolean>? = null

    init {
        val appContext = context.applicationContext
        val created = runCatching {
            TextToSpeech(appContext) { status ->
                onEngineInit(status)
            }
        }.onFailure { err ->
            Log.w(TAG, "local tts init threw: ${err.javaClass.simpleName}")
            NavTrace.log("TTS", "local init threw=${err.javaClass.simpleName}")
            ready.complete(false)
        }.getOrNull()
        synchronized(lock) {
            if (released.get()) {
                runCatching { created?.shutdown() }
                ready.complete(false)
            } else {
                engine = created
                if (created == null) ready.complete(false)
            }
        }
    }

    private fun onEngineInit(status: Int) {
        val tts = synchronized(lock) {
            if (released.get()) null else engine
        }
        if (tts == null || status != TextToSpeech.SUCCESS) {
            NavTrace.log("TTS", "local init failed status=$status")
            ready.complete(false)
            return
        }
        val ok = runCatching {
            tts.setAudioAttributes(navAudioAttributes)
            val langResult = selectChineseLocale(tts)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                NavTrace.log("TTS", "local zh locale unavailable code=$langResult")
            }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    finishUtterance(utteranceId, ok = true)
                }

                @Deprecated("Deprecated in Java")
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onError(utteranceId: String?) {
                    finishUtterance(utteranceId, ok = false)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    NavTrace.log("TTS", "local error code=$errorCode")
                    finishUtterance(utteranceId, ok = false)
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    finishUtterance(utteranceId, ok = false)
                }
            })
            true
        }.onFailure { err ->
            NavTrace.log("TTS", "local config failed=${err.javaClass.simpleName}")
        }.getOrDefault(false)
        ready.complete(ok)
    }

    private fun selectChineseLocale(tts: TextToSpeech): Int {
        for (locale in listOf(Locale.SIMPLIFIED_CHINESE, Locale.CHINA, Locale.CHINESE)) {
            val res = runCatching { tts.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                return res
            }
        }
        return TextToSpeech.LANG_NOT_SUPPORTED
    }

    private fun finishUtterance(utteranceId: String?, ok: Boolean) {
        val (cont, token) = synchronized(lock) {
            if (utteranceId != null && activeUtteranceId != null && activeUtteranceId != utteranceId) {
                return
            }
            activeUtteranceId = null
            val c = activeCompletion.also { activeCompletion = null }
            val t = activeFocusToken.also { activeFocusToken = null }
            c to t
        }
        if (token != null) onAbandonAudioFocus(token)
        if (cont != null && cont.isActive) cont.resume(ok)
    }

    suspend fun speak(text: String, awaitCompletion: Boolean): Boolean {
        if (released.get() || text.isBlank()) return false
        val isReady = withTimeoutOrNull(INIT_WAIT_MS) { ready.await() } == true
        if (!isReady || released.get()) return false
        val tts = synchronized(lock) { if (released.get()) null else engine } ?: return false

        val utteranceId = "velora-local-${utteranceSeq.incrementAndGet()}"
        val focusToken = Any()

        if (!awaitCompletion) {
            val prevToken = synchronized(lock) {
                if (released.get()) return false
                val prev = activeFocusToken
                val prevCont = activeCompletion.also { activeCompletion = null }
                if (prevCont != null && prevCont.isActive) prevCont.resume(false)
                activeUtteranceId = utteranceId
                activeFocusToken = focusToken
                prev
            }
            if (prevToken != null) onAbandonAudioFocus(prevToken)
            onAcquireAudioFocus(focusToken)
            val rc = runCatching {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
            }.getOrDefault(TextToSpeech.ERROR)
            if (rc != TextToSpeech.SUCCESS) {
                finishUtterance(utteranceId, ok = false)
                return false
            }
            return true
        }

        return try {
            suspendCancellableCoroutine { cont ->
                val (prevCont, prevToken) = synchronized(lock) {
                    if (released.get()) {
                        cont.resume(false)
                        return@suspendCancellableCoroutine
                    }
                    val pc = activeCompletion.also { activeCompletion = cont }
                    val pt = activeFocusToken.also { activeFocusToken = focusToken }
                    activeUtteranceId = utteranceId
                    pc to pt
                }
                if (prevToken != null) onAbandonAudioFocus(prevToken)
                if (prevCont != null && prevCont.isActive) prevCont.resume(false)

                onAcquireAudioFocus(focusToken)
                val rc = runCatching {
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
                }.getOrDefault(TextToSpeech.ERROR)
                if (rc != TextToSpeech.SUCCESS) {
                    finishUtterance(utteranceId, ok = false)
                } else {
                    cont.invokeOnCancellation {
                        val shouldStop = synchronized(lock) {
                            val match = activeUtteranceId == utteranceId
                            if (match) {
                                activeUtteranceId = null
                                activeCompletion = null
                                activeFocusToken = null
                            }
                            match
                        }
                        if (shouldStop) {
                            runCatching { tts.stop() }
                            onAbandonAudioFocus(focusToken)
                        }
                    }
                }
            }
        } finally {
            // Guarantee focus abandonment on any completion/cancellation path without stealing
            // focus from a newer utterance.
            val shouldAbandon = synchronized(lock) {
                if (activeFocusToken === focusToken) {
                    activeFocusToken = null
                    true
                } else {
                    false
                }
            }
            if (shouldAbandon) {
                onAbandonAudioFocus(focusToken)
            }
        }
    }

    fun stop() {
        val (tts, cont, token) = synchronized(lock) {
            activeUtteranceId = null
            val c = activeCompletion.also { activeCompletion = null }
            val t = activeFocusToken.also { activeFocusToken = null }
            Triple(engine, c, t)
        }
        runCatching { tts?.stop() }
        if (token != null) onAbandonAudioFocus(token)
        if (cont != null && cont.isActive) cont.resume(false)
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        ready.complete(false)
        val (tts, cont, token) = synchronized(lock) {
            activeUtteranceId = null
            val e = engine.also { engine = null }
            val c = activeCompletion.also { activeCompletion = null }
            val t = activeFocusToken.also { activeFocusToken = null }
            Triple(e, c, t)
        }
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        if (token != null) onAbandonAudioFocus(token)
        if (cont != null && cont.isActive) cont.resume(false)
    }

    private companion object {
        const val TAG = "VeloraLocalTts"
        const val INIT_WAIT_MS = 600L
    }
}

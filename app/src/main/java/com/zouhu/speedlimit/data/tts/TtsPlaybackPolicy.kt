package com.zouhu.speedlimit.data.tts

import java.io.InterruptedIOException
import java.net.SocketTimeoutException

/**
 * Pure JVM timeout, fast-retry, staleness, and offline-fallback policy for online MiMo TTS (CE-022).
 *
 * Prevents 16–43 s tail hangs and stale post-intersection playback:
 *  - Hard OkHttp [CALL_TIMEOUT_MS] (`4.5 s`) caps total connect + TLS + TTFB + body download;
 *  - At most one fast retry (`250 ms` delay) ONLY for non-timeout transient disconnects that failed
 *    within [FAST_RETRY_MAX_ELAPSED_MS] (`1.5 s`), never doubling a timed-out call;
 *  - Post-synthesis / post-failure staleness check drops utterances older than [MAX_SPEECH_AGE_MS]
 *    (`6 s`) so stale guidance is never spoken after passing an intersection;
 *  - Within the validity window, online failures / timeouts / blank API keys fall back to Android's
 *    offline system `TextToSpeech`, whereas preemption or navigation `stop()` NEVER triggers fallback.
 */
internal object TtsPlaybackPolicy {
    const val CALL_TIMEOUT_MS = 4_500L
    const val CONNECT_TIMEOUT_MS = 4_000L
    const val WRITE_TIMEOUT_MS = 4_000L
    const val READ_TIMEOUT_MS = 4_500L

    const val MAX_IO_RETRIES = 1
    const val IO_RETRY_DELAY_MS = 250L
    const val FAST_RETRY_MAX_ELAPSED_MS = 1_500L
    const val MAX_SPEECH_AGE_MS = 6_000L

    /** Returns true when [error] (or any cause in its chain) represents a call/socket timeout. */
    fun isTimeoutException(error: Throwable): Boolean {
        var cur: Throwable? = error
        var depth = 0
        while (cur != null && depth < 8) {
            if (cur is SocketTimeoutException || cur is InterruptedIOException) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    /** Only fast (`<= 1.5 s`) non-timeout disconnects may trigger the single quick retry. */
    fun shouldRetryIo(
        attempt: Int,
        elapsedMs: Long,
        isTimeout: Boolean,
        isCancelled: Boolean,
        generationMatches: Boolean,
    ): Boolean = attempt < MAX_IO_RETRIES &&
        !isTimeout &&
        elapsedMs in 0L..FAST_RETRY_MAX_ELAPSED_MS &&
        !isCancelled &&
        generationMatches

    /** Returns true once total wait/synthesis age exceeds [maxAgeMs] and playback must be dropped. */
    fun isStaleAfterSynthesis(
        elapsedMs: Long,
        maxAgeMs: Long = MAX_SPEECH_AGE_MS,
    ): Boolean = elapsedMs > maxAgeMs

    /**
     * Returns true when an online MiMo failure/timeout/blank-key should seamlessly fall back to
     * Android's local offline `TextToSpeech`. Never falls back after cancellation, `stop()`, or
     * staleness expiry.
     */
    fun shouldFallbackToLocal(
        onlineSucceeded: Boolean,
        isCancelled: Boolean,
        generationMatches: Boolean,
        elapsedMs: Long,
        maxAgeMs: Long = MAX_SPEECH_AGE_MS,
    ): Boolean = !onlineSucceeded &&
        !isCancelled &&
        generationMatches &&
        !isStaleAfterSynthesis(elapsedMs, maxAgeMs)
}

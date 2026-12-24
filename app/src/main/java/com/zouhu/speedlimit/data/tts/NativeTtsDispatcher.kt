package com.zouhu.speedlimit.data.tts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Pure bounded queue & preempt coordinator for Baidu native TTS callbacks.
 *
 * Keeps Baidu's high-frequency native sentences crisp during driving:
 *  - Deduplicates identical text arriving within [dedupeWindowMs];
 *  - Preempt prompts (`preempt = true`) interrupt current playback and discard queued items;
 *  - Non-preempt prompts queue up to [maxQueued] items, dropping the oldest queued item on
 *    overflow so alerts never accumulate into a lagging backlog;
 *  - Any queued prompt older than [staleAfterMs] at dequeue time is silently dropped;
 *  - Pure sound-effect tokens trigger [onBeep] immediately (rate-limited by [beepCooldownMs])
 *    without consuming a MiMo TTS network call;
 *  - Reports active playback state via [onPlayStateChanged] so Baidu's native C++ engine
 *    stays synchronized (`TTSPlayerControl.setTTSPlayStatus`).
 */
class NativeTtsDispatcher(
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onSpeakAndWait: suspend (String) -> Boolean,
    private val onStopCurrent: () -> Unit,
    private val onBeep: () -> Unit,
    private val onPlayStateChanged: (Boolean) -> Unit = {},
    private val onTrace: (String) -> Unit = {},
    private val onSpeakAndWaitWithHints: (suspend (String, List<String>) -> Boolean)? = null,
    private val maxQueued: Int = 2,
    private val staleAfterMs: Long = 8_000L,
    private val dedupeWindowMs: Long = 4_000L,
    private val beepCooldownMs: Long = 800L,
) {
    private data class QueuedSpeech(
        val text: String,
        val enqueuedAtMs: Long,
        val playBeepBefore: Boolean,
        val pronunciationHints: List<String> = emptyList(),
    )

    private val lock = Any()
    private val queue = ArrayDeque<QueuedSpeech>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private var lastAcceptedText: String? = null
    private var lastAcceptedAtMs: Long = 0L
    private var lastBeepAtMs: Long = 0L
    private var activePlayJob: Job? = null
    private var workerJob: Job? = null
    private var closed = false

    @Volatile
    var isPlaying: Boolean = false
        private set

    init {
        workerJob = scope.launch { drainLoop() }
    }

    /**
     * Submit one raw Baidu native TTS string. Safe to call from any SDK thread.
     * Returns `true` if accepted (spoken or beeped), `false` if filtered/dropped.
     */
    fun submit(rawText: String?, preempt: Boolean): Boolean {
        val sanitized = BaiduTtsTextSanitizer.sanitize(rawText)
        val now = clockMs()
        if (sanitized.text.isBlank()) {
            if (sanitized.playBeep) {
                triggerBeepIfReady(now)
                onTrace("native beep-only")
                return true
            }
            return false
        }

        val shouldStopCurrent: Boolean
        synchronized(lock) {
            if (closed) return false
            if (!preempt && sanitized.text == lastAcceptedText && (now - lastAcceptedAtMs) < dedupeWindowMs) {
                onTrace("native dedupe skip len=${sanitized.text.length}")
                return false
            }
            lastAcceptedText = sanitized.text
            lastAcceptedAtMs = now
            if (preempt) {
                queue.clear()
                shouldStopCurrent = true
            } else {
                while (queue.size >= maxQueued) {
                    queue.removeFirst()
                    onTrace("native queue overflow drop oldest")
                }
                shouldStopCurrent = false
            }
            queue.addLast(
                QueuedSpeech(
                    text = sanitized.text,
                    enqueuedAtMs = now,
                    playBeepBefore = sanitized.playBeep,
                    pronunciationHints = sanitized.pronunciationHints,
                ),
            )
        }
        if (shouldStopCurrent) {
            cancelActivePlayback()
        }
        wake.trySend(Unit)
        return true
    }

    /** Stop current playback and discard all queued prompts (nav stop / mode switch / SDK stopTTS). */
    fun stopAll() {
        synchronized(lock) {
            queue.clear()
            lastAcceptedText = null
            lastAcceptedAtMs = 0L
        }
        cancelActivePlayback()
        isPlaying = false
        runCatching { onPlayStateChanged(false) }
    }

    fun close() {
        synchronized(lock) {
            closed = true
            queue.clear()
        }
        cancelActivePlayback()
        workerJob?.cancel()
        workerJob = null
        wake.close()
        isPlaying = false
        runCatching { onPlayStateChanged(false) }
    }

    private fun cancelActivePlayback() {
        val job = synchronized(lock) { activePlayJob.also { activePlayJob = null } }
        job?.cancel()
        runCatching { onStopCurrent() }
    }

    private fun triggerBeepIfReady(now: Long) {
        val shouldBeep = synchronized(lock) {
            if (now - lastBeepAtMs >= beepCooldownMs) {
                lastBeepAtMs = now
                true
            } else {
                false
            }
        }
        if (shouldBeep) {
            runCatching { onBeep() }
        }
    }

    private suspend fun drainLoop() {
        for (signal in wake) {
            while (true) {
                val next = synchronized(lock) {
                    if (closed || queue.isEmpty()) null else queue.removeFirst()
                } ?: break

                val ageMs = clockMs() - next.enqueuedAtMs
                if (ageMs > staleAfterMs) {
                    onTrace("native drop stale ageMs=$ageMs len=${next.text.length}")
                    continue
                }
                if (next.playBeepBefore) {
                    triggerBeepIfReady(clockMs())
                }
                isPlaying = true
                runCatching { onPlayStateChanged(true) }
                val job = scope.launch {
                    runCatching {
                        val withHints = onSpeakAndWaitWithHints
                        if (withHints != null) {
                            withHints(next.text, next.pronunciationHints)
                        } else {
                            onSpeakAndWait(next.text)
                        }
                    }
                }
                synchronized(lock) { activePlayJob = job }
                try {
                    job.join()
                } finally {
                    synchronized(lock) {
                        if (activePlayJob === job) activePlayJob = null
                    }
                    isPlaying = false
                    runCatching { onPlayStateChanged(false) }
                }
            }
        }
    }
}

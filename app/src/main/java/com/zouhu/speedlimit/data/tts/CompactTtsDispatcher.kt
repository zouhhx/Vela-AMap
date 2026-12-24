package com.zouhu.speedlimit.data.tts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Pure JVM dispatcher for compact self-built navigation cues (CE-014).
 *
 * Prevents online MiMo TTS latency from clipping road names mid-sentence:
 *  - Plays each accepted cue to completion via [onSpeakAndWait];
 *  - Keeps a single overwriting pending slot for newer cues while one is speaking;
 *  - Applies same-turn cooldown (`<6 s` or `<80 m` suppressed; final 50 m node `<5 s`
 *    suppressed) so close approach ticks never chatter back-to-back;
 *  - Drops non-critical pending cues older than [staleAfterMs] before starting synthesis;
 *  - Only preempts an active cue for [NavVoicePriority.CRITICAL] (arrival / reroute) or
 *    an urgent (`<= 100 m`) cue belonging to a *different* turn;
 *  - Always delivers [onCueFinished] (even on failure or cancellation) so arrival auto-exit
 *    never stalls.
 */
class CompactTtsDispatcher(
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onSpeakAndWait: suspend (NavVoiceCue) -> Boolean,
    private val onStopCurrent: () -> Unit,
    private val onCueFinished: (NavVoiceCue, Boolean) -> Unit = { _, _ -> },
    private val onTrace: (String) -> Unit = {},
    private val sameTurnCooldownMs: Long = 6_000L,
    private val sameTurnMinDistanceDeltaM: Int = 80,
    private val finalNodeCooldownMs: Long = 5_000L,
    private val urgentPreemptDistanceM: Int = URGENT_TURN_DISTANCE_M,
    private val staleAfterMs: Long = 6_000L,
) {
    private data class QueuedCue(
        val cue: NavVoiceCue,
        val enqueuedAtMs: Long,
    )

    private val lock = Any()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private var pending: QueuedCue? = null
    private var activeCue: NavVoiceCue? = null
    private var activePlayJob: Job? = null
    private var workerJob: Job? = null
    private var closed = false

    private var lastTurnKey: String? = null
    private var lastTurnAtMs: Long = 0L
    private var lastTurnDistanceM: Int? = null

    init {
        workerJob = scope.launch { drainLoop() }
    }

    /**
     * Submit one compact [NavVoiceCue]. Safe to call from any thread.
     * Returns `true` if accepted into playback/pending slot, `false` if suppressed or closed.
     */
    fun submit(cue: NavVoiceCue): Boolean {
        val now = clockMs()
        val shouldPreempt: Boolean
        synchronized(lock) {
            if (closed) return false

            if (cue.priority != NavVoicePriority.CRITICAL && isSuppressedBySameTurnCooldownLocked(cue, now)) {
                onTrace("compact cooldown skip key=${cue.key} dist=${cue.distanceM}")
                return false
            }

            val current = activeCue
            val isUrgentNewTurn = current != null &&
                cue.turnKey != current.turnKey &&
                cue.distanceM != null &&
                cue.distanceM <= urgentPreemptDistanceM
            shouldPreempt = current != null && (cue.priority == NavVoicePriority.CRITICAL || isUrgentNewTurn)

            // Never let a lower-priority cue overwrite a queued CRITICAL (arrival / reroute) cue.
            val existingPending = pending
            if (existingPending != null &&
                existingPending.cue.priority == NavVoicePriority.CRITICAL &&
                cue.priority != NavVoicePriority.CRITICAL
            ) {
                onTrace("compact skip lower priority behind critical key=${cue.key}")
                return false
            }

            pending = QueuedCue(cue, now)
            if (cue.priority != NavVoicePriority.CRITICAL) {
                lastTurnKey = cue.turnKey
                lastTurnAtMs = now
                lastTurnDistanceM = cue.distanceM
            }
        }
        if (shouldPreempt) {
            onTrace("compact preempt key=${cue.key}")
            cancelActivePlayback()
        }
        wake.trySend(Unit)
        return true
    }

    /** Stop current playback, discard any pending cue, and reset same-turn cooldown state. */
    fun stopAll() {
        synchronized(lock) {
            pending = null
            lastTurnKey = null
            lastTurnAtMs = 0L
            lastTurnDistanceM = null
        }
        cancelActivePlayback()
    }

    fun close() {
        synchronized(lock) {
            closed = true
            pending = null
            lastTurnKey = null
            lastTurnAtMs = 0L
            lastTurnDistanceM = null
        }
        cancelActivePlayback()
        workerJob?.cancel()
        workerJob = null
        wake.close()
    }

    private fun isSuppressedBySameTurnCooldownLocked(cue: NavVoiceCue, now: Long): Boolean {
        if (lastTurnKey != cue.turnKey) return false
        val elapsedMs = (now - lastTurnAtMs).coerceAtLeast(0L)
        if (cue.nodeM == FINAL_VOICE_NODE_M) {
            return elapsedMs < finalNodeCooldownMs
        }
        if (elapsedMs < sameTurnCooldownMs) return true
        val prevDist = lastTurnDistanceM
        val nextDist = cue.distanceM
        if (prevDist != null && nextDist != null) {
            val deltaM = (prevDist - nextDist).coerceAtLeast(0)
            if (deltaM < sameTurnMinDistanceDeltaM) return true
        }
        return false
    }

    private fun cancelActivePlayback() {
        val job = synchronized(lock) { activePlayJob.also { activePlayJob = null } }
        job?.cancel()
        runCatching { onStopCurrent() }
    }

    private suspend fun drainLoop() {
        for (signal in wake) {
            while (true) {
                val next = synchronized(lock) {
                    if (closed) null else pending.also { pending = null }
                } ?: break

                val ageMs = (clockMs() - next.enqueuedAtMs).coerceAtLeast(0L)
                if (next.cue.priority != NavVoicePriority.CRITICAL && ageMs > staleAfterMs) {
                    onTrace("compact drop stale ageMs=$ageMs key=${next.cue.key}")
                    continue
                }

                synchronized(lock) {
                    activeCue = next.cue
                }
                var spokenOk = false
                val job = scope.launch {
                    spokenOk = try {
                        onSpeakAndWait(next.cue)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        false
                    }
                }
                synchronized(lock) {
                    activePlayJob = job
                }
                try {
                    job.join()
                } finally {
                    synchronized(lock) {
                        if (activePlayJob === job) activePlayJob = null
                        if (activeCue === next.cue) activeCue = null
                    }
                    runCatching { onCueFinished(next.cue, spokenOk) }
                }
            }
        }
    }
}

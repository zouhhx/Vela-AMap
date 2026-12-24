package com.zouhu.speedlimit.data.tts

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class CompactTtsDispatcherTest {

    private fun turnCue(
        road: String,
        node: Int,
        dist: Int,
        priority: NavVoicePriority = if (dist <= 100) NavVoicePriority.URGENT else NavVoicePriority.NORMAL,
    ): NavVoiceCue = NavVoiceCue(
        key = "turn|RIGHT|$road|$node",
        text = "前方${dist}米，右转进入$road",
        turnKey = "turn|RIGHT|$road",
        distanceM = dist,
        nodeM = node,
        priority = priority,
    )

    private fun arriveCue(): NavVoiceCue = NavVoiceCue(
        key = "arrive",
        text = "已到达目的地",
        turnKey = "arrive",
        priority = NavVoicePriority.CRITICAL,
    )

    @Test
    fun sameTurnDoesNotPreemptActiveSpeechAndRespectsCooldownRules() = runBlocking {
        var now = 10_000L
        val spoken = CopyOnWriteArrayList<String>()
        val stops = AtomicInteger(0)
        val firstGate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { cue ->
                spoken += cue.text
                if (spoken.size == 1) firstGate.await()
                true
            },
            onStopCurrent = { stops.incrementAndGet() },
        )
        try {
            assertTrue(dispatcher.submit(turnCue("文澜路", node = 500, dist = 480)))
            // Same turn within 6s is suppressed (does not interrupt ongoing road name).
            now += 3_000L
            assertFalse(dispatcher.submit(turnCue("文澜路", node = 200, dist = 200)))
            assertEquals(0, stops.get())

            // Even after 6s, if distance delta < 80 m for non-final node, still suppressed.
            now += 4_000L // +7s total
            assertFalse(dispatcher.submit(turnCue("文澜路", node = 200, dist = 420)))

            // >= 6s and >= 80 m delta queues cleanly in single pending slot without preempting.
            assertTrue(dispatcher.submit(turnCue("文澜路", node = 200, dist = 190)))
            assertEquals(0, stops.get())

            // Finish first cue -> pending 200 m cue plays next.
            firstGate.complete(Unit)
            assertEquals(
                listOf("前方480米，右转进入文澜路", "前方190米，右转进入文澜路"),
                spoken,
            )

            // Final 50 m node within 5s is suppressed, >= 5s passes even with <80 m delta.
            now += 3_000L
            assertFalse(dispatcher.submit(turnCue("文澜路", node = 50, dist = 50)))
            now += 2_500L // +5.5s since last accepted
            assertTrue(dispatcher.submit(turnCue("文澜路", node = 50, dist = 50)))
            assertEquals(3, spoken.size)
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun singlePendingSlotOverwritesAndDropsStaleNonCriticalCues() = runBlocking {
        var now = 20_000L
        val spoken = CopyOnWriteArrayList<String>()
        val gate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { cue ->
                spoken += cue.text
                if (spoken.size == 1) gate.await()
                true
            },
            onStopCurrent = {},
        )
        try {
            assertTrue(dispatcher.submit(turnCue("甲路", node = 500, dist = 480)))
            now += 1_000L
            assertTrue(dispatcher.submit(turnCue("乙路", node = 500, dist = 450)))
            now += 1_000L
            // Overwrites pending 乙路 with 丙路 (not urgent so no preempt).
            assertTrue(dispatcher.submit(turnCue("丙路", node = 500, dist = 400)))
            // Advance past staleAfterMs (6s) before first cue finishes -> 丙路 dropped.
            now += 7_000L
            gate.complete(Unit)
            assertEquals(listOf("前方480米，右转进入甲路"), spoken)
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun urgentDifferentTurnPreemptsWhileUrgentSameTurnWaits() = runBlocking {
        var now = 30_000L
        val spoken = CopyOnWriteArrayList<String>()
        val stops = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { cue ->
                spoken += cue.text
                if (spoken.size == 1) gate.await()
                true
            },
            onStopCurrent = {
                stops.incrementAndGet()
                gate.complete(Unit)
            },
        )
        try {
            assertTrue(dispatcher.submit(turnCue("甪直大道", node = 200, dist = 180)))
            // Same turn urgent (<= 100 m) after 5s does NOT preempt ongoing sentence.
            now += 5_500L
            assertTrue(dispatcher.submit(turnCue("甪直大道", node = 50, dist = 50)))
            assertEquals(0, stops.get())

            // Urgent different turn (<= 100 m) immediately preempts!
            now += 500L
            assertTrue(dispatcher.submit(turnCue("金鸡湖大道", node = 50, dist = 60)))
            assertTrue(stops.get() >= 1)
            assertEquals(
                listOf("前方180米，右转进入甪直大道", "前方60米，右转进入金鸡湖大道"),
                spoken,
            )
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun criticalArrivalPreemptsAndAlwaysTriggersSettledCallbackOnSuccessFailureOrCancel() = runBlocking {
        var now = 40_000L
        val settled = CopyOnWriteArrayList<Pair<String, Boolean>>()
        val stops = AtomicInteger(0)
        val turnGate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        // 1) Arrival preempts active turn and settles with ok=true on success.
        val okDispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { cue ->
                if (cue.key != "arrive") {
                    turnGate.await()
                    true
                } else {
                    true
                }
            },
            onStopCurrent = {
                stops.incrementAndGet()
                turnGate.complete(Unit)
            },
            onCueFinished = { cue, ok ->
                if (cue.key == "arrive") settled += (cue.key to ok)
            },
        )
        try {
            assertTrue(okDispatcher.submit(turnCue("文澜路", node = 200, dist = 150)))
            now += 10_000L // Even if delayed past staleAfterMs, CRITICAL is never dropped.
            assertTrue(okDispatcher.submit(arriveCue()))
            assertTrue(stops.get() >= 1)
            assertEquals(listOf("arrive" to true), settled)
        } finally {
            okDispatcher.close()
        }

        // 2) Arrival network failure (exception or false) still triggers settled callback.
        val failSettled = CopyOnWriteArrayList<Pair<String, Boolean>>()
        val failDispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { throw IllegalStateException("network down") },
            onStopCurrent = {},
            onCueFinished = { cue, ok ->
                if (cue.key == "arrive") failSettled += (cue.key to ok)
            },
        )
        try {
            assertTrue(failDispatcher.submit(arriveCue()))
            assertEquals(listOf("arrive" to false), failSettled)
        } finally {
            failDispatcher.close()
        }

        // 3) Arrival cancelled mid-flight still triggers settled callback cleanly.
        val cancelSettled = CopyOnWriteArrayList<Pair<String, Boolean>>()
        val cancelGate = CompletableDeferred<Unit>()
        val cancelDispatcher = CompactTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = {
                cancelGate.await()
                true
            },
            onStopCurrent = {},
            onCueFinished = { cue, ok ->
                if (cue.key == "arrive") cancelSettled += (cue.key to ok)
            },
        )
        try {
            assertTrue(cancelDispatcher.submit(arriveCue()))
            cancelDispatcher.stopAll()
            assertEquals(listOf("arrive" to false), cancelSettled)
        } finally {
            cancelDispatcher.close()
            scope.cancel()
        }
    }
}

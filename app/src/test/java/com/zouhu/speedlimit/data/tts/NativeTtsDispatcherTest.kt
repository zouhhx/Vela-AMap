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

class NativeTtsDispatcherTest {

    @Test
    fun pureBeepTokenTriggersBeepWithCooldownWithoutCallingTts() = runBlocking {
        var now = 1_000L
        val spoken = CopyOnWriteArrayList<String>()
        val beeps = AtomicInteger(0)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = NativeTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { text -> spoken.add(text); true },
            onStopCurrent = {},
            onBeep = { beeps.incrementAndGet() },
        )
        try {
            assertTrue(dispatcher.submit("叮", preempt = false))
            now += 200L
            assertTrue(dispatcher.submit("当当", preempt = false))
            now += 1_000L
            assertTrue(dispatcher.submit("嘀嘀嘀", preempt = false))
            assertTrue(spoken.isEmpty())
            assertEquals(2, beeps.get())
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun deduplicatesWithinWindowAndDropsStaleAndOverflowItems() = runBlocking {
        var now = 10_000L
        val spoken = CopyOnWriteArrayList<String>()
        val states = CopyOnWriteArrayList<Boolean>()
        val firstGate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = NativeTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { text ->
                spoken.add(text)
                if (spoken.size == 1) firstGate.await()
                true
            },
            onStopCurrent = {},
            onBeep = {},
            onPlayStateChanged = { states.add(it) },
            maxQueued = 2,
            staleAfterMs = 8_000L,
            dedupeWindowMs = 4_000L,
        )
        try {
            assertTrue(dispatcher.submit("第一句", preempt = false))
            // Duplicate within 4s window is rejected.
            assertFalse(dispatcher.submit("第一句", preempt = false))
            // Queue 3 items with maxQueued=2 -> "第二句" evicted, keeping "第三句" & "第四句".
            now += 500L
            assertTrue(dispatcher.submit("第二句", preempt = false))
            now += 500L
            assertTrue(dispatcher.submit("第三句", preempt = false))
            now += 500L
            assertTrue(dispatcher.submit("第四句", preempt = false))

            // Advance clock past staleAfterMs for "第三句" (11_000 -> 19_500 = 8_500ms),
            // while "第四句" (11_500 -> 19_500 = 8_000ms) stays within threshold.
            now = 19_500L
            firstGate.complete(Unit)

            assertEquals(listOf("第一句", "第四句"), spoken)
            assertEquals(false, states.last())
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun preemptInterruptsActiveSpeechAndClearsQueue() = runBlocking {
        val now = 20_000L
        val spoken = CopyOnWriteArrayList<String>()
        val stops = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = NativeTtsDispatcher(
            scope = scope,
            clockMs = { now },
            onSpeakAndWait = { text ->
                spoken.add(text)
                if (text == "普通播报") gate.await()
                true
            },
            onStopCurrent = {
                stops.incrementAndGet()
                gate.complete(Unit)
            },
            onBeep = {},
        )
        try {
            assertTrue(dispatcher.submit("普通播报", preempt = false))
            assertTrue(dispatcher.submit("排队播报", preempt = false))
            assertTrue(dispatcher.submit("紧急偏航", preempt = true))

            assertTrue(stops.get() >= 1)
            assertEquals(listOf("普通播报", "紧急偏航"), spoken)
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }

    @Test
    fun forwardsExtractedPinyinHintsToSpeakerWithoutAlteringSpokenText() = runBlocking {
        val delivered = CopyOnWriteArrayList<Pair<String, List<String>>>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = NativeTtsDispatcher(
            scope = scope,
            onSpeakAndWait = { true },
            onSpeakAndWaitWithHints = { text, hints ->
                delivered += (text to hints)
                true
            },
            onStopCurrent = {},
            onBeep = {},
        )
        try {
            assertTrue(dispatcher.submit("前方300米右转进入甪(lu4)直大道", preempt = false))
            assertEquals(
                listOf("前方300米右转进入甪直大道" to listOf("“甪”读 lù")),
                delivered,
            )
        } finally {
            dispatcher.close()
            scope.cancel()
        }
    }
}

package com.zouhu.speedlimit.data.nav

import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.domain.model.NavUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/** Route plan callback exception guard and atomic NavUiState updates. */
class RouteCallbackGuardTest {

    @Test
    fun `stale generation drops callback without executing block or failure handler`() {
        val owner = PlanRequestOwner()
        val first = owner.begin()
        owner.begin()

        var staleHit = false
        var blockHit = false
        var failureHit = false

        runGuardedRouteCallback(
            isCurrent = { owner.isCurrent(first) },
            onStale = { staleHit = true },
            block = { blockHit = true },
            onFailure = { _, _ -> failureHit = true },
        )

        assertTrue(staleHit)
        assertFalse(blockHit)
        assertFalse(failureHit)
    }

    @Test
    fun `exception in current callback is contained and reports stillCurrent true`() {
        val owner = PlanRequestOwner()
        val gen = owner.begin()
        var caughtMessage: String? = null
        var reportedCurrent = false

        runGuardedRouteCallback(
            isCurrent = { owner.isCurrent(gen) },
            block = { throw IllegalStateException("sdk malformed route") },
            onFailure = { err, stillCurrent ->
                caughtMessage = err.message
                reportedCurrent = stillCurrent
            },
        )

        assertEquals("sdk malformed route", caughtMessage)
        assertTrue(reportedCurrent)
    }

    @Test
    fun `exception after cancellation reports stillCurrent false so stale recovery is suppressed`() {
        val owner = PlanRequestOwner()
        val gen = owner.begin()
        var reportedCurrent = true

        runGuardedRouteCallback(
            isCurrent = { owner.isCurrent(gen) },
            block = {
                owner.cancel()
                throw NullPointerException("late boom")
            },
            onFailure = { _, stillCurrent ->
                reportedCurrent = stillCurrent
            },
        )

        assertFalse(reportedCurrent)
    }

    @Test
    fun `atomic StateFlow update preserves concurrent route and speed writes`() {
        val state = MutableStateFlow(NavUiState())
        val start = CountDownLatch(1)
        val done = CountDownLatch(2)
        val pool = Executors.newFixedThreadPool(2)
        val expectedRoute = listOf(NavPoint(31.23, 121.47), NavPoint(31.24, 121.48))
        try {
            pool.execute {
                start.await()
                repeat(500) {
                    state.update { it.copy(route = expectedRoute) }
                }
                done.countDown()
            }
            pool.execute {
                start.await()
                repeat(500) { i ->
                    state.update { it.copy(speedKmh = i + 1) }
                }
                done.countDown()
            }
            start.countDown()
            done.await()
        } finally {
            pool.shutdownNow()
        }

        assertEquals(expectedRoute, state.value.route)
        assertEquals(500, state.value.speedKmh)
    }
}

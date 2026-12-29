package com.zouhu.speedlimit.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CE-019: display-only linear smoother for browse/cruise car blue dot. */
class BrowseCarMarkerSmootherTest {

    @Test
    fun `first sample snaps and normal driving step glides linearly to target`() {
        val smoother = BrowseCarMarkerSmoother()
        // First GPS fix snaps immediately.
        assertFalse(smoother.submit(lat = 31.30000, lng = 120.95000, nowMs = 1_000L, allowSmooth = true))
        assertFalse(smoother.isAnimating)
        assertEquals(BrowseMarkerPoint(31.30000, 120.95000), smoother.current)

        // ~11.1 m northward step after 1000 ms -> glides smoothly (~1060 ms duration).
        assertTrue(smoother.submit(lat = 31.30010, lng = 120.95000, nowMs = 2_000L, allowSmooth = true))
        assertTrue(smoother.isAnimating)
        val expectedDur = BrowseCarMarkerSmoother.resolveDurationMs(1_000L)
        assertEquals(1_060L, expectedDur)

        val mid = smoother.sampleAt(2_000L + expectedDur / 2L)
        assertNotNull(mid)
        assertEquals(31.30005, mid!!.lat, 1e-6)
        assertEquals(120.95000, mid.lng, 1e-6)
        assertTrue(smoother.isAnimating)

        val end = smoother.sampleAt(2_000L + expectedDur)
        assertNotNull(end)
        assertEquals(31.30010, end!!.lat, 1e-7)
        assertFalse(smoother.isAnimating)
    }

    @Test
    fun `retargeting mid-flight starts seamlessly from interpolated point without jumping back`() {
        val smoother = BrowseCarMarkerSmoother()
        smoother.submit(lat = 31.30000, lng = 120.95000, nowMs = 1_000L, allowSmooth = true)
        assertTrue(smoother.submit(lat = 31.30010, lng = 120.95000, nowMs = 2_000L, allowSmooth = true))

        // Mid-flight at +530 ms (halfway -> ~31.30005), a fresh sample arrives at 31.30020.
        assertTrue(smoother.submit(lat = 31.30020, lng = 120.95000, nowMs = 2_530L, allowSmooth = true))
        val atStart = smoother.sampleAt(2_530L)
        assertNotNull(atStart)
        assertEquals(31.30005, atStart!!.lat, 1e-5)
    }

    @Test
    fun `micro-jitter, teleports, stale background gaps, and reduced motion snap directly`() {
        val smoother = BrowseCarMarkerSmoother()
        smoother.submit(lat = 31.30000, lng = 120.95000, nowMs = 1_000L, allowSmooth = true)

        // Micro-jitter (< 0.8 m, ~0.11 m): snaps without spinning a frame loop.
        assertFalse(smoother.submit(lat = 31.300001, lng = 120.95000, nowMs = 2_000L, allowSmooth = true))
        assertFalse(smoother.isAnimating)

        // Teleport (> 200 m, ~556 m): snaps immediately.
        assertFalse(smoother.submit(lat = 31.30500, lng = 120.95000, nowMs = 3_000L, allowSmooth = true))
        assertEquals(31.30500, smoother.current!!.lat, 1e-7)

        // Stale gap (> 5 s, e.g. returning from background): snaps immediately.
        assertFalse(smoother.submit(lat = 31.30510, lng = 120.95000, nowMs = 9_500L, allowSmooth = true))
        assertEquals(31.30510, smoother.current!!.lat, 1e-7)

        // Reduced motion disabled smooth: snaps immediately.
        assertFalse(smoother.submit(lat = 31.30520, lng = 120.95000, nowMs = 10_500L, allowSmooth = false))
        assertEquals(31.30520, smoother.current!!.lat, 1e-7)
    }

    @Test
    fun `duration clamps to 350-1500 ms and reset clears state cleanly`() {
        assertEquals(350L, BrowseCarMarkerSmoother.resolveDurationMs(100L))
        assertEquals(1_060L, BrowseCarMarkerSmoother.resolveDurationMs(1_000L))
        assertEquals(1_500L, BrowseCarMarkerSmoother.resolveDurationMs(2_000L))
        assertEquals(1_500L, BrowseCarMarkerSmoother.resolveDurationMs(4_500L))

        val smoother = BrowseCarMarkerSmoother()
        smoother.submit(31.30, 120.95, 1_000L, allowSmooth = true)
        assertTrue(smoother.submit(31.3001, 120.95, 2_000L, allowSmooth = true))
        smoother.reset()
        assertFalse(smoother.isAnimating)
        assertNull(smoother.current)
    }
}

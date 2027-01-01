package com.zouhu.speedlimit.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CE-025: display-only browse/cruise camera follower state machine unit tests. */
class BrowseMapCameraFollowerTest {

    @Test
    fun `deadband applies only when stationary with poor or unknown accuracy`() {
        // Moving -> zero deadband even with coarse accuracy
        assertFalse(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = true, accuracyM = 45f))
        assertFalse(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = true, accuracyM = 0f))

        // Good outdoor GNSS (<= 25 m) -> zero deadband even when stationary
        assertFalse(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = false, accuracyM = 8f))
        assertFalse(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = false, accuracyM = 25f))

        // Stationary + poor or unknown accuracy -> indoor jitter deadband enabled
        assertTrue(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = false, accuracyM = 25.1f))
        assertTrue(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = false, accuracyM = 60f))
        assertTrue(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = false, accuracyM = 0f))
        assertTrue(BrowseMapCameraFollower.shouldUseStationaryDeadband(isMoving = false, accuracyM = Float.NaN))

        assertEquals(20.0, BrowseMapCameraFollower.stationaryDeadbandM(0f), 1e-6)
        assertEquals(20.0, BrowseMapCameraFollower.stationaryDeadbandM(20f), 1e-6)
        assertEquals(32.0, BrowseMapCameraFollower.stationaryDeadbandM(40f), 1e-6)
    }

    @Test
    fun `driving and good outdoor fixes follow marker in lockstep with zero deadband and no frame-drop lag`() {
        val follower = BrowseMapCameraFollower()
        val p0 = BrowseMarkerPoint(31.30000, 120.95000)
        follower.syncCameraCenter(p0)

        // First active driving sample (~11.1 m north, < 20 m old deadband) must NOT hold in deadband.
        val p1 = BrowseMarkerPoint(31.30010, 120.95000)
        val act1 = follower.onSample(
            rawTarget = p1,
            markerPos = p0,
            actualCamera = p0,
            follow = true,
            isMoving = true,
            accuracyM = 12f,
            nowMs = 1_000L,
            allowSmooth = true,
        )
        assertEquals(BrowseCameraAction.Follow, act1)
        assertFalse(follower.isHoldingInDeadband)
        assertFalse(follower.isConverging)

        // Mid-glide frames track the marker point 1:1.
        val mid = BrowseMarkerPoint(31.30005, 120.95000)
        assertEquals(mid, follower.sampleAt(1_500L, mid))

        // Simulate a high-speed frame drop (large single-frame step of ~18 m): must NOT trigger
        // artificial convergence lag, stays locked 1:1 with markerPos.
        val afterDrop = BrowseMarkerPoint(31.30021, 120.95000)
        assertEquals(afterDrop, follower.sampleAt(1_600L, afterDrop))
        assertFalse(follower.isConverging)
    }

    @Test
    fun `stationary indoor jitter stays parked in deadband and converges smoothly on breakout or movement`() {
        val follower = BrowseMapCameraFollower()
        val anchor = BrowseMarkerPoint(31.30000, 120.95000)
        follower.syncCameraCenter(anchor)

        // Indoor stationary jitter (~11 m < 32 m deadband for accuracy=40 m) -> holds steady.
        val jitter = BrowseMarkerPoint(31.30010, 120.95000)
        val holdAct = follower.onSample(
            rawTarget = jitter,
            markerPos = jitter,
            actualCamera = anchor,
            follow = true,
            isMoving = false,
            accuracyM = 40f,
            nowMs = 1_000L,
            allowSmooth = true,
        )
        assertEquals(BrowseCameraAction.None, holdAct)
        assertTrue(follower.isHoldingInDeadband)
        assertNull(follower.sampleAt(1_050L, jitter))

        // Car starts driving while marker is currently at `jitter` (11 m north of camera `anchor`):
        // follower smoothly converges the 11 m residual offset over 420 ms on top of live marker motion.
        val nextRaw = BrowseMarkerPoint(31.30020, 120.95000)
        val convergeAct = follower.onSample(
            rawTarget = nextRaw,
            markerPos = jitter,
            actualCamera = anchor,
            follow = true,
            isMoving = true,
            accuracyM = 12f,
            nowMs = 2_000L,
            allowSmooth = true,
        )
        assertEquals(BrowseCameraAction.Converge, convergeAct)
        assertTrue(follower.isConverging)

        // At t = 0 ms, camera starts exactly at previous anchor (no jump).
        val atStart = follower.sampleAt(2_000L, jitter)!!
        assertEquals(anchor.lat, atStart.lat, 1e-7)

        // At t = 210 ms (halfway, cubic ease-out remaining = 0.5^3 = 0.125) while marker has moved
        // forward to 31.30015: camera = 31.30015 + (-0.00010) * 0.125 = 31.3001375.
        val movingMarker = BrowseMarkerPoint(31.30015, 120.95000)
        val atHalf = follower.sampleAt(2_210L, movingMarker)!!
        assertEquals(31.3001375, atHalf.lat, 1e-7)
        assertTrue(follower.isConverging)

        // At t = 420 ms, convergence completes exactly on the live moving marker.
        val liveEndMarker = BrowseMarkerPoint(31.30018, 120.95000)
        val atEnd = follower.sampleAt(2_420L, liveEndMarker)!!
        assertEquals(liveEndMarker.lat, atEnd.lat, 1e-7)
        assertFalse(follower.isConverging)
    }

    @Test
    fun `single-finger pan detaches follow while two-finger pinch pauses and resumes with smooth converge`() {
        val follower = BrowseMapCameraFollower()
        val p0 = BrowseMarkerPoint(31.30000, 120.95000)
        follower.syncCameraCenter(p0)
        follower.onSample(p0, p0, p0, follow = true, isMoving = true, accuracyM = 10f, nowMs = 1_000L, allowSmooth = true)

        // Two-finger pinch zoom: touch down -> pause follow, NO pan detach -> touch up waits for settle.
        follower.onUserTouchDown()
        assertFalse(follower.canDriveCamera)
        assertNull(follower.sampleAt(1_100L, p0))

        val p1 = BrowseMarkerPoint(31.30010, 120.95000)
        val upAct = follower.onUserTouchUp(
            waitForSettle = true,
            actualCamera = p0,
            markerPos = p1,
            nowMs = 1_200L,
            allowSmooth = true,
        )
        assertEquals(BrowseCameraAction.None, upAct)
        assertTrue(follower.isWaitingForGestureSettle)
        assertFalse(follower.isDetached)

        // Pinch inertia settles with camera slightly off-center at p0: resumes with smooth convergence.
        val settleAct = follower.onUserGestureSettled(
            actualCamera = p0,
            markerPos = p1,
            nowMs = 1_350L,
            allowSmooth = true,
        )
        assertEquals(BrowseCameraAction.Converge, settleAct)
        assertFalse(follower.isWaitingForGestureSettle)
        assertTrue(follower.isConverging)

        // Now user performs a single-finger pan -> detaches follow permanently until explicit recovery.
        follower.onUserTouchDown()
        follower.onUserPanDetected()
        assertTrue(follower.isDetached)
        assertEquals(
            BrowseCameraAction.None,
            follower.onUserTouchUp(
                waitForSettle = false,
                actualCamera = BrowseMarkerPoint(31.30500, 120.95000),
                markerPos = p1,
                nowMs = 2_000L,
                allowSmooth = true,
            ),
        )
        // Subsequent GPS ticks must NOT hijack camera back while detached.
        val p2 = BrowseMarkerPoint(31.30030, 120.95000)
        assertEquals(
            BrowseCameraAction.None,
            follower.onSample(p2, p2, BrowseMarkerPoint(31.30500, 120.95000), follow = true, isMoving = true, accuracyM = 10f, nowMs = 3_000L, allowSmooth = true),
        )
        assertNull(follower.sampleAt(3_050L, p2))

        // Explicit collapse reattach restores follow cleanly.
        val reattachAct = follower.reattach(
            actualCamera = BrowseMarkerPoint(31.30025, 120.95000),
            markerPos = p2,
            nowMs = 3_500L,
            allowSmooth = true,
        )
        assertFalse(follower.isDetached)
        assertEquals(BrowseCameraAction.Converge, reattachAct)
    }

    @Test
    fun `explicit camera animation suspends follow and resumes cleanly after settling`() {
        val follower = BrowseMapCameraFollower()
        val p0 = BrowseMarkerPoint(31.30000, 120.95000)
        follower.syncCameraCenter(p0)
        follower.onSample(p0, p0, p0, follow = true, isMoving = true, accuracyM = 10f, nowMs = 1_000L, allowSmooth = true)

        // Detach first, then tap Recenter button -> reattaches follow and yields during animation.
        follower.onUserTouchDown()
        follower.onUserPanDetected()
        follower.onExternalAnimationStarted(reattachFollow = true)
        assertFalse(follower.isDetached)
        assertTrue(follower.isExternalAnimationActive)
        assertNull(follower.sampleAt(1_200L, p0))

        // Mid-animation GPS sample must NOT fight animateCameraSmooth.
        val p1 = BrowseMarkerPoint(31.30008, 120.95000)
        assertEquals(
            BrowseCameraAction.None,
            follower.onSample(p1, p1, p0, follow = true, isMoving = true, accuracyM = 10f, nowMs = 1_300L, allowSmooth = true),
        )

        // Animation finishes at p0 while car moved slightly to p1 -> smooth residual convergence.
        val finishAct = follower.onExternalAnimationFinished(
            actualCamera = p0,
            markerPos = p1,
            nowMs = 1_450L,
            allowSmooth = true,
        )
        assertFalse(follower.isExternalAnimationActive)
        assertEquals(BrowseCameraAction.Converge, finishAct)
        assertNotNull(follower.sampleAt(1_500L, p1))
    }

    @Test
    fun `teleports over 200 m and reduced motion snap immediately without convergence loop`() {
        val follower = BrowseMapCameraFollower()
        val p0 = BrowseMarkerPoint(31.30000, 120.95000)
        follower.syncCameraCenter(p0)

        // Coarse -> good transition with 500 m jump -> snaps immediately.
        val far = BrowseMarkerPoint(31.30500, 120.95000)
        val snapAct = follower.onSample(
            rawTarget = far,
            markerPos = far,
            actualCamera = p0,
            follow = true,
            isMoving = true,
            accuracyM = 10f,
            nowMs = 1_000L,
            allowSmooth = true,
        )
        assertEquals(BrowseCameraAction.Snap(far), snapAct)
        assertFalse(follower.isConverging)

        // Reduced motion disables smooth convergence on reattach -> snaps immediately.
        val nearby = BrowseMarkerPoint(31.30508, 120.95000)
        val reducedAct = follower.reattach(
            actualCamera = far,
            markerPos = nearby,
            nowMs = 2_000L,
            allowSmooth = false,
        )
        assertEquals(BrowseCameraAction.Snap(nearby), reducedAct)
        assertFalse(follower.isConverging)
    }

    @Test
    fun `paused preserves detached state while reset clears everything`() {
        val follower = BrowseMapCameraFollower()
        val p0 = BrowseMarkerPoint(31.30000, 120.95000)
        follower.syncCameraCenter(p0)
        follower.onSample(p0, p0, p0, follow = true, isMoving = true, accuracyM = 10f, nowMs = 1_000L, allowSmooth = true)

        follower.onUserTouchDown()
        follower.onUserPanDetected()
        follower.onPaused()
        assertTrue(follower.isDetached)
        assertFalse(follower.isUserGestureActive)
        assertFalse(follower.isConverging)

        follower.reset()
        assertFalse(follower.isDetached)
        assertFalse(follower.canDriveCamera)
        assertNull(follower.currentCenter)
    }
}

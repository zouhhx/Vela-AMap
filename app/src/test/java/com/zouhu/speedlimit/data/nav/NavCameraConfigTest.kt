package com.zouhu.speedlimit.data.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavCameraConfigTest {

    @Test
    fun normalize_defaultsUnknownAndBlankToAuto() {
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize(null))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize(""))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize("   "))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize("unknown"))
        assertEquals(NavCameraConfig.MODE_AUTO, NavCameraConfig.normalize("AUTO"))
        assertEquals(NavCameraConfig.MODE_HIGH, NavCameraConfig.normalize(" high "))
        assertEquals(NavCameraConfig.MODE_STANDARD, NavCameraConfig.normalize("STANDARD"))
        assertEquals(NavCameraConfig.MODE_CLOSE, NavCameraConfig.normalize("Close"))
    }

    @Test
    fun fixedZoomFor_matchesPresetsWithinBaiduGuideBounds() {
        assertNull(NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_AUTO))
        assertNull(NavCameraConfig.fixedZoomFor(null))

        val high = NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_HIGH)!!
        val standard = NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_STANDARD)!!
        val close = NavCameraConfig.fixedZoomFor(NavCameraConfig.MODE_CLOSE)!!

        assertEquals(NavCameraConfig.ZOOM_HIGH, high, 0.001f)
        assertEquals(NavCameraConfig.ZOOM_STANDARD, standard, 0.001f)
        assertEquals(NavCameraConfig.ZOOM_CLOSE, close, 0.001f)
        assertTrue(high in 15f..21f)
        assertTrue(standard in 15f..21f)
        assertTrue(close in 15f..21f)
        assertTrue(high < standard && standard < close)
    }

    @Test
    fun resolveReturnZoom_anchorsFixedModesAndPreservesSavedAutoZoom() {
        assertEquals(
            NavCameraConfig.ZOOM_CLOSE,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_CLOSE, savedZoom = 16.0f),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.ZOOM_HIGH,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_HIGH, savedZoom = 20.5f),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.ZOOM_STANDARD,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_STANDARD, savedZoom = null),
            0.001f,
        )
        assertEquals(
            20.5f,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_AUTO, savedZoom = 20.5f),
            0.001f,
        )
        assertEquals(
            NavCameraConfig.DEFAULT_FALLBACK_ZOOM,
            NavCameraConfig.resolveReturnZoom(NavCameraConfig.MODE_AUTO, savedZoom = null),
            0.001f,
        )
    }

    @Test
    fun shouldCaptureDrivingPose_blocksPollutionFromDetachedOrGlidingCamera() {
        // Genuine follow mode always updates baseline driving pose.
        assertTrue(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = false,
                isGliding = false,
                hasExistingSnapshot = true,
            ),
        )
        // Detached (user pinched/panned) MUST NOT overwrite an existing clean driving pose.
        assertFalse(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = true,
                isGliding = false,
                hasExistingSnapshot = true,
            ),
        )
        // First-ever capture allowed even if detached so exit-overview always has a fallback.
        assertTrue(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = true,
                isGliding = false,
                hasExistingSnapshot = false,
            ),
        )
        // Never overwrite while already in overview or mid-glide.
        assertFalse(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = true,
                wasDetached = false,
                isGliding = false,
                hasExistingSnapshot = false,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldCaptureDrivingPose(
                wasFullView = false,
                wasDetached = false,
                isGliding = true,
                hasExistingSnapshot = false,
            ),
        )
    }

    @Test
    fun shouldApplyPostExitPin_skipsWhenUserUnlockedBrowseOrStateChanged() {
        assertTrue(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = false,
            ),
        )
        // Critical regression guard: user began panning within the 250ms post-exit window.
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = true,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = null,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = false,
                guideActive = true,
                inFullView = false,
                nativeBrowseStatus = false,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = false,
                inFullView = false,
                nativeBrowseStatus = false,
            ),
        )
        assertFalse(
            NavCameraConfig.shouldApplyPostExitPin(
                sameSession = true,
                guideActive = true,
                inFullView = true,
                nativeBrowseStatus = false,
            ),
        )
    }

    @Test
    fun options_coverAllValidModesWithUniqueLabels() {
        assertEquals(4, NavCameraConfig.OPTIONS.size)
        assertEquals(NavCameraConfig.VALID_MODES, NavCameraConfig.OPTIONS.map { it.id }.toSet())
        assertEquals(4, NavCameraConfig.OPTIONS.map { it.label }.toSet().size)
    }
}

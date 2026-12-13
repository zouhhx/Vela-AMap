package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.domain.engine.NavAlertKind
import com.zouhu.speedlimit.domain.engine.NavAlertResolver
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.OverSpeedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavAlertDemoScenarioTest {
    @Test
    fun `every nav demo frame reflects AMapNaviListener capabilities with no road limit or traffic light`() {
        for (pct in listOf(0, 10, 20)) {
            for (idx in NavAlertDemoScenario.steps.indices) {
                val start = NavAlertDemoScenario.stepStartMs(idx)
                val frame = NavAlertDemoScenario.frameAt(elapsedMs = start + 1_000L, thresholdPct = pct)
                assertNull("AMap Navi has no general road speed limit", frame.nav.speedLimit)
                assertNull("AMap Navi demo must not inject Horizon road limit", frame.cruise.roadSpeedLimit)
                assertNull("AMap Navi demo has no traffic light countdown", frame.nav.trafficLight)
                assertFalse("Point cameras should flow through nav.camera", frame.cruise.cameraAhead)

                val alert = NavAlertResolver.resolve(frame.nav, frame.cruise, thresholdPct = pct)
                assertNull(alert.displayRoadLimit)
            }
        }
    }

    @Test
    fun `nav demo exercises AMap point camera, mobile camera, and native interval alerts`() {
        val stepById = NavAlertDemoScenario.steps.withIndex().associate { it.value.id to it.index }

        fun alertAt(id: String, pct: Int = 10) =
            NavAlertDemoScenario.frameAt(
                elapsedMs = NavAlertDemoScenario.stepStartMs(stepById.getValue(id)) + 1_500L,
                thresholdPct = pct,
            ).let { it to NavAlertResolver.resolve(it.nav, it.cruise, pct) }

        val (_, guidanceAlert) = alertAt("cruise_guidance")
        assertNull(guidanceAlert.banner)
        assertEquals(OverSpeedState.NORMAL, guidanceAlert.speedOverState)

        val (overFrame, overAlert) = alertAt("point_over")
        assertNotNull(overFrame.nav.camera)
        assertEquals(NavAlertKind.POINT_CAMERA, overAlert.banner?.kind)
        assertEquals(OverSpeedState.OVER, overAlert.speedOverState)
        assertFalse(overAlert.severeAlertActive)

        val (_, severeAlert) = alertAt("point_severe")
        assertEquals(OverSpeedState.SEVERE, severeAlert.speedOverState)
        assertTrue(severeAlert.severeAlertActive)

        val (_, mobileAlert) = alertAt("mobile_camera")
        assertEquals(NavAlertKind.POINT_CAMERA, mobileAlert.banner?.kind)
        assertEquals(CameraType.MOBILE, mobileAlert.banner?.cameraType)
        assertEquals("移动测速", mobileAlert.banner?.label)

        val (_, intervalApproach) = alertAt("interval_approach")
        assertEquals(NavAlertKind.INTERVAL_APPROACH, intervalApproach.banner?.kind)
        assertFalse(intervalApproach.intervalAvgVisible)

        val (_, intervalSevere) = alertAt("interval_inside_severe")
        assertEquals(NavAlertKind.INTERVAL_INSIDE, intervalSevere.banner?.kind)
        assertTrue(intervalSevere.intervalAvgVisible)
        assertEquals(OverSpeedState.NORMAL, intervalSevere.speedOverState)
        assertEquals(OverSpeedState.SEVERE, intervalSevere.intervalAvgState)
        assertTrue(intervalSevere.severeAlertActive)

        val (_, exited) = alertAt("interval_exited")
        assertNull(exited.banner)
        assertFalse(exited.intervalAvgVisible)
        assertFalse(exited.severeAlertActive)
    }
}

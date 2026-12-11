package com.zouhu.speedlimit.feature.accel

import com.zouhu.speedlimit.feature.accel.core.GnssFix
import com.zouhu.speedlimit.feature.accel.core.TestRecord
import com.zouhu.speedlimit.feature.accel.core.ZeroHundredSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccelDebugSimulatorTest {

    private fun replay(scenario: AccelDebugScenario): Triple<ZeroHundredSession, TestRecord?, List<AccelVoiceCue>> {
        var finishedRecord: TestRecord? = null
        val session = ZeroHundredSession(
            object : ZeroHundredSession.Listener {
                override fun onSessionUpdated() = Unit
                override fun onTestFinished(record: TestRecord?) {
                    finishedRecord = record
                }
            },
        )
        session.setAssistEnabled(true)
        val tracker = AccelMilestoneTracker()
        val cues = mutableListOf<AccelVoiceCue>()
        var nowNs = 10_000_000_000L
        var wallMs = 1_700_000_000_000L

        for (step in AccelDebugTimelines.stepsFor(scenario)) {
            nowNs += step.delayMs * 1_000_000L
            wallMs += step.delayMs
            when {
                step.accelMps2 != null -> session.onAccel(step.accelMps2, 0.05f, nowNs)
                step.speedKmh != null -> {
                    session.onGnssFix(GnssFix(nowNs, wallMs, step.speedKmh / 3.6, 3.0, 0.2, 32.0, 118.0))
                    tracker.evaluate(session.state, step.speedKmh)?.let { cues.add(it) }
                }
                else -> session.tick(nowNs)
            }
        }
        return Triple(session, finishedRecord, cues)
    }

    @Test
    fun `standard run scenario finishes valid and triggers 60 then 100 cues`() {
        val (session, record, cues) = replay(AccelDebugScenario.STANDARD_RUN)
        assertEquals(ZeroHundredSession.State.FINISHED, session.state)
        assertNotNull(record)
        assertTrue(record!!.valid)
        assertEquals(listOf(AccelVoiceCue.SPEED_60, AccelVoiceCue.SPEED_100), cues)
    }

    @Test
    fun `casual creep scenario aborts below 40 kmh without firing any cue`() {
        val (session, record, cues) = replay(AccelDebugScenario.CASUAL_CREEP)
        assertEquals(ZeroHundredSession.State.INVALID, session.state)
        assertNotNull(record)
        assertFalse(record!!.valid)
        assertTrue(session.maxRunSpeedKmh < 40.0)
        assertTrue(cues.isEmpty())
    }

    @Test
    fun `gps dropout scenario invalidates with interrupted quality after 60 cue`() {
        val (session, record, cues) = replay(AccelDebugScenario.GPS_DROPOUT)
        assertEquals(ZeroHundredSession.State.INVALID, session.state)
        assertNotNull(record)
        assertFalse(record!!.valid)
        assertEquals(TestRecord.QUALITY_INTERRUPTED, record.quality)
        assertEquals(listOf(AccelVoiceCue.SPEED_60), cues)
    }

    @Test
    fun `finish spike scenario rejects collapse below 88 kmh`() {
        val (session, record, _) = replay(AccelDebugScenario.FINISH_SPIKE)
        assertEquals(ZeroHundredSession.State.INVALID, session.state)
        assertNotNull(record)
        assertFalse(record!!.valid)
        assertEquals("数据异常", AccelHistoryFormatter.shortInvalidBadge(record.reason))
    }
}

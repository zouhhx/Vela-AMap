package com.zouhu.speedlimit.feature.accel

import com.zouhu.speedlimit.R
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.feature.accel.core.ZeroHundredSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccelMilestoneTrackerTest {

    @Test
    fun `emits 60 once then 100 once during a normal run`() {
        val tracker = AccelMilestoneTracker()

        assertNull(tracker.evaluate(ZeroHundredSession.State.WAITING_STANDSTILL, 0.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.WAITING_LAUNCH, 0.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.RUNNING, 35.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.RUNNING, 59.9))

        assertEquals(AccelVoiceCue.SPEED_60, tracker.evaluate(ZeroHundredSession.State.RUNNING, 60.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.RUNNING, 75.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.RUNNING, 99.5))

        assertEquals(AccelVoiceCue.SPEED_100, tracker.evaluate(ZeroHundredSession.State.FINISH_PENDING, 101.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.FINISHED, 92.0))
    }

    @Test
    fun `single jump over 60 and 100 emits only 100 without overlap`() {
        val tracker = AccelMilestoneTracker()
        assertEquals(AccelVoiceCue.SPEED_100, tracker.evaluate(ZeroHundredSession.State.FINISH_PENDING, 102.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.FINISHED, 100.0))
    }

    @Test
    fun `returning to waiting resets milestones for next run`() {
        val tracker = AccelMilestoneTracker()
        assertEquals(AccelVoiceCue.SPEED_60, tracker.evaluate(ZeroHundredSession.State.RUNNING, 65.0))
        assertEquals(AccelVoiceCue.SPEED_100, tracker.evaluate(ZeroHundredSession.State.FINISHED, 100.0))

        assertNull(tracker.evaluate(ZeroHundredSession.State.WAITING_LAUNCH, 0.0))
        assertEquals(AccelVoiceCue.SPEED_60, tracker.evaluate(ZeroHundredSession.State.RUNNING, 61.0))
    }

    @Test
    fun `never emits on invalid or waiting states`() {
        val tracker = AccelMilestoneTracker()
        assertNull(tracker.evaluate(ZeroHundredSession.State.WAITING_LAUNCH, 80.0))
        assertNull(tracker.evaluate(ZeroHundredSession.State.INVALID, 105.0))
    }

    @Test
    fun `resolves local MiMo clip pairs for all five preset voices and fallback`() {
        assertEquals(
            AccelVoiceAssets.ClipPair(R.raw.accel_default_60, R.raw.accel_default_100),
            AccelVoiceAssets.resolve(VoiceConfig.MIMO_VOICE_DEFAULT),
        )
        assertEquals(
            AccelVoiceAssets.ClipPair(R.raw.accel_bingtang_60, R.raw.accel_bingtang_100),
            AccelVoiceAssets.resolve(VoiceConfig.MIMO_VOICE_BINGTANG),
        )
        assertEquals(
            AccelVoiceAssets.ClipPair(R.raw.accel_moli_60, R.raw.accel_moli_100),
            AccelVoiceAssets.resolve(VoiceConfig.MIMO_VOICE_MOLI),
        )
        assertEquals(
            AccelVoiceAssets.ClipPair(R.raw.accel_suda_60, R.raw.accel_suda_100),
            AccelVoiceAssets.resolve(VoiceConfig.MIMO_VOICE_SUDA),
        )
        assertEquals(
            AccelVoiceAssets.ClipPair(R.raw.accel_baihua_60, R.raw.accel_baihua_100),
            AccelVoiceAssets.resolve(VoiceConfig.MIMO_VOICE_BAIHUA),
        )
        assertEquals(
            AccelVoiceAssets.ClipPair(R.raw.accel_bingtang_60, R.raw.accel_bingtang_100),
            AccelVoiceAssets.resolve(null),
        )
        assertEquals(
            AccelVoiceAssets.ClipPair(R.raw.accel_bingtang_60, R.raw.accel_bingtang_100),
            AccelVoiceAssets.resolve("unknown_voice"),
        )
        assertEquals(VoiceConfig.MIMO_VOICE_BINGTANG, AccelVoiceAssets.DEFAULT_VOICE)
    }
}

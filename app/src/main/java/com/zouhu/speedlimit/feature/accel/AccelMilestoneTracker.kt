package com.zouhu.speedlimit.feature.accel

import com.zouhu.speedlimit.feature.accel.core.ZeroHundredSession

/**
 * Pure JVM milestone detector for zero-to-100 voice callouts ("60", "100").
 *
 * Fires strictly from raw GNSS-backed session state — never from predicted display speed —
 * so the driver never hears "100" prematurely and lifts off before GNSS reaches 100 km/h.
 */
enum class AccelVoiceCue {
    SPEED_60,
    SPEED_100,
}

internal class AccelMilestoneTracker {
    private var announced60 = false
    private var announced100 = false

    fun reset() {
        announced60 = false
        announced100 = false
    }

    /**
     * Inspect the latest session state and raw GNSS speed, returning at most one cue per
     * milestone per run. If a single fix jumps straight across both 60 and 100, only 100 is
     * spoken so the two cues never overlap.
     */
    fun evaluate(state: ZeroHundredSession.State, rawSpeedKmh: Double): AccelVoiceCue? {
        if (state == ZeroHundredSession.State.WAITING_STANDSTILL ||
            state == ZeroHundredSession.State.WAITING_LAUNCH ||
            state == ZeroHundredSession.State.WAITING_ROLL_START
        ) {
            reset()
            return null
        }
        if (state == ZeroHundredSession.State.INVALID) {
            return null
        }
        if (!announced100 &&
            (state == ZeroHundredSession.State.FINISH_PENDING ||
                state == ZeroHundredSession.State.FINISHED ||
                (state == ZeroHundredSession.State.RUNNING && rawSpeedKmh >= 100.0))
        ) {
            announced60 = true
            announced100 = true
            return AccelVoiceCue.SPEED_100
        }
        if (!announced60 &&
            state == ZeroHundredSession.State.RUNNING &&
            rawSpeedKmh >= 60.0
        ) {
            announced60 = true
            return AccelVoiceCue.SPEED_60
        }
        return null
    }
}

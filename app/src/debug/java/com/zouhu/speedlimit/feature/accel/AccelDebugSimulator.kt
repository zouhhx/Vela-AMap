package com.zouhu.speedlimit.feature.accel

/**
 * Debug-only synthetic 1 Hz GNSS + IMU timeline definitions for desk verification of
 * zero-to-100 without a car. Compiled strictly in `app/src/debug` and excluded from release.
 */
internal enum class AccelDebugScenario(val label: String) {
    STANDARD_RUN("标准 0–100"),
    CASUAL_CREEP("跟车误触"),
    GPS_DROPOUT("80 丢星"),
    FINISH_SPIKE("终点野值"),
    WAITING_GPS("无定位"),
}

internal data class AccelDebugStep(
    val delayMs: Long,
    val speedKmh: Double? = null,
    val accelMps2: Float? = null,
    val clearFix: Boolean = false,
)

internal object AccelDebugTimelines {
    fun stepsFor(scenario: AccelDebugScenario): List<AccelDebugStep> = when (scenario) {
        AccelDebugScenario.STANDARD_RUN -> listOf(
            // 2 s standstill -> READY_LAUNCH ("就绪")
            AccelDebugStep(0L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            // IMU launch cue mid-interval, then realistic 1 Hz ~5.6 s 0–100 pull
            AccelDebugStep(400L, accelMps2 = 4.2f),
            AccelDebugStep(180L, accelMps2 = 4.5f),
            AccelDebugStep(420L, speedKmh = 18.0),
            AccelDebugStep(1_000L, speedKmh = 42.0),
            AccelDebugStep(1_000L, speedKmh = 66.0), // triggers "六十" + live 0–60
            AccelDebugStep(1_000L, speedKmh = 86.0),
            AccelDebugStep(1_000L, speedKmh = 103.0), // triggers "一百" + FINISH_PENDING
            // Driver lifts off / light EV regen immediately upon hearing "一百" (93 >= 88 -> valid)
            AccelDebugStep(1_000L, speedKmh = 93.0),
        )

        AccelDebugScenario.CASUAL_CREEP -> listOf(
            // Normal red-light start to 31 km/h then brake -> silent re-arm, no error, no DB junk
            AccelDebugStep(0L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 16.0),
            AccelDebugStep(1_000L, speedKmh = 31.0),
            AccelDebugStep(1_000L, speedKmh = 14.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
        )

        AccelDebugScenario.GPS_DROPOUT -> listOf(
            // Crosses 60 ("六十"), reaches 82, then GNSS freezes > 2.5 s -> "信号中断"
            AccelDebugStep(0L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 22.0),
            AccelDebugStep(1_000L, speedKmh = 52.0),
            AccelDebugStep(1_000L, speedKmh = 72.0),
            AccelDebugStep(1_000L, speedKmh = 82.0),
            // Wait for ZeroHundredSession.tick() MAX_GAP_NS (2.5 s) timeout
            AccelDebugStep(2_800L),
        )

        AccelDebugScenario.FINISH_SPIKE -> listOf(
            // Hits 102 then drops to 68 (< 88) -> rejected as "数据异常"
            AccelDebugStep(0L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 0.0),
            AccelDebugStep(1_000L, speedKmh = 25.0),
            AccelDebugStep(1_000L, speedKmh = 62.0),
            AccelDebugStep(1_000L, speedKmh = 102.0),
            AccelDebugStep(1_000L, speedKmh = 68.0),
        )

        AccelDebugScenario.WAITING_GPS -> listOf(
            AccelDebugStep(0L, clearFix = true),
        )
    }
}

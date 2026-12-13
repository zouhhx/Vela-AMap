package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.domain.engine.DistanceFormat
import com.zouhu.speedlimit.domain.engine.OverspeedDetector
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.OverSpeedState
import com.zouhu.speedlimit.ui.CruiseUiState
import kotlin.math.floor
import kotlin.math.roundToInt

data class CruiseDemoStep(
    val id: String,
    val stageNumber: Int,
    val title: String,
    val expectation: String,
    val durationMs: Long,
)

data class CruiseDemoFrame(
    val stepIndex: Int,
    val step: CruiseDemoStep,
    val stepProgress: Float,
    val totalProgress: Float,
    val finished: Boolean,
    val uiState: CruiseUiState,
    val severeAlertActive: Boolean,
)

/**
 * Pure deterministic timeline for the debug-only Home Cruise UI showcase.
 *
 * Strictly reflects what AMap `AimlessMode` (`startAimlessMode(3)`) can actually deliver:
 *  - Live speed gauge (GPS searching -> live speed)
 *  - Electronic speed cameras (`cameraAhead`, distance countdown <= 800 m, camera limit)
 *  - Overspeed states (`NORMAL` / `OVER` / `SEVERE`) driven solely by active camera limit
 *
 * Deliberately excludes capabilities absent in AMap AimlessMode: no general road speed limit,
 * no cruise lane guide, no traffic light countdown, and no native cruise interval average.
 */
object CruiseDemoScenario {
    const val APPROACH_CAM_LIMIT_KMH = 80
    const val ENFORCEMENT_CAM_LIMIT_KMH = 60

    val steps: List<CruiseDemoStep> = listOf(
        CruiseDemoStep(
            id = "searching_to_live",
            stageNumber = 1,
            title = "搜星占位 → 实时车速",
            expectation = "先展示「—」搜星呼吸占位，随后点亮实速 58（高德巡航无常规道路限速牌）",
            durationMs = 4_500L,
        ),
        CruiseDemoStep(
            id = "cruise_clear",
            stageNumber = 2,
            title = "自由巡航 · 无电子眼",
            expectation = "高速巡航 112 km/h，无测速电子眼时表盘保持正常色、无胶囊、无红光",
            durationMs = 4_200L,
        ),
        CruiseDemoStep(
            id = "point_camera_approach",
            stageNumber = 3,
            title = "测速电子眼接近（≤800m）",
            expectation = "底部平滑弹出 80 限速测速胶囊，距离实时递减，车速正常不变红",
            durationMs = 4_800L,
        ),
        CruiseDemoStep(
            id = "point_camera_over",
            stageNumber = 4,
            title = "测速电子眼 · 轻度超速（OVER）",
            expectation = "车速高于 60 电子眼限速但在阈值内：主表静态变红，无全屏红光闪烁",
            durationMs = 5_000L,
        ),
        CruiseDemoStep(
            id = "point_camera_severe",
            stageNumber = 5,
            title = "测速电子眼 · 严重超速（SEVERE）",
            expectation = "车速超阈值：主表、「超速」徽章与全屏四边红光同步闪烁（无超速提示音）",
            durationMs = 5_500L,
        ),
        CruiseDemoStep(
            id = "point_camera_passed",
            stageNumber = 6,
            title = "通过电子眼 · 恢复巡航",
            expectation = "通过测速点后胶囊平滑退场、四边红光淡出，恢复极简巡航界面",
            durationMs = 4_000L,
        ),
    )

    val totalStages: Int = steps.maxOf { it.stageNumber }
    val totalDurationMs: Long = steps.sumOf { it.durationMs }

    fun stepStartMs(index: Int): Long {
        val clamped = index.coerceIn(0, steps.lastIndex)
        var acc = 0L
        for (i in 0 until clamped) acc += steps[i].durationMs
        return acc
    }

    fun stepIndexAt(elapsedMs: Long): Int {
        val clamped = elapsedMs.coerceIn(0L, totalDurationMs)
        var acc = 0L
        for (i in steps.indices) {
            val end = acc + steps[i].durationMs
            if (clamped < end || i == steps.lastIndex) return i
            acc = end
        }
        return steps.lastIndex
    }

    internal fun mildOverSpeed(limit: Int, thresholdPct: Int): Int {
        if (thresholdPct <= 0) return limit + 1
        val severeEdge = floor(limit * (1.0 + thresholdPct / 100.0)).toInt()
        val mid = ((limit + severeEdge) / 2.0).roundToInt()
        return mid.coerceIn(limit + 1, severeEdge.coerceAtLeast(limit + 1))
    }

    internal fun severeOverSpeed(limit: Int, thresholdPct: Int): Int =
        floor(limit * (1.0 + thresholdPct / 100.0)).toInt() + 4

    fun frameAt(
        elapsedMs: Long,
        thresholdPct: Int,
    ): CruiseDemoFrame {
        val clampedMs = elapsedMs.coerceIn(0L, totalDurationMs)
        val finished = elapsedMs >= totalDurationMs
        val stepIdx = stepIndexAt(clampedMs)
        val baseStep = steps[stepIdx]
        val localMs = (clampedMs - stepStartMs(stepIdx)).coerceIn(0L, baseStep.durationMs)
        val p = (localMs.toFloat() / baseStep.durationMs.toFloat()).coerceIn(0f, 1f)
        val totalP = (clampedMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)

        val mildCamera = mildOverSpeed(ENFORCEMENT_CAM_LIMIT_KMH, thresholdPct)
        val severeCamera = severeOverSpeed(ENFORCEMENT_CAM_LIMIT_KMH, thresholdPct)

        val step = if (thresholdPct == 0 && baseStep.id == "point_camera_over") {
            baseStep.copy(expectation = "当前设置为 +0% 阈值，超限即直接触发 SEVERE 严重报警")
        } else {
            baseStep
        }

        var showSpeed = true
        var speedKmh = 64
        var cameraAhead = false
        var cameraType = CameraType.OTHER
        var cameraDistText = ""
        var cameraLabel = ""
        var cameraLimit: Int? = null

        when (baseStep.id) {
            "searching_to_live" -> {
                if (p < 0.45f) {
                    showSpeed = false
                    speedKmh = 0
                } else {
                    showSpeed = true
                    speedKmh = 58
                }
            }
            "cruise_clear" -> {
                speedKmh = 112
            }
            "point_camera_approach" -> {
                speedKmh = 76
                cameraAhead = true
                cameraType = CameraType.SPEED
                cameraDistText = DistanceFormat.format(lerp(760.0, 480.0, p))
                cameraLabel = "测速拍照"
                cameraLimit = APPROACH_CAM_LIMIT_KMH
            }
            "point_camera_over" -> {
                speedKmh = mildCamera
                cameraAhead = true
                cameraType = CameraType.SPEED
                cameraDistText = DistanceFormat.format(lerp(680.0, 410.0, p))
                cameraLabel = "测速拍照"
                cameraLimit = ENFORCEMENT_CAM_LIMIT_KMH
            }
            "point_camera_severe" -> {
                speedKmh = severeCamera
                cameraAhead = true
                cameraType = CameraType.SPEED
                cameraDistText = DistanceFormat.format(lerp(390.0, 90.0, p))
                cameraLabel = "测速拍照"
                cameraLimit = ENFORCEMENT_CAM_LIMIT_KMH
            }
            "point_camera_passed" -> {
                speedKmh = 62
            }
        }

        val overSpeed = if (!showSpeed || !cameraAhead) {
            OverSpeedState.NORMAL
        } else {
            OverspeedDetector.classify(
                speedKmh = speedKmh.toDouble(),
                limit = cameraLimit,
                cameraAhead = true,
                intervalPhase = IntervalPhase.NONE,
                thresholdPct = thresholdPct,
            )
        }
        val severeAlertActive = overSpeed == OverSpeedState.SEVERE

        // AMap AimlessMode contract: no road speed limit, no cruise lanes, no traffic light,
        // and no native cruise interval average.
        val uiState = CruiseUiState(
            speedKmh = speedKmh,
            limit = null,
            lanes = emptyList(),
            overSpeed = overSpeed,
            cameraAhead = cameraAhead,
            cameraType = cameraType,
            cameraDistText = cameraDistText,
            cameraLabel = cameraLabel,
            cameraLimit = cameraLimit,
            trafficLight = null,
            interval = IntervalSnapshot(),
            intervalLimit = null,
            intervalAvg = OverSpeedState.NORMAL,
            intervalAvgVisible = false,
            thresholdPct = thresholdPct,
            hasPosition = true,
            showCruiseData = showSpeed,
            showSpeed = showSpeed,
        )

        return CruiseDemoFrame(
            stepIndex = stepIdx,
            step = step,
            stepProgress = p,
            totalProgress = totalP,
            finished = finished,
            uiState = uiState,
            severeAlertActive = severeAlertActive,
        )
    }

    private fun lerp(start: Double, end: Double, fraction: Float): Double =
        start + (end - start) * fraction.coerceIn(0f, 1f)
}

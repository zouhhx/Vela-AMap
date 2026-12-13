package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.domain.engine.CruiseEnforcementSnapshot
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.IntervalPhase
import com.zouhu.speedlimit.domain.model.IntervalSnapshot
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.NavCamera
import com.zouhu.speedlimit.domain.model.NavEta
import com.zouhu.speedlimit.domain.model.NavLane
import com.zouhu.speedlimit.domain.model.NavManeuver
import com.zouhu.speedlimit.domain.model.NavState
import com.zouhu.speedlimit.domain.model.NavTurn
import com.zouhu.speedlimit.domain.model.NavUiState
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * One discrete step in the debug-only AMap navigation HUD demonstration.
 * Multiple sub-steps (e.g. 7a/7b/7c) share the same user-facing [stageNumber] (1..8) so the
 * overlay badge stays aligned with the 8 AMap-authentic navigation stages.
 */
data class NavAlertDemoStep(
    val id: String,
    val stageNumber: Int,
    val title: String,
    val expectation: String,
    val durationMs: Long,
)

data class NavAlertDemoFrame(
    val stepIndex: Int,
    val step: NavAlertDemoStep,
    val stepProgress: Float,
    val totalProgress: Float,
    val finished: Boolean,
    val nav: NavUiState,
    val cruise: CruiseEnforcementSnapshot,
)

/**
 * Pure deterministic timeline for the debug-only AMap navigation HUD demo.
 *
 * Strictly mirrors AMap `AMapNaviListener` real capabilities:
 *  - Turn guidance (`onNaviInfoUpdate`) + structured lanes (`showLaneInfo(AMapLaneInfo)`)
 *  - Speed / mobile speed cameras via `nav.camera` (`updateCameraInfo`)
 *  - Native interval speed sections via `cruise` (`updateIntervalCameraInfo`)
 *  - NO general road speed limit (`nav.speedLimit == null`, `cruise.roadSpeedLimit == null`)
 *    and NO traffic light countdown (`nav.trafficLight == null`).
 */
object NavAlertDemoScenario {
    const val POINT_CAMERA_LIMIT_KMH = 80
    const val MOBILE_CAMERA_LIMIT_KMH = 60
    const val INTERVAL_LIMIT_KMH = 80
    private const val INTERVAL_LENGTH_M = 3_000.0

    val steps: List<NavAlertDemoStep> = listOf(
        NavAlertDemoStep(
            id = "cruise_guidance",
            stageNumber = 1,
            title = "正常引导 · 结构化车道（无电子眼）",
            expectation = "高德导航无常规道路限速卡；展示转向与结构化推荐车道，车速保持正常色",
            durationMs = 4_800L,
        ),
        NavAlertDemoStep(
            id = "point_approach",
            stageNumber = 2,
            title = "固定测速接近（≤800m）",
            expectation = "顶部卡片平滑展开第 3 行测速提醒条，距离实时递减，车速正常不变红",
            durationMs = 5_000L,
        ),
        NavAlertDemoStep(
            id = "point_over",
            stageNumber = 3,
            title = "固定测速轻度超速（OVER）",
            expectation = "车速超电子眼限速但在阈值内：左下角车速静态变红，不闪烁、无红光",
            durationMs = 5_000L,
        ),
        NavAlertDemoStep(
            id = "point_severe",
            stageNumber = 4,
            title = "固定测速严重超速（SEVERE）",
            expectation = "车速红闪 + 轻弹 · 全屏四边红光呼吸（可拖图验透传与「回正」）",
            durationMs = 5_800L,
        ),
        NavAlertDemoStep(
            id = "mobile_camera",
            stageNumber = 5,
            title = "流动测速（FLOWSPEED）",
            expectation = "顶部切换为「移动测速」限速 60 提醒，验证高德流动测速回调表现",
            durationMs = 4_200L,
        ),
        NavAlertDemoStep(
            id = "point_passed",
            stageNumber = 5,
            title = "通过电子眼 · 提醒收起",
            expectation = "顶部第 3 行提醒条平滑收起，四边红光淡出，恢复正常引导态",
            durationMs = 3_500L,
        ),
        NavAlertDemoStep(
            id = "interval_approach",
            stageNumber = 6,
            title = "进入区间测速前（UNENTER）",
            expectation = "顶部平滑展开「进入区间测速」及限速 80 与距起点距离",
            durationMs = 4_800L,
        ),
        NavAlertDemoStep(
            id = "interval_inside_normal",
            stageNumber = 7,
            title = "区间测速中 · 均速正常",
            expectation = "顶部切为「区间测速」；左下角弹出等宽「均速」卡（正常态）",
            durationMs = 4_200L,
        ),
        NavAlertDemoStep(
            id = "interval_inside_over",
            stageNumber = 7,
            title = "区间测速中 · 均速轻度超速",
            expectation = "均速超限但在阈值内：均速数字静态变红，不闪烁、无红光",
            durationMs = 4_800L,
        ),
        NavAlertDemoStep(
            id = "interval_inside_severe",
            stageNumber = 7,
            title = "区间测速中 · 均速严重超速",
            expectation = "均速超阈值：均速红闪 + 全屏四边红光（实时车速回落正常）",
            durationMs = 5_500L,
        ),
        NavAlertDemoStep(
            id = "interval_ending",
            stageNumber = 8,
            title = "区间测速临近结束（≤500m）",
            expectation = "顶部自动切为「区间测速结束」，均速回落正常，红光淡出",
            durationMs = 4_200L,
        ),
        NavAlertDemoStep(
            id = "interval_exited",
            stageNumber = 8,
            title = "区间测速结束 · 恢复正常",
            expectation = "顶部提醒条与左下角均速卡全部平滑收起，恢复正常导航",
            durationMs = 3_500L,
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

    /** Speed strictly inside `(limit, limit * (1 + pct/100)]`, or `limit + 1` when `pct == 0`. */
    internal fun mildOverSpeed(limit: Int, thresholdPct: Int): Int {
        if (thresholdPct <= 0) return limit + 1
        val severeEdge = floor(limit * (1.0 + thresholdPct / 100.0)).toInt()
        val mid = ((limit + severeEdge) / 2.0).roundToInt()
        return mid.coerceIn(limit + 1, severeEdge.coerceAtLeast(limit + 1))
    }

    /** Speed guaranteed strictly above `limit * (1 + pct/100)`. */
    internal fun severeOverSpeed(limit: Int, thresholdPct: Int): Int =
        floor(limit * (1.0 + thresholdPct / 100.0)).toInt() + 4

    fun frameAt(
        elapsedMs: Long,
        thresholdPct: Int,
        fullView: Boolean = false,
        nowEpochMs: Long = 1_700_000_000_000L,
    ): NavAlertDemoFrame {
        val clampedMs = elapsedMs.coerceIn(0L, totalDurationMs)
        val finished = elapsedMs >= totalDurationMs

        var acc = 0L
        var stepIdx = steps.lastIndex
        var localMs = steps.last().durationMs
        for (i in steps.indices) {
            val end = acc + steps[i].durationMs
            if (clampedMs < end || i == steps.lastIndex) {
                stepIdx = i
                localMs = (clampedMs - acc).coerceIn(0L, steps[i].durationMs)
                break
            }
            acc = end
        }
        val baseStep = steps[stepIdx]
        val p = (localMs.toFloat() / baseStep.durationMs.toFloat()).coerceIn(0f, 1f)
        val totalP = (clampedMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)

        val normalSpeed = 76
        val mildPointSpeed = mildOverSpeed(POINT_CAMERA_LIMIT_KMH, thresholdPct)
        val severePointSpeed = severeOverSpeed(POINT_CAMERA_LIMIT_KMH, thresholdPct)
        val mildIntervalSpeed = mildOverSpeed(INTERVAL_LIMIT_KMH, thresholdPct)
        val severeIntervalSpeed = severeOverSpeed(INTERVAL_LIMIT_KMH, thresholdPct)

        val step = if (thresholdPct == 0 && (baseStep.id == "point_over" || baseStep.id == "interval_inside_over")) {
            baseStep.copy(expectation = "当前设置为 +0% 阈值，超限即直接触发 SEVERE 严重报警")
        } else {
            baseStep
        }

        val turnDistM = lerp(920.0, 260.0, totalP).roundToInt()
        val remainingRouteM = lerp(27_600.0, 22_800.0, totalP).roundToInt()
        val remainingSec = lerp(2_040.0, 1_740.0, totalP).roundToInt()

        var speedKmh = normalSpeed
        var navCamera: NavCamera? = null
        var cruise = CruiseEnforcementSnapshot()

        when (baseStep.id) {
            "cruise_guidance" -> {
                speedKmh = 92
            }
            "point_approach" -> {
                speedKmh = normalSpeed
                navCamera = NavCamera(
                    type = CameraType.SPEED,
                    distanceM = lerp(740.0, 520.0, p).roundToInt(),
                    limit = POINT_CAMERA_LIMIT_KMH,
                )
            }
            "point_over" -> {
                speedKmh = mildPointSpeed
                navCamera = NavCamera(
                    type = CameraType.SPEED,
                    distanceM = lerp(500.0, 320.0, p).roundToInt(),
                    limit = POINT_CAMERA_LIMIT_KMH,
                )
            }
            "point_severe" -> {
                speedKmh = severePointSpeed
                navCamera = NavCamera(
                    type = CameraType.SPEED,
                    distanceM = lerp(300.0, 80.0, p).roundToInt(),
                    limit = POINT_CAMERA_LIMIT_KMH,
                )
            }
            "mobile_camera" -> {
                speedKmh = 58
                navCamera = NavCamera(
                    type = CameraType.MOBILE,
                    distanceM = lerp(460.0, 180.0, p).roundToInt(),
                    limit = MOBILE_CAMERA_LIMIT_KMH,
                )
            }
            "point_passed" -> {
                speedKmh = normalSpeed
            }
            "interval_approach" -> {
                speedKmh = 78
                cruise = CruiseEnforcementSnapshot(
                    interval = IntervalSnapshot(
                        phase = IntervalPhase.APPROACH,
                        distanceToStartM = lerp(720.0, 120.0, p),
                    ),
                    intervalSpeedLimit = INTERVAL_LIMIT_KMH,
                    intervalAvgVisible = false,
                )
            }
            "interval_inside_normal" -> {
                speedKmh = 78
                val traveled = lerp(200.0, 950.0, p)
                cruise = CruiseEnforcementSnapshot(
                    interval = IntervalSnapshot(
                        phase = IntervalPhase.INSIDE,
                        traveledM = traveled,
                        elapsedS = 40.0,
                        validSpeedS = 40.0,
                        avgKmh = 76.0,
                        lengthM = INTERVAL_LENGTH_M,
                    ),
                    intervalSpeedLimit = INTERVAL_LIMIT_KMH,
                    intervalAvgVisible = true,
                )
            }
            "interval_inside_over" -> {
                speedKmh = mildIntervalSpeed
                val traveled = lerp(950.0, 1_750.0, p)
                cruise = CruiseEnforcementSnapshot(
                    interval = IntervalSnapshot(
                        phase = IntervalPhase.INSIDE,
                        traveledM = traveled,
                        elapsedS = 75.0,
                        validSpeedS = 75.0,
                        avgKmh = mildIntervalSpeed.toDouble(),
                        lengthM = INTERVAL_LENGTH_M,
                    ),
                    intervalSpeedLimit = INTERVAL_LIMIT_KMH,
                    intervalAvgVisible = true,
                )
            }
            "interval_inside_severe" -> {
                // Instantaneous speed drops back to normal while average speed is SEVERE,
                // demonstrating independent interval-average severe alerting.
                speedKmh = 78
                val traveled = lerp(1_750.0, 2_450.0, p)
                cruise = CruiseEnforcementSnapshot(
                    interval = IntervalSnapshot(
                        phase = IntervalPhase.INSIDE,
                        traveledM = traveled,
                        elapsedS = 110.0,
                        validSpeedS = 110.0,
                        avgKmh = severeIntervalSpeed.toDouble(),
                        lengthM = INTERVAL_LENGTH_M,
                    ),
                    intervalSpeedLimit = INTERVAL_LIMIT_KMH,
                    intervalAvgVisible = true,
                )
            }
            "interval_ending" -> {
                speedKmh = normalSpeed
                val traveled = lerp(2_520.0, 2_940.0, p)
                cruise = CruiseEnforcementSnapshot(
                    interval = IntervalSnapshot(
                        phase = IntervalPhase.INSIDE,
                        traveledM = traveled,
                        elapsedS = 135.0,
                        validSpeedS = 135.0,
                        avgKmh = 78.0,
                        lengthM = INTERVAL_LENGTH_M,
                    ),
                    intervalSpeedLimit = INTERVAL_LIMIT_KMH,
                    intervalAvgVisible = true,
                )
            }
            "interval_exited" -> {
                speedKmh = normalSpeed
            }
        }

        val nav = NavUiState(
            navState = NavState.TURN,
            turn = NavTurn(
                maneuver = NavManeuver.LEFT,
                distanceM = turnDistM,
                roadName = "智谷大道",
            ),
            eta = NavEta(
                distanceM = remainingRouteM,
                remainingSec = remainingSec,
                arrivalEpoch = nowEpochMs + remainingSec * 1_000L,
            ),
            lanes = DEMO_LANES,
            camera = navCamera,
            trafficLight = null,
            speedKmh = speedKmh,
            speedLimit = null,
            fullView = fullView,
        )

        return NavAlertDemoFrame(
            stepIndex = stepIdx,
            step = step,
            stepProgress = p,
            totalProgress = totalP,
            finished = finished,
            nav = nav,
            cruise = cruise,
        )
    }

    private fun lerp(start: Double, end: Double, fraction: Float): Double =
        start + (end - start) * fraction.coerceIn(0f, 1f)

    private val DEMO_LANES: List<NavLane> = listOf(
        NavLane(directions = listOf(LaneDirection.LEFT), recommended = false),
        NavLane(directions = listOf(LaneDirection.STRAIGHT), recommended = true),
        NavLane(directions = listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT), recommended = true),
    )
}

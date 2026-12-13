package com.zouhu.speedlimit.data.nav

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.domain.model.NavPoint
import kotlin.math.abs
import kotlin.math.cos

/**
 * Pure geometry & traffic-overlay snapshot for headless AMap navigation map rendering.
 *
 * Consumed by `MapLayer` in both production navigation (`CruiseScreen`) and Debug emulator
 * navigation (`AmapEmulatorNavActivity`) so both render identical traffic-colored routes,
 * passed-route erasing, and 3D intersection turn arrows.
 */
data class NavMapOverlayState(
    val routeRevision: Int = 0,
    val routePoints: List<NavPoint> = emptyList(),
    /** Per-vertex texture index in 0..4 aligned with AMap `TrafficStatus`. */
    val trafficIndices: List<Int> = emptyList(),
    /** Continuous float vertex index along [routePoints] already passed by the car. */
    val passedVertexIndex: Float = 0f,
    /** Short polyline bending through the upcoming junction for AMap 3D `NavigateArrow`. */
    val turnArrowPoints: List<NavPoint> = emptyList(),
)

internal data class RawNavLink(
    val trafficStatus: Int,
    val coords: List<NavPoint>,
)

internal data class RawNavStep(
    val iconType: Int,
    val links: List<RawNavLink>,
)

internal data class NavRouteGeometry(
    val points: List<NavPoint>,
    val trafficIndices: List<Int>,
    val stepEndVertexIndices: List<Int>,
    val linkVertexRanges: Map<Long, IntRange>,
)

internal object AmapNavRouteVisuals {
    const val TRAFFIC_UNKNOWN = 0
    const val TRAFFIC_SMOOTH = 1
    const val TRAFFIC_SLOW = 2
    const val TRAFFIC_JAM = 3
    const val TRAFFIC_VERY_JAM = 4

    private const val COORD_EPS = 1e-7
    private const val TURN_ARROW_BACK_M = 28.0
    private const val TURN_ARROW_FORWARD_M = 34.0
    private const val TURN_ARROW_MAX_APPROACH_M = 500
    private const val TURN_ARROW_MIN_LENGTH_M = 8.0

    fun normalizeTrafficStatus(status: Int): Int = when (status) {
        TRAFFIC_SMOOTH,
        TRAFFIC_SLOW,
        TRAFFIC_JAM,
        TRAFFIC_VERY_JAM,
        -> status
        else -> TRAFFIC_UNKNOWN
    }

    /**
     * Converts clockwise compass bearing (`0° = N, 90° = E`) into AMap `Marker.setRotateAngle`
     * counter-clockwise degrees (`0° = N, 270° = E`).
     */
    fun toAmapMarkerRotateAngle(bearingDeg: Float): Float {
        if (!bearingDeg.isFinite()) return 0f
        val normalized = ((bearingDeg % 360f) + 360f) % 360f
        return (360f - normalized) % 360f
    }

    fun packStepLink(stepIndex: Int, linkIndex: Int): Long =
        (stepIndex.toLong() shl 32) or (linkIndex.toLong() and 0xFFFF_FFFFL)

    fun buildRouteGeometry(
        steps: List<RawNavStep>,
        fallbackCoords: List<NavPoint>,
        trafficByLinkIndex: Map<Int, Int> = emptyMap(),
    ): NavRouteGeometry {
        val points = ArrayList<NavPoint>(fallbackCoords.size.coerceAtLeast(16))
        val traffic = ArrayList<Int>(fallbackCoords.size.coerceAtLeast(16))
        val stepEnds = ArrayList<Int>(steps.size)
        val linkRanges = HashMap<Long, IntRange>()

        var globalLinkIdx = 0
        steps.forEachIndexed { stepIdx, step ->
            step.links.forEachIndexed { linkIdx, link ->
                val rawStatus = normalizeTrafficStatus(link.trafficStatus)
                val status = if (rawStatus != TRAFFIC_UNKNOWN) {
                    rawStatus
                } else {
                    normalizeTrafficStatus(trafficByLinkIndex[globalLinkIdx] ?: TRAFFIC_UNKNOWN)
                }
                globalLinkIdx += 1

                val validCoords = link.coords.filter(::isValidPoint)
                if (validCoords.isEmpty()) return@forEachIndexed

                val firstReusesPrev = points.isNotEmpty() && isSamePoint(points.last(), validCoords.first())
                val startVertex = if (firstReusesPrev) points.lastIndex else points.size
                if (firstReusesPrev) {
                    // Segment (startVertex -> startVertex + 1) belongs to this link.
                    traffic[points.lastIndex] = status
                }
                validCoords.forEachIndexed { idx, pt ->
                    if (idx == 0 && firstReusesPrev) return@forEachIndexed
                    if (points.isNotEmpty() && isSamePoint(points.last(), pt)) return@forEachIndexed
                    points += pt
                    traffic += status
                }
                val endVertex = (points.size - 1).coerceAtLeast(startVertex)
                linkRanges[packStepLink(stepIdx, linkIdx)] = startVertex..endVertex
            }
            if (points.isNotEmpty()) {
                stepEnds += points.lastIndex
            }
        }

        if (points.size < 2) {
            points.clear()
            traffic.clear()
            stepEnds.clear()
            linkRanges.clear()
            fallbackCoords.filter(::isValidPoint).forEach { pt ->
                if (points.isEmpty() || !isSamePoint(points.last(), pt)) {
                    points += pt
                    traffic += TRAFFIC_UNKNOWN
                }
            }
            if (points.isNotEmpty()) {
                stepEnds += points.lastIndex
            }
        }

        return NavRouteGeometry(
            points = points,
            trafficIndices = traffic,
            stepEndVertexIndices = stepEnds,
            linkVertexRanges = linkRanges,
        )
    }

    /**
     * Projects the current car pose onto the active link window to produce a smooth continuous
     * vertex index for AMap `Polyline.setShownRange(passedVertexIndex, lastIndex)`.
     */
    fun computePassedVertexIndex(
        geometry: NavRouteGeometry,
        curStep: Int,
        curLink: Int,
        curPoint: Int,
        carLat: Double,
        carLng: Double,
        previousPassed: Float,
    ): Float {
        val pts = geometry.points
        if (pts.size < 2) return 0f
        val maxEnd = (pts.size - 1).toFloat()

        val linkRange = geometry.linkVertexRanges[packStepLink(curStep, curLink)]
        val windowStart: Int
        val windowEnd: Int
        if (linkRange != null) {
            windowStart = (linkRange.first - 2).coerceAtLeast(0)
            windowEnd = (linkRange.last + 2).coerceAtMost(pts.size - 1)
        } else {
            val base = previousPassed.toInt().coerceIn(0, pts.size - 1)
            windowStart = (base - 3).coerceAtLeast(0)
            windowEnd = (base + 24).coerceAtMost(pts.size - 1)
        }

        val hasCar = carLat.isFinite() && carLng.isFinite() && (carLat != 0.0 || carLng != 0.0)
        val candidate = if (hasCar && windowEnd > windowStart) {
            projectOntoWindow(pts, windowStart, windowEnd, carLat, carLng)
        } else if (linkRange != null) {
            (linkRange.first + curPoint.coerceAtLeast(0)).coerceIn(linkRange.first, linkRange.last).toFloat()
        } else {
            previousPassed
        }

        val clamped = candidate.coerceIn(0f, maxEnd)
        // Suppress small backward GPS jitter while still allowing genuine route/step resets.
        return if (clamped < previousPassed && previousPassed - clamped < 4f) {
            previousPassed.coerceIn(0f, maxEnd)
        } else {
            clamped
        }
    }

    /**
     * Extracts a fixed-length polyline (~28 m before and ~34 m after the upcoming maneuver corner)
     * for AMap's 3D `NavigateArrow`. Returns empty when on the final destination step or far away.
     */
    fun extractTurnArrowPoints(
        geometry: NavRouteGeometry,
        curStep: Int,
        curStepRetainDistanceM: Int,
        backMeters: Double = TURN_ARROW_BACK_M,
        forwardMeters: Double = TURN_ARROW_FORWARD_M,
        maxApproachM: Int = TURN_ARROW_MAX_APPROACH_M,
    ): List<NavPoint> {
        val pts = geometry.points
        if (pts.size < 3) return emptyList()
        if (curStep < 0 || curStep >= geometry.stepEndVertexIndices.lastIndex) return emptyList()
        if (curStepRetainDistanceM > maxApproachM) return emptyList()

        val cornerIdx = geometry.stepEndVertexIndices[curStep]
        if (cornerIdx <= 0 || cornerIdx >= pts.lastIndex) return emptyList()

        val tail = walkFromCorner(pts, cornerIdx, stepDir = -1, targetMeters = backMeters).asReversed()
        val head = walkFromCorner(pts, cornerIdx, stepDir = +1, targetMeters = forwardMeters)

        val result = ArrayList<NavPoint>(tail.size + 1 + head.size)
        result.addAll(tail)
        result += pts[cornerIdx]
        result.addAll(head)

        if (result.size < 2) return emptyList()
        var totalM = 0.0
        for (i in 0 until result.lastIndex) {
            totalM += BaiduMappers.haversine(
                result[i].lat,
                result[i].lng,
                result[i + 1].lat,
                result[i + 1].lng,
            )
        }
        return if (totalM >= TURN_ARROW_MIN_LENGTH_M) result else emptyList()
    }

    private fun walkFromCorner(
        pts: List<NavPoint>,
        cornerIdx: Int,
        stepDir: Int,
        targetMeters: Double,
    ): List<NavPoint> {
        val out = ArrayList<NavPoint>(8)
        var remaining = targetMeters
        var idx = cornerIdx
        while (remaining > 0.25) {
            val nextIdx = idx + stepDir
            if (nextIdx !in pts.indices) break
            val a = pts[idx]
            val b = pts[nextIdx]
            val segM = BaiduMappers.haversine(a.lat, a.lng, b.lat, b.lng)
            if (!segM.isFinite() || segM <= 0.05) {
                idx = nextIdx
                continue
            }
            if (segM >= remaining) {
                val frac = (remaining / segM).coerceIn(0.0, 1.0)
                out += NavPoint(
                    lat = a.lat + (b.lat - a.lat) * frac,
                    lng = a.lng + (b.lng - a.lng) * frac,
                )
                break
            } else {
                out += b
                remaining -= segM
                idx = nextIdx
            }
        }
        return out
    }

    private fun projectOntoWindow(
        pts: List<NavPoint>,
        startIdx: Int,
        endIdx: Int,
        carLat: Double,
        carLng: Double,
    ): Float {
        val cosLat = cos(Math.toRadians(carLat)).coerceAtLeast(0.1)
        var bestDistSq = Double.POSITIVE_INFINITY
        var bestVertex = startIdx.toFloat()

        for (i in startIdx until endIdx) {
            val ax = (pts[i].lng - carLng) * cosLat
            val ay = pts[i].lat - carLat
            val bx = (pts[i + 1].lng - carLng) * cosLat
            val by = pts[i + 1].lat - carLat
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq > 1e-18) {
                ((-ax * dx - ay * dy) / lenSq).coerceIn(0.0, 1.0)
            } else {
                0.0
            }
            val px = ax + dx * t
            val py = ay + dy * t
            val distSq = px * px + py * py
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestVertex = (i + t).toFloat()
            }
        }
        return bestVertex
    }

    private fun isValidPoint(pt: NavPoint): Boolean =
        pt.lat.isFinite() && pt.lng.isFinite() &&
            pt.lat in -90.0..90.0 && pt.lng in -180.0..180.0 &&
            (pt.lat != 0.0 || pt.lng != 0.0)

    private fun isSamePoint(a: NavPoint, b: NavPoint): Boolean =
        abs(a.lat - b.lat) < COORD_EPS && abs(a.lng - b.lng) < COORD_EPS
}

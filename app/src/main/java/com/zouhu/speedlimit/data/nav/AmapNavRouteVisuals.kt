package com.zouhu.speedlimit.data.nav

import com.zouhu.speedlimit.data.map.baidu.BaiduMappers
import com.zouhu.speedlimit.domain.model.NavPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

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
    const val DEFAULT_DRIVING_TILT_DEG = 58f
    private const val MIN_DRIVING_TILT_DEG = 0f
    private const val MAX_LOOKAHEAD_TILT_DEG = 68f
    private const val BASE_45_DEG_LOOKAHEAD_GAIN = 0.32
    private const val SEC_45_MINUS_1 = 0.41421356237309515
    private const val DRIVING_LOOKAHEAD_HEIGHT_FRAC = 0.29f
    private const val DRIVING_LOOKAHEAD_BOTTOM_RESERVE_DP = 185f
    private const val DRIVING_LOOKAHEAD_MIN_DP = 48f
    private const val DRIVING_LOOKAHEAD_MAX_DP = 275f

    private const val DEFAULT_DRIVING_INTERP_MS = 1_080L
    private const val MIN_DRIVING_INTERP_MS = 720L
    private const val MAX_DRIVING_INTERP_MS = 1_250L
    private const val DRIVING_INTERP_CUSHION_MS = 80L
    private const val DRIVING_INTERP_MAX_STEP_M = 180.0

    data class DrivingPoseSample(
        val lat: Double,
        val lng: Double,
        val bearing: Float,
    )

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

    /**
     * Converts a world compass bearing into screen-space CCW degrees for an AMap billboard marker
     * (`setFlat(false)`), matching AMap SDK `MovingPointOverlay`'s `(360 - world + camera) mod 360`
     * convention so car puck and compass ring stay circular at steep 3D camera tilts (`58°–62°`).
     */
    fun toAmapScreenMarkerAngle(worldBearingDeg: Float, cameraBearingDeg: Float): Float {
        if (!worldBearingDeg.isFinite() || !cameraBearingDeg.isFinite()) return 0f
        return toAmapMarkerRotateAngle(worldBearingDeg - cameraBearingDeg)
    }

    /** Linearly interpolates position and shortest-arc compass heading between two 1 Hz samples. */
    fun interpolateDrivingPose(
        from: DrivingPoseSample,
        to: DrivingPoseSample,
        fraction: Float,
    ): DrivingPoseSample {
        val t = fraction.coerceIn(0f, 1f)
        val lat = from.lat + (to.lat - from.lat) * t.toDouble()
        val lng = from.lng + (to.lng - from.lng) * t.toDouble()
        val delta = shortestBearingDelta(from.bearing, to.bearing)
        val bearing = normalizeBearing(from.bearing + delta * t)
        return DrivingPoseSample(lat = lat, lng = lng, bearing = bearing)
    }

    /**
     * Resolves the continuous VSync interpolation window for a new navigation pose tick.
     * Returns `0L` to snap immediately on invalid distances or reroute/teleport jumps (> 180 m);
     * otherwise adds a small 80 ms cushion over the measured tick interval so consecutive 1 Hz
     * updates glide seamlessly without end-of-second flat pauses.
     */
    fun resolveDrivingInterpDurationMs(
        intervalMs: Long,
        distanceM: Double,
        defaultDurationMs: Long = DEFAULT_DRIVING_INTERP_MS,
    ): Long {
        if (!distanceM.isFinite() || distanceM < 0.0 || distanceM > DRIVING_INTERP_MAX_STEP_M) {
            return 0L
        }
        if (intervalMs <= 0L) return defaultDurationMs
        return (intervalMs + DRIVING_INTERP_CUSHION_MS).coerceIn(
            MIN_DRIVING_INTERP_MS,
            MAX_DRIVING_INTERP_MS,
        )
    }

    fun normalizeBearing(bearingDeg: Float): Float {
        if (!bearingDeg.isFinite()) return 0f
        return ((bearingDeg % 360f) + 360f) % 360f
    }

    /** Shortest signed angular delta in `[-180, 180)` from [fromDeg] to [toDeg]. */
    fun shortestBearingDelta(fromDeg: Float, toDeg: Float): Float {
        val from = normalizeBearing(fromDeg)
        val to = normalizeBearing(toDeg)
        return (((to - from + 540f) % 360f) + 360f) % 360f - 180f
    }

    /**
     * Computes forward compass azimuth (`0..360°`) along [points] starting at continuous vertex
     * index [vertexIndex] and looking [lookaheadMeters] down the route so tiny start-segment
     * jitter does not skew initial camera orientation.
     */
    fun computeRouteBearingAt(
        points: List<NavPoint>,
        vertexIndex: Float = 0f,
        lookaheadMeters: Double = 25.0,
    ): Float? {
        if (points.size < 2) return null
        val clamped = vertexIndex.coerceIn(0f, (points.size - 1).toFloat())
        val baseIdx = clamped.toInt().coerceIn(0, points.size - 2)
        val frac = (clamped - baseIdx).coerceIn(0f, 1f).toDouble()
        val start = NavPoint(
            lat = points[baseIdx].lat + (points[baseIdx + 1].lat - points[baseIdx].lat) * frac,
            lng = points[baseIdx].lng + (points[baseIdx + 1].lng - points[baseIdx].lng) * frac,
        )

        var prev = start
        var target = points[baseIdx + 1]
        var remaining = lookaheadMeters.coerceAtLeast(1.0)
        for (idx in (baseIdx + 1) until points.size) {
            val next = points[idx]
            val segM = BaiduMappers.haversine(prev.lat, prev.lng, next.lat, next.lng)
            if (!segM.isFinite() || segM <= 0.05) {
                prev = next
                continue
            }
            if (segM >= remaining) {
                val f = (remaining / segM).coerceIn(0.0, 1.0)
                target = NavPoint(
                    lat = prev.lat + (next.lat - prev.lat) * f,
                    lng = prev.lng + (next.lng - prev.lng) * f,
                )
                break
            }
            remaining -= segM
            prev = next
            target = next
        }

        val dist = BaiduMappers.haversine(start.lat, start.lng, target.lat, target.lng)
        if (!dist.isFinite() || dist < 0.5) return null
        return compassBearing(start, target)
    }

    private fun compassBearing(from: NavPoint, to: NavPoint): Float {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLng = Math.toRadians(to.lng - from.lng)
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        val deg = Math.toDegrees(atan2(y, x)).toFloat()
        return normalizeBearing(deg)
    }

    /**
     * Resolves a stable navigation heading that never points due North (`0°`) or spins randomly
     * when stationary at trip start or red lights:
     *  - Moving (`>= 3 km/h`): prefers AMap's road-matched `gpsBearing`.
     *  - Stationary (`< 3 km/h`): locks onto [routeTangentBearing] along the planned route ahead.
     */
    fun resolveNavHeading(
        speedKmh: Float,
        gpsBearing: Float,
        roadBearing: Float,
        routeTangentBearing: Float?,
        previousBearing: Float?,
    ): Float {
        val moving = speedKmh.isFinite() && speedKmh >= 3.0f
        if (moving) {
            if (gpsBearing.isFinite()) return normalizeBearing(gpsBearing)
            if (roadBearing.isFinite()) return normalizeBearing(roadBearing)
            if (routeTangentBearing != null && routeTangentBearing.isFinite()) {
                return normalizeBearing(routeTangentBearing)
            }
            if (previousBearing != null && previousBearing.isFinite()) {
                return normalizeBearing(previousBearing)
            }
            return 0f
        }
        if (routeTangentBearing != null && routeTangentBearing.isFinite()) {
            return normalizeBearing(routeTangentBearing)
        }
        if (roadBearing.isFinite() && roadBearing != 0f) {
            return normalizeBearing(roadBearing)
        }
        if (previousBearing != null && previousBearing.isFinite()) {
            return normalizeBearing(previousBearing)
        }
        if (gpsBearing.isFinite()) {
            return normalizeBearing(gpsBearing)
        }
        return 0f
    }

    data class CameraPose(
        val lat: Double,
        val lng: Double,
        val zoom: Float,
        val tilt: Float,
        val bearing: Float,
    )

    /**
     * Scales driving lookahead distance by camera tilt so the car puck remains anchored near the
     * lower-fifth band across steeper 3D pitches (default `58°`, up to `68°`), while keeping the
     * exact `1.32` baseline at `45°` and `1.0` at flat `0°`.
     */
    fun drivingLookaheadScaleForTilt(tiltDeg: Float): Double {
        val effective = if (tiltDeg.isFinite()) tiltDeg else DEFAULT_DRIVING_TILT_DEG
        val clamped = effective.coerceIn(MIN_DRIVING_TILT_DEG, MAX_LOOKAHEAD_TILT_DEG).toDouble()
        val cosTilt = cos(Math.toRadians(clamped)).coerceAtLeast(0.25)
        val secMinusOne = (1.0 / cosTilt) - 1.0
        return 1.0 + BASE_45_DEG_LOOKAHEAD_GAIN * (secMinusOne / SEC_45_MINUS_1)
    }

    /**
     * Computes the downward lookahead offset in dp so the car puck sits ~21%–22% above the bottom
     * edge (~78%–79% from top, leaving ~20 dp above the ETA strip for the circular compass ring)
     * on standard portrait phones while capping safely on compact and landscape screens.
     */
    fun drivingLookaheadOffsetDp(viewportHeightDp: Float): Float {
        val h = if (viewportHeightDp.isFinite()) {
            viewportHeightDp.coerceIn(320f, 1200f)
        } else {
            800f
        }
        val target = h * DRIVING_LOOKAHEAD_HEIGHT_FRAC
        val safeMax = (h * 0.5f - DRIVING_LOOKAHEAD_BOTTOM_RESERVE_DP).coerceAtLeast(DRIVING_LOOKAHEAD_MIN_DP)
        return minOf(target, safeMax).coerceIn(DRIVING_LOOKAHEAD_MIN_DP, DRIVING_LOOKAHEAD_MAX_DP)
    }

    /**
     * Offsets the centered 3D driving camera ahead of [carLat]/[carLng] along [bearingDeg] so the
     * car puck sits cleanly above the bottom ETA strip (~21%–22% from bottom on portrait phones)
     * without ever mutating AMap's native `setPointToCenter` projection anchor.
     */
    fun computeDrivingCameraTarget(
        carLat: Double,
        carLng: Double,
        zoom: Float,
        bearingDeg: Float,
        viewportHeightDp: Float,
        tiltDeg: Float = DEFAULT_DRIVING_TILT_DEG,
    ): NavPoint {
        if (!carLat.isFinite() || !carLng.isFinite() || !zoom.isFinite()) {
            return NavPoint(carLat, carLng)
        }
        val offsetDp = drivingLookaheadOffsetDp(viewportHeightDp)
        val cosLat = cos(Math.toRadians(carLat.coerceIn(-85.0, 85.0))).coerceAtLeast(0.1)
        val metersPerDp = (40_075_016.686 * cosLat) / (256.0 * 2.0.pow(zoom.toDouble()))
        val lookaheadM = offsetDp * metersPerDp * drivingLookaheadScaleForTilt(tiltDeg)
        val rad = Math.toRadians(normalizeBearing(bearingDeg).toDouble())
        val dNorthM = lookaheadM * cos(rad)
        val dEastM = lookaheadM * sin(rad)
        val dLat = dNorthM / 111_320.0
        val dLng = dEastM / (111_320.0 * cosLat)
        return NavPoint(
            lat = (carLat + dLat).coerceIn(-85.0, 85.0),
            lng = ((carLng + dLng + 540.0) % 360.0) - 180.0,
        )
    }

    /**
     * Pure Web-Mercator overview camera target fitting [route] inside the safe viewport margins
     * (between top guidance card and bottom ETA bar), with `tilt = 0f` and `bearing = 0f`.
     */
    fun computeOverviewCameraTarget(
        route: List<NavPoint>,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        density: Float,
        padLeftPx: Int,
        padRightPx: Int,
        padTopPx: Int,
        padBottomPx: Int,
        minZoom: Float = 3.5f,
        maxZoom: Float = 17.2f,
    ): CameraPose? {
        if (viewportWidthPx <= 0 || viewportHeightPx <= 0 || density <= 0f) return null
        val valid = route.filter(::isValidPoint)
        if (valid.size < 2) return null

        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        for (pt in valid) {
            val x = mercatorX(pt.lng)
            val y = mercatorY(pt.lat)
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }

        val usableW = (viewportWidthPx - padLeftPx - padRightPx).coerceAtLeast(64).toDouble()
        val usableH = (viewportHeightPx - padTopPx - padBottomPx).coerceAtLeast(64).toDouble()
        val tilePx = 256.0 * density.toDouble()
        val spanX = (maxX - minX).coerceAtLeast(1e-7)
        val spanY = (maxY - minY).coerceAtLeast(1e-7)

        val zoomX = ln(usableW / (tilePx * spanX)) / ln(2.0)
        val zoomY = ln(usableH / (tilePx * spanY)) / ln(2.0)
        val zoom = minOf(zoomX, zoomY).toFloat().coerceIn(minZoom, maxZoom)

        val worldPx = tilePx * 2.0.pow(zoom.toDouble())
        val midX = (minX + maxX) * 0.5
        val midY = (minY + maxY) * 0.5
        // Shift camera center opposite to asymmetric padding so route centers in usable window.
        val centerShiftXPx = (padRightPx - padLeftPx) * 0.5
        val centerShiftYPx = (padBottomPx - padTopPx) * 0.5
        val camX = (midX + centerShiftXPx / worldPx).coerceIn(0.0, 1.0)
        val camY = (midY + centerShiftYPx / worldPx).coerceIn(0.0001, 0.9999)

        return CameraPose(
            lat = inverseMercatorY(camY),
            lng = camX * 360.0 - 180.0,
            zoom = zoom,
            tilt = 0f,
            bearing = 0f,
        )
    }

    /**
     * Exponential zoom-coupled camera interpolation between [start] and [end]:
     *  - Center shifts proportionally to `2^(-z)` so zooming IN locks onto the car early (never
     *    flying over uncached mid-route suburbs) and zooming OUT expands calmly around the car.
     *  - Tilt eases gently (late when entering 3D, early when flattening to 2D Overview).
     *  - Bearing rotates strictly along the shortest arc.
     */
    fun interpolateCameraGlide(
        start: CameraPose,
        end: CameraPose,
        fraction: Float,
        entering3d: Boolean,
    ): CameraPose {
        val t = fraction.coerceIn(0f, 1f)
        val z = start.zoom + (end.zoom - start.zoom) * t
        val scale0 = 2.0.pow(-start.zoom.toDouble())
        val scale1 = 2.0.pow(-end.zoom.toDouble())
        val denom = scale0 - scale1
        val centerWeight = if (abs(end.zoom - start.zoom) >= 0.05f && abs(denom) > 1e-12) {
            ((2.0.pow(-z.toDouble()) - scale1) / denom).coerceIn(0.0, 1.0)
        } else {
            (1.0 - t.toDouble()).coerceIn(0.0, 1.0)
        }
        val lat = end.lat + centerWeight * (start.lat - end.lat)
        val lng = end.lng + centerWeight * (start.lng - end.lng)

        val pitchRaw = if (entering3d) {
            ((t - 0.18f) / 0.82f).coerceIn(0f, 1f)
        } else {
            (t / 0.65f).coerceIn(0f, 1f)
        }
        val pitchEase = pitchRaw * pitchRaw * (3f - 2f * pitchRaw)
        val tilt = start.tilt + (end.tilt - start.tilt) * pitchEase

        val deltaBearing = shortestBearingDelta(start.bearing, end.bearing)
        val bearing = normalizeBearing(start.bearing + deltaBearing * t)

        return CameraPose(
            lat = lat,
            lng = lng,
            zoom = z,
            tilt = tilt,
            bearing = bearing,
        )
    }

    private fun mercatorX(lng: Double): Double = (lng + 180.0) / 360.0

    private fun mercatorY(lat: Double): Double {
        val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        return 0.5 - ln(tan(PI / 4.0 + rad / 2.0)) / (2.0 * PI)
    }

    private fun inverseMercatorY(y: Double): Double {
        val n = PI * (1.0 - 2.0 * y)
        return Math.toDegrees(atan(sinh(n)))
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

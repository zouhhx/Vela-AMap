package com.zouhu.speedlimit.domain.engine

import com.zouhu.speedlimit.domain.model.CameraInfo
import com.zouhu.speedlimit.domain.model.CameraType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class PassedCameraTrackerTest {
    private val originLat = 31.0
    private val originLng = 121.0

    /** Offset (eastM, northM) from (originLat, originLng) in local GCJ-02 meters. */
    private fun gcjAt(eastM: Double, northM: Double = 0.0): Pair<Double, Double> {
        val dLat = northM / 111_320.0
        val dLng = eastM / (111_320.0 * cos(Math.toRadians(originLat)))
        return (originLat + dLat) to (originLng + dLng)
    }

    private fun speedCamAt(
        eastM: Double,
        northM: Double = 0.0,
        linkId: String = "100",
        offsetM: Double = 50.0,
    ): CameraInfo {
        val (lat, lng) = gcjAt(eastM, northM)
        return CameraInfo(
            type = CameraType.SPEED,
            rawType = 1,
            speedLimit = 60,
            distanceM = 0.0,
            linkId = linkId,
            offsetM = offsetM,
            latitude = lat,
            longitude = lng,
        )
    }

    private fun tick(
        tracker: PassedCameraTracker,
        cameras: List<CameraInfo>,
        eastM: Double,
        northM: Double = 0.0,
        speedMps: Double = 12.0,
        bearingDeg: Double = 90.0,
        hasBearing: Boolean = true,
        hasSpeed: Boolean = true,
    ): List<CameraInfo> {
        val (carLat, carLng) = gcjAt(eastM, northM)
        val updated = cameras.map { cam ->
            cam.copy(distanceM = haversineM(carLat, carLng, cam.latitude, cam.longitude))
        }
        return tracker.filterActive(
            cameras = updated,
            carLatGcj02 = carLat,
            carLngGcj02 = carLng,
            speedMps = speedMps,
            hasSpeed = hasSpeed,
            bearingDeg = bearingDeg,
            hasBearing = hasBearing,
        )
    }

    @Test
    fun `straight-line pass-through evicts camera once vehicle moves 25m beyond closest approach`() {
        val tracker = PassedCameraTracker()
        val list = listOf(speedCamAt(eastM = 100.0))

        // Approaching: 100m, 40m, 10m ahead — stays visible.
        assertEquals(1, tick(tracker, list, eastM = 0.0).size)
        assertEquals(1, tick(tracker, list, eastM = 60.0).size)
        assertEquals(1, tick(tracker, list, eastM = 90.0).size)
        // Just passed by 10m (under 25m margin) — still conservative.
        assertEquals(1, tick(tracker, list, eastM = 110.0).size)
        // Passed by 40m (minDist <= 50m, dist >= minDist + 25m, bearing ~270 deg behind) -> evicted!
        assertTrue(tick(tracker, list, eastM = 140.0).isEmpty())
    }

    @Test
    fun `rear-hemisphere receding evicts camera already behind car after 2 moving ticks`() {
        val tracker = PassedCameraTracker()
        val list = listOf(speedCamAt(eastM = 0.0))

        // First observation already 60m past the camera heading east (bearing 90, cam is due west 270).
        assertEquals(1, tick(tracker, list, eastM = 60.0).size)
        assertEquals(1, tick(tracker, list, eastM = 75.0).size)
        // Second consecutive receding tick with dist >= minDist + 20m -> evicted!
        assertTrue(tick(tracker, list, eastM = 90.0).isEmpty())
    }

    @Test
    fun `stationary or creeping vehicle never evicts nearby camera`() {
        val tracker = PassedCameraTracker()
        val list = listOf(speedCamAt(eastM = 10.0))

        // Even with noisy GPS jitter around the camera while stopped, speed < 1.5 m/s prevents eviction.
        assertEquals(1, tick(tracker, list, eastM = 0.0, speedMps = 0.4).size)
        assertEquals(1, tick(tracker, list, eastM = 50.0, speedMps = 0.8).size)
        assertEquals(1, tick(tracker, list, eastM = 80.0, speedMps = 1.0).size)
    }

    @Test
    fun `ahead camera on curve or cloverleaf ramp is not falsely evicted`() {
        val tracker = PassedCameraTracker()
        // Camera sits 220m ahead-northeast while car temporarily curves slightly away then back.
        val list = listOf(speedCamAt(eastM = 220.0, northM = 40.0))

        assertEquals(1, tick(tracker, list, eastM = 0.0, bearingDeg = 80.0).size)
        assertEquals(1, tick(tracker, list, eastM = 20.0, bearingDeg = 120.0).size)
        assertEquals(1, tick(tracker, list, eastM = 40.0, bearingDeg = 75.0).size)
    }

    @Test
    fun `interval start and end cameras are never evicted`() {
        val tracker = PassedCameraTracker()
        val (sLat, sLng) = gcjAt(eastM = 20.0)
        val (eLat, eLng) = gcjAt(eastM = 30.0)
        val startCam = CameraInfo(
            type = CameraType.INTERVAL,
            rawType = 5,
            speedLimit = 80,
            distanceM = 0.0,
            linkId = "1",
            offsetM = 10.0,
            latitude = sLat,
            longitude = sLng,
        )
        val endCam = CameraInfo(
            type = CameraType.INTERVAL,
            rawType = 9,
            speedLimit = 80,
            distanceM = 0.0,
            linkId = "2",
            offsetM = 20.0,
            latitude = eLat,
            longitude = eLng,
        )
        val list = listOf(startCam, endCam)

        assertEquals(2, tick(tracker, list, eastM = 0.0).size)
        assertEquals(2, tick(tracker, list, eastM = 25.0).size)
        assertEquals(2, tick(tracker, list, eastM = 80.0).size)
        assertEquals(2, tick(tracker, list, eastM = 120.0).size)
    }

    @Test
    fun `sticky eviction survives immediate refresh and clears on reset`() {
        val tracker = PassedCameraTracker()
        val list = listOf(speedCamAt(eastM = 30.0))

        tracker.onRefresh(list)
        assertEquals(1, tick(tracker, list, eastM = 20.0).size)
        assertTrue(tick(tracker, list, eastM = 70.0).isEmpty())

        // Server refresh still contains the same passed camera -> remains evicted.
        tracker.onRefresh(list)
        assertTrue(tick(tracker, list, eastM = 85.0).isEmpty())

        // After session reset (e.g. clearState/stopCruise), camera is tracked fresh.
        tracker.reset()
        assertEquals(1, tick(tracker, list, eastM = 0.0).size)
    }

    private fun haversineM(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}

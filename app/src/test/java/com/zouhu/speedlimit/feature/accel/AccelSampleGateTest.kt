package com.zouhu.speedlimit.feature.accel

import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.LocationSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zero-to-100 GNSS/FUSED sample acceptance gate aligned with LocationQuality.canShowSpeed. */
class AccelSampleGateTest {

    private fun baseSample(
        source: LocationSource = LocationSource.GPS,
        hasFix: Boolean = true,
        hasSpeed: Boolean = true,
        elapsedRealtimeNanos: Long = 10_000_000_000L,
        isMock: Boolean = false,
        hasSatelliteCount: Boolean = false,
        satelliteCount: Int = 0,
        speedFromGnss: Boolean = false,
    ) = GpsSample(
        latitude = 31.23,
        longitude = 121.47,
        speedMps = 12.5,
        hasFix = hasFix,
        hasSpeed = hasSpeed,
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        source = source,
        isMock = isMock,
        hasSatelliteCount = hasSatelliteCount,
        satelliteCount = satelliteCount,
        speedFromGnss = speedFromGnss,
    )

    @Test
    fun `accepts GPS fix with absent or sufficient satellite count`() {
        assertTrue(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = false)))
        assertTrue(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 4)))
        assertTrue(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 12)))
    }

    @Test
    fun `rejects GPS fix with fewer than four satellites`() {
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 3)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSatelliteCount = true, satelliteCount = 0)))
    }

    @Test
    fun `accepts FUSED fix backed by platform GNSS satellite count without speedFromGnss`() {
        val fusedOutdoor = baseSample(
            source = LocationSource.FUSED,
            speedFromGnss = false,
            hasSatelliteCount = true,
            satelliteCount = 8,
        )
        assertTrue(isUsableAccelSample(fusedOutdoor))
    }

    @Test
    fun `accepts FUSED fix carrying borrowed GNSS speed and rejects weak satellite count`() {
        assertTrue(
            isUsableAccelSample(
                baseSample(
                    source = LocationSource.FUSED,
                    speedFromGnss = true,
                    hasSatelliteCount = false,
                ),
            ),
        )
        assertTrue(
            isUsableAccelSample(
                baseSample(
                    source = LocationSource.FUSED,
                    speedFromGnss = true,
                    hasSatelliteCount = true,
                    satelliteCount = 6,
                ),
            ),
        )
        assertFalse(
            isUsableAccelSample(
                baseSample(
                    source = LocationSource.FUSED,
                    speedFromGnss = true,
                    hasSatelliteCount = true,
                    satelliteCount = 2,
                ),
            ),
        )
    }

    @Test
    fun `rejects indoor unbacked FUSED, NETWORK, mock, and incomplete samples`() {
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.FUSED, speedFromGnss = false, hasSatelliteCount = false)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.FUSED, speedFromGnss = false, hasSatelliteCount = true, satelliteCount = 3)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.NETWORK, speedFromGnss = true, hasSatelliteCount = true, satelliteCount = 10)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.UNKNOWN, hasSatelliteCount = true, satelliteCount = 10)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, isMock = true)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasFix = false)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, hasSpeed = false)))
        assertFalse(isUsableAccelSample(baseSample(source = LocationSource.GPS, elapsedRealtimeNanos = 0L)))
    }
}

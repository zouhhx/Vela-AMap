package com.zouhu.speedlimit.provider.baidu

import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.map.baidu.HorizonPosition
import com.zouhu.speedlimit.data.map.baidu.HorizonTrafficLight
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.TrafficLightInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** H2: 1 Hz lamp polling must use live distance and freshness windows, never frozen snapshots. */
class NearbyTrafficLightPollTest {

    @Test
    fun `same path light uses live offset minus position instead of frozen distanceToPos`() {
        val now = 100_000L
        val approachingLight = HorizonTrafficLight(
            pathId = 1,
            offset = 500.0,
            distanceToPos = 50.0, // frozen server value
        )

        // Car is 120m before the light -> 1 Hz polling enabled.
        assertTrue(
            hasNearbyTrafficLight(
                position = HorizonPosition(pathId = 1, offset = 380.0),
                positionAtMs = now - 1_000L,
                trafficLights = listOf(approachingLight),
                trafficLightsAtMs = now - 2_000L,
                lampLight = null,
                lampLightAtMs = 0L,
                latestGps = null,
                nowMs = now,
            ),
        )

        // Car drove past the light (offset 520 > 500), even though frozen distanceToPos is still 50m -> drop to 10s.
        assertFalse(
            hasNearbyTrafficLight(
                position = HorizonPosition(pathId = 1, offset = 520.0),
                positionAtMs = now - 1_000L,
                trafficLights = listOf(approachingLight),
                trafficLightsAtMs = now - 2_000L,
                lampLight = null,
                lampLightAtMs = 0L,
                latestGps = null,
                nowMs = now,
            ),
        )

        // Car is still 350m away on the same path -> drop to 10s.
        assertFalse(
            hasNearbyTrafficLight(
                position = HorizonPosition(pathId = 1, offset = 150.0),
                positionAtMs = now - 1_000L,
                trafficLights = listOf(approachingLight),
                trafficLightsAtMs = now - 2_000L,
                lampLight = null,
                lampLightAtMs = 0L,
                latestGps = null,
                nowMs = now,
            ),
        )
    }

    @Test
    fun `different path light uses live GPS haversine distance when loc is available`() {
        val now = 100_000L
        val carWgsLat = 31.2304
        val carWgsLng = 121.4737
        val (bdLat, bdLng) = CoordUtil.wgs84ToBd09(carWgsLat, carWgsLng)
        // ~55m north in latitude (~0.0005 deg)
        val nearLight = HorizonTrafficLight(
            pathId = 2,
            distanceToPos = 40.0,
            loc = listOf(bdLng, bdLat + 0.0005),
        )
        // ~1.1km north in latitude (0.01 deg), even though frozen distanceToPos says 40m
        val farLight = HorizonTrafficLight(
            pathId = 2,
            distanceToPos = 40.0,
            loc = listOf(bdLng, bdLat + 0.01),
        )
        val gps = GpsSample(latitude = carWgsLat, longitude = carWgsLng, hasFix = true)

        assertTrue(
            hasNearbyTrafficLight(
                position = HorizonPosition(pathId = 1, offset = 100.0),
                positionAtMs = now - 1_000L,
                trafficLights = listOf(nearLight),
                trafficLightsAtMs = now - 5_000L,
                lampLight = null,
                lampLightAtMs = 0L,
                latestGps = gps,
                nowMs = now,
            ),
        )
        assertFalse(
            hasNearbyTrafficLight(
                position = HorizonPosition(pathId = 1, offset = 100.0),
                positionAtMs = now - 1_000L,
                trafficLights = listOf(farLight),
                trafficLightsAtMs = now - 5_000L,
                lampLight = null,
                lampLightAtMs = 0L,
                latestGps = gps,
                nowMs = now,
            ),
        )
    }

    @Test
    fun `stale websocket lights beyond freshness window drop out of 1Hz polling`() {
        val now = 100_000L
        val light = HorizonTrafficLight(pathId = 1, offset = 200.0, distanceToPos = 80.0)

        assertFalse(
            hasNearbyTrafficLight(
                position = HorizonPosition(pathId = 1, offset = 120.0),
                positionAtMs = now - 500L,
                trafficLights = listOf(light),
                trafficLightsAtMs = now - WS_LIGHT_FRESH_MAX_MS - 1L,
                lampLight = null,
                lampLightAtMs = 0L,
                latestGps = null,
                nowMs = now,
            ),
        )
    }

    @Test
    fun `stale horizon position ignores frozen distanceToPos when loc is absent`() {
        val now = 100_000L
        val light = HorizonTrafficLight(pathId = 1, offset = 200.0, distanceToPos = 60.0, loc = null)

        assertFalse(
            hasNearbyTrafficLight(
                position = HorizonPosition(pathId = 1, offset = 140.0),
                positionAtMs = now - HORIZON_POS_FRESH_MAX_MS - 1L,
                trafficLights = listOf(light),
                trafficLightsAtMs = now - 2_000L,
                lampLight = null,
                lampLightAtMs = 0L,
                latestGps = null,
                nowMs = now,
            ),
        )
    }

    @Test
    fun `fresh lampLight within range triggers 1Hz polling and expires when stale or far`() {
        val now = 100_000L
        val nearLamp = TrafficLightInfo(distanceM = 120.0, timestampMs = now)
        val farLamp = TrafficLightInfo(distanceM = 250.0, timestampMs = now)

        assertTrue(
            hasNearbyTrafficLight(
                position = null,
                positionAtMs = 0L,
                trafficLights = emptyList(),
                trafficLightsAtMs = 0L,
                lampLight = nearLamp,
                lampLightAtMs = now - 5_000L,
                latestGps = null,
                nowMs = now,
            ),
        )
        assertFalse(
            hasNearbyTrafficLight(
                position = null,
                positionAtMs = 0L,
                trafficLights = emptyList(),
                trafficLightsAtMs = 0L,
                lampLight = nearLamp,
                lampLightAtMs = now - LAMP_LIGHT_FRESH_MAX_MS - 1L,
                latestGps = null,
                nowMs = now,
            ),
        )
        assertFalse(
            hasNearbyTrafficLight(
                position = null,
                positionAtMs = 0L,
                trafficLights = emptyList(),
                trafficLightsAtMs = 0L,
                lampLight = farLamp,
                lampLightAtMs = now - 1_000L,
                latestGps = null,
                nowMs = now,
            ),
        )
    }
}

package com.zouhu.speedlimit.data.map.baidu

import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.LocationSource
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaiduMappersTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `http camera speed limit never becomes the road limit`() {
        val now = 1_700_000_000_000L
        val response = BaiduResponse(
            status = 0,
            result = BaiduResult(
                routes = listOf(
                    BaiduRoute(
                        route_id = "route-1",
                        camera_list = listOf(
                            BaiduCamera(
                                type = 1,
                                position = "121.0044,30.9979",
                                linkid = 10L,
                                offset = 100,
                                speed_limit = 60,
                            ),
                            BaiduCamera(
                                type = 5,
                                position = "121.0005,31.0005",
                                linkid = 11L,
                                offset = 200,
                                speed_limit = 80,
                            ),
                        ),
                    ),
                ),
            ),
        )
        val gps = GpsSample(
            latitude = 31.0000,
            longitude = 121.0000,
            speedMps = 12.0,
            bearingDeg = 90.0,
            accuracyM = 5f,
            timestampMs = now,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            hasBearing = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(response, gps, now)

        assertEquals(null, road.speedLimit)
        assertEquals(60, road.cameraSpeedLimit)
        assertEquals(80, road.intervalSpeedLimit)
        assertEquals(CameraType.SPEED, road.cameraType)
    }

    @Test
    fun `parses nested api_cruise visual_instructions lane_info and reverses right-to-left`() {
        // Real Baidu api_cruise/v1/detection structure captured on device 2026-12-03.
        val raw = """
            {
              "status": 0,
              "message": "成功",
              "result": {
                "total": 1,
                "routes": [{
                  "route_id": "r-real",
                  "distance": 2415,
                  "steps": [{
                    "distance": 300,
                    "guidance": {
                      "visual_instructions": [{
                        "distance_to_origin": 180,
                        "linkid": 1699885295,
                        "position": "118.930230,32.126840",
                        "lane_info": [{
                          "distance_to_gdpt": 150,
                          "linkid": 1699885295,
                          "position": "118.930956,32.125646",
                          "hide_distance_to_gdpt": 0,
                          "hide_linkid": 1699885295,
                          "hide_position": "118.930230,32.126840",
                          "lanes": [
                            {"direction_highlight": [{"direction": 1, "highlight": true}, {"direction": 2, "highlight": false}]},
                            {"direction_highlight": [{"direction": 1, "highlight": true}]},
                            {"direction_highlight": [{"direction": 4, "highlight": false}]}
                          ]
                        }]
                      }]
                    }
                  }]
                }]
              }
            }
        """.trimIndent()
        val resp = json.decodeFromString(BaiduResponse.serializer(), raw)
        // WGS84 position corresponding to ~GCJ02 (32.1260, 118.9308), within 100m of lane_info.
        val gps = GpsSample(
            latitude = 32.1282,
            longitude = 118.9258,
            speedMps = 8.0,
            accuracyM = 5f,
            timestampMs = 1_700_000_000_000L,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(resp, gps, 1_700_000_000_000L)

        // Baidu right->left [{1,2}, {1}, {4}] becomes left->right [LEFT, STRAIGHT, STRAIGHT+RIGHT].
        assertEquals(3, road.lanes.size)
        assertEquals(listOf(LaneDirection.LEFT), road.lanes[0].directions.toList())
        assertEquals(listOf(LaneDirection.STRAIGHT), road.lanes[1].directions.toList())
        assertEquals(
            listOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT),
            road.lanes[2].directions.toList(),
        )
    }

    @Test
    fun `ignores faraway lane_info beyond 500m and never leaks alternative routes`() {
        val raw = """
            {
              "status": 0,
              "result": {
                "total": 2,
                "routes": [
                  {
                    "route_id": "r0-far",
                    "steps": [{
                      "guidance": {
                        "visual_instructions": [{
                          "distance_to_origin": 2164,
                          "lane_info": [{
                            "position": "118.960000,32.150000",
                            "hide_position": "118.961000,32.151000",
                            "lanes": [{"direction_highlight": [{"direction": 4, "highlight": false}]}]
                          }]
                        }]
                      }
                    }]
                  },
                  {
                    "route_id": "r1-alt-near",
                    "steps": [{
                      "guidance": {
                        "visual_instructions": [{
                          "distance_to_origin": 50,
                          "lane_info": [{
                            "position": "118.930956,32.125646",
                            "lanes": [{"direction_highlight": [{"direction": 1, "highlight": true}]}]
                          }]
                        }]
                      }
                    }]
                  }
                ]
              }
            }
        """.trimIndent()
        val resp = json.decodeFromString(BaiduResponse.serializer(), raw)
        val gps = GpsSample(
            latitude = 32.1282,
            longitude = 118.9258,
            speedMps = 8.0,
            accuracyM = 5f,
            timestampMs = 1_700_000_000_000L,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(resp, gps, 1_700_000_000_000L)

        assertTrue(road.lanes.isEmpty())
    }

    @Test
    fun `drops cameras with blank or zero coordinates`() {
        val resp = BaiduResponse(
            status = 0,
            result = BaiduResult(
                routes = listOf(
                    BaiduRoute(
                        route_id = "r-bad-cam",
                        camera_list = listOf(
                            BaiduCamera(type = 1, position = "", speed_limit = 60),
                            BaiduCamera(type = 1, position = "0,0", speed_limit = 80),
                        ),
                    ),
                ),
            ),
        )
        val gps = GpsSample(
            latitude = 32.1282,
            longitude = 118.9258,
            speedMps = 8.0,
            accuracyM = 5f,
            timestampMs = 1_700_000_000_000L,
            hasFix = true,
            hasAccuracy = true,
            hasSpeed = true,
            source = LocationSource.GPS,
        )

        val road = BaiduMappers.toRoadData(resp, gps, 1_700_000_000_000L)

        assertTrue(road.cameras.isEmpty())
        assertEquals(false, road.cameraAhead)
    }

    @Test
    fun `baidu camera code 53 maps to non-speed OTHER per carnavi 9_0_2 bytecode`() {
        val mapped = CameraType.fromBaiduCode(53)
        assertEquals(CameraType.OTHER, mapped)
        assertEquals(false, mapped.isSpeedEnforcement)
    }
}

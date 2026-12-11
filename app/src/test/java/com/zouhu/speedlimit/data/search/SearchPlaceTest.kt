package com.zouhu.speedlimit.data.search

import com.zouhu.speedlimit.ui.nav.formatPlaceSubtitle
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPlaceTest {
    private val lenientJson = Json { ignoreUnknownKeys = true }

    @Test
    fun regionDropsBlankParts() {
        assertEquals("南京市·栖霞区", SearchPlace("a", "u", 0.0, 0.0, city = "南京市", area = "栖霞区").region)
        assertEquals("南京市", SearchPlace("a", "u", 0.0, 0.0, city = "南京市").region)
        assertEquals("", SearchPlace("a", "u", 0.0, 0.0).region)
    }

    @Test
    fun distanceFormatting() {
        assertEquals("", formatDistance(-1))
        assertEquals("0m", formatDistance(0))
        assertEquals("320m", formatDistance(320))
        assertEquals("1.8km", formatDistance(1800))
        assertEquals("12.0km", formatDistance(12_000))
    }

    @Test
    fun distanceIsRoughlyRight() {
        // ~1.1 km between two points 0.01° apart in latitude.
        val d = distanceMeters(32.0, 118.0, 32.01, 118.0)
        assertTrue("expected ~1112m, got $d", d in 1_050..1_180)
        // Identical points → 0, invalid input → -1 (renders as blank).
        assertEquals(0, distanceMeters(32.0, 118.0, 32.0, 118.0))
        assertEquals(-1, distanceMeters(Double.NaN, 118.0, 32.0, 118.0))
    }

    @Test
    fun placeSurvivesJsonRoundTrip() {
        val child = SearchChildPlace(
            name = "昆山南站-南广场停车场",
            showName = "南广场停车场",
            uid = "c1",
            lat = 31.351,
            lng = 120.952,
            tag = "停车场",
        )
        val place = SearchPlace(
            name = "昆山南站",
            uid = "abc123",
            lat = 31.352,
            lng = 120.953,
            address = "创业路与黄山路交叉口",
            city = "苏州市",
            area = "昆山市",
            distanceM = 860,
            tag = "交通设施;火车站",
            naviLat = 31.350,
            naviLng = 120.951,
            children = listOf(child),
        )
        val json = Json
        val text = json.encodeToString(SearchPlace.serializer(), place)
        val back = json.decodeFromString(SearchPlace.serializer(), text)
        assertEquals(place, back)
        assertEquals("苏州市·昆山市", back.region)
        assertEquals(31.350, back.navLat, 1e-6)
        assertEquals(120.951, back.navLng, 1e-6)
        assertTrue(back.withoutChildren().children.isEmpty())
    }

    @Test
    fun legacySavedHistoryJsonDecodesCleanly() {
        val legacyJson = """{"name":"新街口","uid":"u1","lat":32.04,"lng":118.78,"address":"中山南路","city":"南京市","area":"秦淮区","distanceM":1200}"""
        val decoded = lenientJson.decodeFromString(SearchPlace.serializer(), legacyJson)
        assertEquals("新街口", decoded.name)
        assertEquals(32.04, decoded.navLat, 1e-6)
        assertEquals(118.78, decoded.navLng, 1e-6)
        assertTrue(decoded.children.isEmpty())
    }

    @Test
    fun childPlaceHandlesMissingAndExactCoordinates() {
        val parent = SearchPlace("昆山南站", "p1", 31.352, 120.953, city = "苏州市", area = "昆山市", naviLat = 31.350, naviLng = 120.951)
        val sugChild = SearchChildPlace(name = "昆山南站-北进站口", showName = "北进站口", uid = "c1")
        assertFalse(sugChild.hasLocation)
        assertEquals("北进站口", sugChild.displayLabel)
        val fallback = sugChild.toSearchPlace(parent)
        assertEquals(31.350, fallback.lat, 1e-6)
        assertEquals("c1", fallback.uid)

        val poiChild = SearchChildPlace(name = "昆山南站-P2停车场", showName = "P2停车场", uid = "c2", lat = 31.349, lng = 120.950)
        assertTrue(poiChild.hasLocation)
        val exact = poiChild.toSearchPlace(parent, distanceM = 500)
        assertEquals(31.349, exact.lat, 1e-6)
        assertEquals(500, exact.distanceM)
    }

    @Test
    fun subtitleAvoidsDuplicatingCityPrefix() {
        val p1 = SearchPlace("昆山南站", "u1", 0.0, 0.0, address = "创业路", city = "苏州市", area = "昆山市")
        assertEquals("苏州市·昆山市 · 创业路", formatPlaceSubtitle(p1))

        val p2 = SearchPlace("万象城", "u2", 0.0, 0.0, address = "苏州市昆山市前进东路88号", city = "苏州市", area = "昆山市")
        assertEquals("苏州市昆山市前进东路88号", formatPlaceSubtitle(p2))

        val p3 = SearchPlace("外滩", "u3", 0.0, 0.0, address = "外滩", city = "上海市", area = "黄浦区")
        assertEquals("上海市·黄浦区", formatPlaceSubtitle(p3))
    }
}

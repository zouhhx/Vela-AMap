package com.zouhu.speedlimit.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search ranking tests: hub/landmark priority, auxiliary demotion, and nearby category ordering. */
class SearchRankingTest {

    private fun place(
        name: String,
        distance: Int,
        uid: String = name,
        city: String = "南京",
        tag: String = "",
        address: String = "",
        naviLat: Double? = null,
        naviLng: Double? = null,
        children: List<SearchChildPlace> = emptyList(),
    ) = SearchPlace(
        name = name,
        uid = uid,
        lat = 31.35,
        lng = 120.95,
        address = address,
        city = city,
        distanceM = distance,
        tag = tag,
        naviLat = naviLat,
        naviLng = naviLng,
        children = children,
    )

    @Test
    fun `exact cross-city destination beats a nearer partial match`() {
        val primary = listOf(place("上海外滩", 8_000, city = "上海"))
        val secondary = listOf(place("上海外滩公园", 500))

        val ranked = SearchRanking.rank("上海外滩", primary, secondary)
        assertEquals("上海外滩", ranked.first().name)
    }

    @Test
    fun `category results are ordered by distance`() {
        val places = listOf(
            place("A健身房", 2_300),
            place("B健身房", 1_100),
        )
        val ranked = SearchRanking.rank("健身房", places, emptyList())
        assertEquals(listOf("B健身房", "A健身房"), ranked.map { it.name })
    }

    @Test
    fun `full-query match sorts before category match even if farther`() {
        val places = listOf(
            place("新能源服务站", 200),
            place("特来电充电站", 2_300),
        )
        val ranked = SearchRanking.rank("充电", places, emptyList())
        assertEquals("特来电充电站", ranked.first().name)
    }

    @Test
    fun `unknown distance sorts last within its tier`() {
        val places = listOf(
            place("A充电站", -1),
            place("B充电站", 3_000),
        )
        val ranked = SearchRanking.rank("充电", places, emptyList())
        assertEquals("B充电站", ranked.first().name)
    }

    @Test
    fun `local and remote duplicates collapse by uid and enrich missing metadata`() {
        val sug = listOf(
            place(
                name = "昆山南站",
                distance = 12_400,
                uid = "same",
                children = listOf(SearchChildPlace(name = "昆山南站-南广场停车场", showName = "南广场停车场", uid = "c1")),
            ),
        )
        val poi = listOf(
            place(
                name = "昆山南站",
                distance = 12_400,
                uid = "same",
                address = "创业路",
                tag = "交通设施;火车站",
                naviLat = 31.351,
                naviLng = 120.952,
                children = listOf(
                    SearchChildPlace(
                        name = "昆山南站-南广场停车场",
                        showName = "南广场停车场",
                        uid = "c1",
                        lat = 31.349,
                        lng = 120.950,
                    ),
                ),
            ),
        )
        val ranked = SearchRanking.rank("昆山南", sug, poi)
        assertEquals(1, ranked.size)
        val merged = ranked.first()
        assertEquals("创业路", merged.address)
        assertEquals("交通设施;火车站", merged.tag)
        assertEquals(31.351, merged.navLat, 1e-6)
        assertTrue(merged.children.first().hasLocation)
    }

    @Test
    fun `limit is applied after ranking`() {
        val places = (1..40).map { place("充电站$it", it * 10) }
        val ranked = SearchRanking.rank("充电", places, emptyList())
        assertEquals(SearchRanking.LIMIT, ranked.size)
        assertTrue(ranked.first().distanceM <= ranked.last().distanceM)
    }

    @Test
    fun `kunshan south abbreviation ranks main station ahead of nearer parking lots and gates`() {
        // Real-world failure case: driver searches "昆山南" and peripheral parking lots / gates
        // on the approach side are 150-300 m closer than the station center.
        val candidates = listOf(
            place("昆山南站-北广场地面停车场", 12_100, tag = "汽车服务;停车场"),
            place("昆山南站-P2地下停车场", 12_200, tag = "汽车服务;停车场"),
            place("昆山南站-西进站口", 12_250, tag = "交通设施;出入口"),
            place("昆山南站城市广场", 12_300),
            place("昆山南站", 12_400, tag = "交通设施;火车站"),
        )
        val ranked = SearchRanking.rank("昆山南", candidates, emptyList())
        assertEquals("昆山南站", ranked[0].name)
        assertEquals("昆山南站城市广场", ranked[1].name)
        // All three auxiliary parking/gate hits must sit after primary venues.
        assertTrue(ranked.drop(2).all { it.name.contains("停车场") || it.name.contains("进站口") })
    }

    @Test
    fun `explicit parking query does not demote parking lots`() {
        val candidates = listOf(
            place("昆山南站-P2地下停车场", 12_200, tag = "汽车服务;停车场"),
            place("昆山南站-北广场地面停车场", 12_100, tag = "汽车服务;停车场"),
        )
        val ranked = SearchRanking.rank("昆山南站停车场", candidates, emptyList())
        assertFalse(SearchRanking.isAuxiliarySubPlace("昆山南站-P2地下停车场", "汽车服务;停车场", "昆山南站停车场"))
        assertEquals("昆山南站-P2地下停车场", ranked.first().name)
    }

    @Test
    fun `specific landmark query preserves baidu server order within same tightness group`() {
        // Baidu puts the flagship landmark first even if a minor similarly-named venue is closer.
        val fromBaidu = listOf(
            place("南京禄口国际机场", 38_000, tag = "交通设施;飞机场"),
            place("南京禄口国际机场物流园", 36_000),
        )
        val ranked = SearchRanking.rank("南京禄口", fromBaidu, emptyList())
        assertEquals("南京禄口国际机场", ranked.first().name)
    }

    @Test
    fun `landmark ending in gate character is not falsely demoted`() {
        assertFalse(SearchRanking.isAuxiliarySubPlace("中山门", "旅游景点;文物古迹", "中山"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("天安门", "旅游景点", "天安"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("中山陵-东门", "出入口", "中山"))
    }

    @Test
    fun `city or landmark query containing gate character still demotes peripheral parking and gates (Q-30)`() {
        // Queries containing "门" as part of a city/landmark name must still demote auxiliary sub-places.
        assertTrue(SearchRanking.isAuxiliarySubPlace("厦门北站-南广场停车场", "停车场", "厦门北站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("澳门塔-地下车库", "停车场", "澳门"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("天安门广场-东入口", "出入口", "天安门"))
        // Explicit gate intent (named or numbered gates) must NOT demote.
        assertFalse(SearchRanking.isAuxiliarySubPlace("厦门北站-南门", "出入口", "厦门北站南门"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("清华大学-1号门", "出入口", "清华大学1号门"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("南京站-东1门", "出入口", "南京站东1门"))
    }

    @Test
    fun `category query detection separates generic services from specific places`() {
        assertTrue(SearchRanking.isCategoryQuery("健身房"))
        assertTrue(SearchRanking.isCategoryQuery("充电"))
        assertTrue(SearchRanking.isCategoryQuery("附近加油站"))
        assertTrue(SearchRanking.isCategoryQuery("最近的停车场"))
        assertTrue(SearchRanking.isCategoryQuery("地铁"))
        assertTrue(SearchRanking.isCategoryQuery("地铁站"))
        assertFalse(SearchRanking.isCategoryQuery("昆山南"))
        assertFalse(SearchRanking.isCategoryQuery("上海外滩"))
        assertFalse(SearchRanking.isCategoryQuery("昆山南站停车场"))
    }

    @Test
    fun `specific metro station query ranks main station ahead of bus stops and exits`() {
        val candidates = listOf(
            place("羊山公园地铁站(公交站)", 2_700, uid = "bus1", tag = "公交车站"),
            place("羊山公园地铁站(公交站)", 2_700, uid = "bus2", tag = "公交车站"),
            place("中医药大学·羊山公园地铁站1号口", 2_600, uid = "exit1", tag = "地铁站"),
            place("中医药大学·羊山公园地铁站2号口", 2_600, uid = "exit2", tag = "地铁站"),
            place("羊山公园", 2_000, tag = "公园"),
            place("中医药大学·羊山公园(地铁站)", 2_600, uid = "station", tag = "地铁站"),
        )
        val ranked = SearchRanking.rank("羊山公园地铁站", candidates, emptyList())
        val names = ranked.map { it.name }
        assertEquals("中医药大学·羊山公园(地铁站)", names.first())
        val exitIdx = names.indexOfFirst { it.contains("号口") }
        val busIdx = names.indexOfFirst { it.contains("公交站") }
        assertTrue(exitIdx in 1 until busIdx)
    }

    @Test
    fun `station exit and bus stop queries keep the requested facility eligible`() {
        assertTrue(SearchRanking.isAuxiliarySubPlace("中医药大学·羊山公园地铁站1号口", "地铁站", "羊山公园地铁站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站(公交站)", "公交车站", "羊山公园地铁站"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("中医药大学·羊山公园地铁站1号口", "地铁站", "羊山公园地铁站1号口"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站(公交站)", "公交车站", "羊山公园地铁站公交站"))
    }

    @Test
    fun `punctuation differences do not break station name matching`() {
        val candidates = listOf(
            place("中医药大学·羊山公园地铁站1号口", 2_500, uid = "exit", tag = "地铁站"),
            place("中医药大学·羊山公园(地铁站)", 2_600, uid = "station", tag = "地铁站"),
        )
        val ranked = SearchRanking.rank("中医药大学羊山公园地铁站", candidates, emptyList())
        assertEquals("中医药大学·羊山公园(地铁站)", ranked.first().name)
    }

    @Test
    fun `metro category orders stations by distance and demotes bus stops`() {
        val candidates = listOf(
            place("羊山公园地铁站(公交站)", 2_300, uid = "bus", tag = "公交车站"),
            place("马群(地铁站)", 9_200, uid = "maqun", tag = "地铁站"),
            place("中医药大学·羊山公园(地铁站)", 2_600, uid = "station", tag = "地铁站"),
        )
        val ranked = SearchRanking.rank("地铁站", candidates, emptyList())
        assertEquals(
            listOf("中医药大学·羊山公园(地铁站)", "马群(地铁站)", "羊山公园地铁站(公交站)"),
            ranked.map { it.name },
        )
    }

    @Test
    fun `bus stop and metro exit queries still demote the mismatched transit mode`() {
        val busCandidates = listOf(
            place("中医药大学·羊山公园(地铁站)", 1_200, uid = "metro", tag = "地铁站"),
            place("羊山公园(公交站)", 1_800, uid = "bus", tag = "公交车站"),
        )
        assertEquals(
            "羊山公园(公交站)",
            SearchRanking.rank("羊山公园公交站", busCandidates, emptyList()).first().name,
        )

        val exitCandidates = listOf(
            place("羊山公园地铁站(公交站)", 1_500, uid = "bus", tag = "公交车站"),
            place("中医药大学·羊山公园地铁站1号口", 1_600, uid = "exit1", tag = "地铁站"),
        )
        assertEquals(
            "中医药大学·羊山公园地铁站1号口",
            SearchRanking.rank("羊山公园地铁站1号口", exitCandidates, emptyList()).first().name,
        )
    }

    @Test
    fun `metro category demotes numbered exits including parenthesized suffixes without hurting garage chargers`() {
        assertTrue(SearchRanking.isAuxiliarySubPlace("中医药大学·羊山公园地铁站1号口(暂未开放)", "地铁站", "羊山公园地铁站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("新街口地铁站A口(南)", "地铁站", "新街口地铁站"))

        val metroCandidates = listOf(
            place("羊山公园地铁站1号口", 2_400, uid = "exit1", tag = "地铁站"),
            place("羊山公园地铁站2号口(暂未开放)", 2_450, uid = "exit2", tag = "地铁站"),
            place("中医药大学·羊山公园(地铁站)", 2_600, uid = "station", tag = "地铁站"),
            place("羊山公园地铁站(公交站)", 2_300, uid = "bus", tag = "公交车站"),
        )
        val rankedMetro = SearchRanking.rank("附近地铁站", metroCandidates, emptyList())
        assertEquals("中医药大学·羊山公园(地铁站)", rankedMetro.first().name)
        assertEquals("羊山公园地铁站(公交站)", rankedMetro.last().name)

        // Charging stations located inside parking garages must NOT be demoted during "充电" search.
        val chargerCandidates = listOf(
            place("户外快充充电站", 2_500, uid = "outdoor", tag = "充电站"),
            place("万达广场地下停车场充电站", 400, uid = "garage", tag = "汽车服务;充电站"),
        )
        assertEquals(
            "万达广场地下停车场充电站",
            SearchRanking.rank("充电", chargerCandidates, emptyList()).first().name,
        )
    }

    @Test
    fun `short generic brand names do not leapfrog upstream aliased matches in bucket 2 (CE-021)`() {
        assertFalse(SearchRanking.isSubstantialQuerySubmatch(compactName = "盒马", compactQuery = "盒马nb招商花园里"))
        assertFalse(SearchRanking.isSubstantialQuerySubmatch(compactName = "盒马nb", compactQuery = "盒马nb招商花园里"))
        assertTrue(SearchRanking.isSubstantialQuerySubmatch(compactName = "招商花园里", compactQuery = "盒马nb招商花园里"))
        assertTrue(SearchRanking.isSubstantialQuerySubmatch(compactName = "羊山公园", compactQuery = "羊山公园地铁站"))

        // Upstream returns the renamed target store first alongside faraway generic "盒马" / "盒马NB" stores.
        val upstream = listOf(
            place("超盒算NB(昆山招商花园里店)", 2_400, uid = "target"),
            place("盒马", 18_000, uid = "generic_short"),
            place("盒马NB", 15_000, uid = "generic_brand"),
        )
        val ranked = SearchRanking.rank("盒马NB招商花园里", upstream, emptyList())
        assertEquals("超盒算NB(昆山招商花园里店)", ranked.first().name)
    }
}

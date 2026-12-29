package com.zouhu.speedlimit.data.search

/**
 * Search result ranking that respects Baidu's server-side relevance/popularity order while
 * fixing two real-world driving search failure modes:
 *
 * 1. **Specific place / hub abbreviations** (e.g. "昆山南" -> "昆山南站"):
 *    Previously every `contains(query)` hit collapsed into the same tier and was sorted purely
 *    by straight-line distance, which pushed peripheral parking lots / gates ("昆山南站-北广场停车场")
 *    ahead of the main station simply because the outer lot was 200 m closer to the driver.
 *    Now specific-place queries demote auxiliary sub-facilities (parking/gates/entrances/ticket
 *    halls) whenever the user did not ask for them, favor tight prefix matches, and preserve
 *    Baidu's original rank instead of overwriting it with raw distance.
 *
 * 2. **Generic category queries** (e.g. "健身房", "充电", "加油站", "停车场"):
 *    Drivers looking for a nearby service expect distance-first ordering within each relevance
 *    tier so a 1.1 km charger or gym always beats a 2.3 km or cross-city match.
 */
object SearchRanking {
    const val LIMIT = 30

    /** Generic service/category terms where drivers expect nearest-first ordering. */
    private val CATEGORY_EXACT_TERMS = setOf(
        "充电", "充电站", "充电桩", "快充", "超充", "换电站",
        "加油", "加油站", "加气站",
        "停车", "停车场", "地下停车场", "地上停车场",
        "健身", "健身房", "游泳馆",
        "洗车", "洗车场", "汽修", "修车", "汽车维修", "4s店", "补胎",
        "超市", "便利店", "菜市场", "药店", "药房", "医院", "诊所", "急诊",
        "银行", "atm", "取款机",
        "酒店", "宾馆", "民宿", "旅馆",
        "餐厅", "饭店", "美食", "快餐", "火锅", "烧烤", "咖啡", "咖啡厅", "奶茶", "肯德基", "麦当劳", "星巴克",
        "厕所", "公厕", "公共厕所", "卫生间",
        "地铁", "地铁站", "公交站", "服务区", "收费站", "高速路口", "快递", "菜鸟驿站",
    )

    private val NEARBY_PREFIXES = listOf("附近的", "附近", "最近的", "最近", "周边", "周围")

    /** Query tokens indicating the user explicitly wants a sub-facility rather than a main hub. */
    private val AUXILIARY_INTENT_TOKENS = listOf(
        "停车", "车场", "车库", "车位",
        "入口", "出口", "出入口", "进站", "出站", "检票", "候车", "售票", "落客", "上客", "接站", "送站",
        "东门", "西门", "南门", "北门", "东南门", "东北门", "西南门", "西北门", "正门", "侧门", "大门", "后门", "小门", "校门", "门岗",
        "地铁口", "号口", "公交", "出租车", "网约车", "厕所", "卫生间", "公厕",
    )

    /** Matches numbered gate queries such as "1号门" or "东1门" without matching city/landmark names like "厦门"/"澳门". */
    private val NUMBERED_GATE_INTENT = Regex("(?:\\d+号门|[东南西北]\\d+门)")

    /** Matches numbered/lettered station exits such as "1号口", "2口", "A口", "1号出入口". */
    private val NUMBERED_EXIT_INTENT = Regex("(?:\\d+|[A-Za-z])(?:号)?(?:口|出入口)")

    /** Matches station exit suffixes such as "1号口", "2口", "A口", "1号出入口". */
    private val NUMBERED_EXIT_SUFFIX = Regex("(?:\\d+|[A-Za-z])(?:号)?(?:口|出入口)$")

    /** Name suffixes / markers typical of peripheral sub-facilities attached to a major POI. */
    private val AUXILIARY_NAME_SUFFIXES = listOf(
        "地下停车场", "地上停车场", "地面停车场", "立体停车场", "社会停车场", "内部停车场",
        "临时停车场", "公共停车场", "露天停车场", "专用停车场", "停车场", "停车楼", "停车点", "停车区", "地下车库", "地上车库",
        "出入口", "进出站口", "进站口", "出站口", "东进站口", "西进站口", "南进站口", "北进站口",
        "检票口", "售票处", "售票厅", "候车室", "候车厅", "落客区", "落客平台", "上客区", "上客点",
        "接站口", "送客通道", "出租车候车区", "出租车上客点", "网约车上客点", "网约车候车区",
        "公共厕所", "卫生间", "公厕", "洗手间",
        "公交站", "公交首末站", "地铁口",
        "入口", "出口", "东门", "西门", "南门", "北门", "东南门", "东北门", "西南门", "西北门", "正门", "侧门", "后门", "大门",
    )

    private val AUXILIARY_NAME_CONTAINS = listOf(
        "停车场", "地下车库", "停车楼", "出入口", "进站口", "出站口", "落客区", "上客点", "上客区", "售票处", "候车区", "候车厅",
        // Bus stops named after a metro/rail station, e.g. "羊山公园地铁站(公交站)", are a
        // different facility from the station the user asked for.
        "公交站", "公交车站", "公交首末站", "公交枢纽",
    )

    private val AUXILIARY_TAG_KEYWORDS = listOf("停车场", "出入口", "公厕", "卫生间", "售票处", "候车", "公交站", "公交车站", "公交")

    /** Returns true when [query] is a generic nearby-service search rather than a specific place. */
    fun isCategoryQuery(query: String): Boolean {
        val core = stripNearbyPrefix(normalize(query))
        return core.isNotEmpty() && core in CATEGORY_EXACT_TERMS
    }

    private fun stripNearbyPrefix(normalizedQuery: String): String {
        if (normalizedQuery.isEmpty()) return ""
        for (prefix in NEARBY_PREFIXES) {
            if (normalizedQuery.startsWith(prefix) && normalizedQuery.length > prefix.length) {
                return normalizedQuery.removePrefix(prefix)
            }
        }
        return normalizedQuery
    }

    /**
     * Returns true when [place] looks like an auxiliary sub-facility (parking lot, gate, entrance)
     * that should sit below the primary venue unless [query] explicitly asks for it.
     */
    fun isAuxiliarySubPlace(name: String, tag: String, query: String): Boolean {
        val q = normalize(query)
        if (q.isEmpty()) return false
        if (AUXILIARY_INTENT_TOKENS.any { q.contains(it) } ||
            NUMBERED_GATE_INTENT.containsMatchIn(q) ||
            NUMBERED_EXIT_INTENT.containsMatchIn(q)
        ) {
            return false
        }

        val n = normalize(name)
        if (n.isEmpty()) return false
        val t = normalize(tag)
        val compactName = compact(name)

        // Strip trailing parentheticals like "(东1门)" or "(暂未开放)" to inspect the core suffix too.
        val stripped = n.replace(Regex("[（(][^）)]*[）)]$"), "")
        val compactStripped = compact(stripped)

        if (AUXILIARY_NAME_SUFFIXES.any { n.endsWith(it) || stripped.endsWith(it) || compactName.endsWith(it) || compactStripped.endsWith(it) }) {
            return true
        }
        if (AUXILIARY_NAME_CONTAINS.any { n.contains(it) || compactName.contains(it) }) {
            return true
        }
        if (NUMBERED_EXIT_SUFFIX.containsMatchIn(compactName) ||
            NUMBERED_EXIT_SUFFIX.containsMatchIn(compactStripped)
        ) {
            return true
        }
        if (t.isNotEmpty() && AUXILIARY_TAG_KEYWORDS.any { t.contains(it) }) {
            return true
        }
        // Hub sub-points frequently use hyphen notation such as "昆山南站-南广场" or "禄口机场-T2航站楼".
        val dashIdx = n.indexOfAny(charArrayOf('-', '－', '—'))
        if (dashIdx > 0 && dashIdx < n.lastIndex) {
            val base = n.substring(0, dashIdx)
            if (compact(base).contains(compact(query)) && !q.contains('-')) {
                return true
            }
        }
        return false
    }

    private data class Candidate(
        val place: SearchPlace,
        val primaryRank: Int,
        val sourcePriority: Int,
    )

    /**
     * Rank merged search results.
     *
     * @param query user input string
     * @param primary primary ordered list from Baidu (e.g. Suggestion or City POI search)
     * @param secondary optional secondary list (e.g. Nearby POI supplement)
     * @param limit maximum number of returned items
     */
    fun rank(
        query: String,
        primary: List<SearchPlace>,
        secondary: List<SearchPlace>,
        limit: Int = LIMIT,
    ): List<SearchPlace> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()

        val merged = mergeCandidates(primary, secondary)
        if (merged.isEmpty()) return emptyList()

        val coreCategory = stripNearbyPrefix(q)
        val comparator = if (coreCategory.isNotEmpty() && coreCategory in CATEGORY_EXACT_TERMS) {
            // Generic category query (e.g. "健身房", "充电", "地铁站"): relevance tier first,
            // then transit mode match and hub sub-facility demotion (e.g. metro exits / station
            // parking below main stations, without demoting EV chargers inside parking garages),
            // then nearest.
            compareBy<Candidate> { categoryTier(it.place.name, coreCategory) }
                .thenBy { if (isTransitModeMismatch(it.place, coreCategory)) 1 else 0 }
                .thenBy { if (isCategorySubFacility(it.place, coreCategory)) 1 else 0 }
                .thenBy { distanceKey(it.place) }
                .thenBy { it.sourcePriority }
                .thenBy { it.primaryRank }
                .thenBy { it.place.name }
        } else {
            // Specific place / landmark / abbreviation (e.g. "昆山南", "上海外滩"):
            // respect Baidu's server order while demoting auxiliary sub-facilities and favoring
            // tight prefix matches over verbose sub-places.
            compareBy<Candidate> { specificBucket(it.place, q) }
                .thenBy { tightnessGroup(it.place.name, q) }
                .thenBy { it.sourcePriority }
                .thenBy { it.primaryRank }
                .thenBy { distanceKey(it.place) }
                .thenBy { it.place.name }
        }

        return merged
            .sortedWith(comparator)
            .take(limit)
            .map { it.place }
    }

    /**
     * Merge [primary] and [secondary] by stable POI key while enriching duplicate entries with
     * any missing address, tag, navigation guide point, distance, or child POIs from the other source.
     */
    private fun mergeCandidates(
        primary: List<SearchPlace>,
        secondary: List<SearchPlace>,
    ): List<Candidate> {
        val byKey = LinkedHashMap<String, Candidate>(primary.size + secondary.size)

        fun ingest(list: List<SearchPlace>, sourcePriority: Int) {
            list.forEachIndexed { idx, place ->
                val key = searchPlaceKey(place)
                val existing = byKey[key]
                if (existing == null) {
                    byKey[key] = Candidate(
                        place = place,
                        primaryRank = idx,
                        sourcePriority = sourcePriority,
                    )
                } else {
                    byKey[key] = existing.copy(place = enrich(existing.place, place))
                }
            }
        }

        ingest(primary, sourcePriority = 0)
        ingest(secondary, sourcePriority = 1)
        return byKey.values.toList()
    }

    private fun enrich(base: SearchPlace, extra: SearchPlace): SearchPlace = base.copy(
        address = base.address.ifBlank { extra.address },
        city = base.city.ifBlank { extra.city },
        area = base.area.ifBlank { extra.area },
        distanceM = if (base.distanceM >= 0) base.distanceM else extra.distanceM,
        tag = base.tag.ifBlank { extra.tag },
        naviLat = base.naviLat ?: extra.naviLat,
        naviLng = base.naviLng ?: extra.naviLng,
        children = mergeChildren(base.children, extra.children),
    )

    private fun mergeChildren(
        a: List<SearchChildPlace>,
        b: List<SearchChildPlace>,
    ): List<SearchChildPlace> {
        if (a.isEmpty()) return b
        if (b.isEmpty()) return a
        val byKey = LinkedHashMap<String, SearchChildPlace>(a.size + b.size)
        for (c in a) {
            byKey[c.uid.ifBlank { c.displayLabel }] = c
        }
        for (c in b) {
            val k = c.uid.ifBlank { c.displayLabel }
            val prev = byKey[k]
            if (prev == null) {
                byKey[k] = c
            } else if (!prev.hasLocation && c.hasLocation) {
                byKey[k] = prev.copy(
                    lat = c.lat,
                    lng = c.lng,
                    address = prev.address.ifBlank { c.address },
                    tag = prev.tag.ifBlank { c.tag },
                )
            }
        }
        return byKey.values.toList()
    }

    private fun categoryTier(name: String, query: String): Int {
        val n = compact(name)
        val q = compact(query)
        if (n.isEmpty()) return 3
        return when {
            n == q -> 0
            n.contains(q) -> 1
            q.length >= 2 && q.contains(n) -> 2
            else -> 3
        }
    }

    /**
     * Bucket-2 (`query.contains(name)`) guard against ultra-short generic brand names (e.g. "盒马")
     * leapfrogging upstream aliased/renamed matches when the user typed a longer specific query
     * (e.g. "盒马nb招商花园里" -> "超盒算NB(昆山招商花园里店)") (CE-021).
     */
    internal fun isSubstantialQuerySubmatch(compactName: String, compactQuery: String): Boolean =
        compactName.length >= 3 &&
            compactQuery.length >= 2 &&
            compactName.length * 2 >= compactQuery.length &&
            compactQuery.contains(compactName)

    private fun specificBucket(place: SearchPlace, query: String): Int {
        val n = compact(place.name)
        val q = compact(query)
        if (n.isEmpty()) return 4
        // Check transit-mode mismatch BEFORE `auxiliary` so queries containing intent words
        // like "公交" or "1号口" (which exempt `isAuxiliarySubPlace`) still demote the wrong
        // transit mode into bucket 5 instead of skipping straight past it.
        if (isTransitModeMismatch(place, query)) return 5
        val auxiliary = isAuxiliarySubPlace(place.name, place.tag, query)
        return when {
            !auxiliary && n == q -> 0
            !auxiliary && n.contains(q) -> 1
            !auxiliary && isSubstantialQuerySubmatch(n, q) -> 2
            !auxiliary -> 3
            else -> 4
        }
    }

    /**
     * Category-mode sub-facility demotion:
     *  - For metro hub categories ("地铁" / "地铁站"), demote numbered exits, entrances, and
     *    station parking lots below main metro stations;
     *  - For other service categories (e.g. "充电" / "洗车"), avoid demoting legitimate venues
     *    located inside parking garages (e.g. "万达广场地下停车场充电站"), and only demote
     *    bare numbered/lettered exits.
     */
    private fun isCategorySubFacility(place: SearchPlace, coreCategory: String): Boolean {
        if (coreCategory == "地铁" || coreCategory == "地铁站") {
            return isAuxiliarySubPlace(place.name, place.tag, coreCategory)
        }
        val n = normalize(place.name)
        val stripped = n.replace(Regex("[（(][^）)]*[）)]$"), "")
        return NUMBERED_EXIT_SUFFIX.containsMatchIn(compact(n)) ||
            NUMBERED_EXIT_SUFFIX.containsMatchIn(compact(stripped))
    }

    /**
     * True when the user asked for one transit mode but the candidate is a stop of another
     * mode, e.g. query "羊山公园地铁站" and candidate "羊山公园地铁站(公交站)".
     */
    private fun isTransitModeMismatch(place: SearchPlace, query: String): Boolean {
        val q = compact(query)
        val n = compact(place.name)
        val t = compact(place.tag)
        val asksMetro = q.contains("地铁")
        val asksBus = q.contains("公交")
        val looksBus = n.contains("公交站") || n.contains("公交车站") || t.contains("公交")
        val looksMetro = !looksBus && (n.contains("地铁") || t.contains("地铁"))
        return (asksMetro && !asksBus && looksBus) || (asksBus && !asksMetro && looksMetro)
    }

    /**
     * Within the same non-auxiliary bucket, favor tight prefix completions such as
     * "昆山南" -> "昆山南站" (extra length <= 2) ahead of longer derivative names like
     * "昆山南站城市广场", while keeping the server ranking authoritative inside each group.
     */
    private fun tightnessGroup(name: String, query: String): Int {
        val n = compact(name)
        val q = compact(query)
        if (n == q) return 0
        if (n.startsWith(q)) {
            val extra = n.length - q.length
            return if (extra <= 2) 0 else 1
        }
        if (n.contains(q)) return 2
        return 3
    }

    private fun distanceKey(place: SearchPlace): Int =
        if (place.distanceM >= 0) place.distanceM else Int.MAX_VALUE

    private fun normalize(s: String): String =
        s.trim().lowercase().replace(" ", "")

    /** Punctuation-insensitive form used for name matching (e.g. "羊山公园(地铁站)" == "羊山公园地铁站"). */
    private fun compact(s: String): String =
        normalize(s).replace(COMPACT_STRIP_REGEX, "")

    private val COMPACT_STRIP_REGEX = Regex("[\\s()（）\\[\\]【】·•\\-－—–_/、,，.。:：;；|]+")
}

package com.zouhu.speedlimit.data.search

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * A child POI attached to a parent hub/venue (e.g. station parking lot, gate, drop-off zone).
 *
 * `PoiSearch` (`scope = 2`, `extendChildPoi = true`) supplies exact child coordinates, whereas
 * `SuggestionSearch` only populates `uid` / `name` / `showName` / `tag` / `address` (its parser
 * omits `location`). Keeping `lat`/`lng` nullable lets the UI display chips in both modes and
 * resolve missing coordinates on tap via `searchPoiDetail`.
 */
@Serializable
data class SearchChildPlace(
    val name: String,
    val showName: String = "",
    val uid: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val tag: String = "",
    val address: String = "",
) {
    /** Short chip label preferred by Baidu (`show_name`), falling back to `name`. */
    val displayLabel: String
        get() = showName.ifBlank { name }.trim()

    val hasLocation: Boolean
        get() = lat != null &&
            lng != null &&
            lat.isFinite() &&
            lng.isFinite() &&
            (lat != 0.0 || lng != 0.0)

    fun toSearchPlace(parent: SearchPlace, distanceM: Int = parent.distanceM): SearchPlace =
        SearchPlace(
            name = name.ifBlank { displayLabel },
            uid = uid.ifBlank { parent.uid },
            lat = if (hasLocation) lat!! else parent.navLat,
            lng = if (hasLocation) lng!! else parent.navLng,
            address = address.ifBlank { parent.address },
            city = parent.city,
            area = parent.area,
            distanceM = distanceM,
            tag = tag,
        )
}

/**
 * One POI, flattened from Baidu's `PoiInfo` or `SuggestionInfo`.
 *
 * `PoiInfo` exposes `address` / `city` / `area` / `distance` / `tag` and (under `scope = 2`)
 * `poiDetailInfo.naviLocation` + `poiChildrenInfoList`. `SuggestionInfo` also carries `address`,
 * `tag`, and child POIs. All new fields have defaults so previously persisted search history
 * JSON decodes cleanly.
 */
@Serializable
data class SearchPlace(
    val name: String,
    val uid: String,
    val lat: Double,
    val lng: Double,
    val address: String = "",
    val city: String = "",
    val area: String = "",
    val distanceM: Int = -1,
    val tag: String = "",
    val naviLat: Double? = null,
    val naviLng: Double? = null,
    val children: List<SearchChildPlace> = emptyList(),
) {
    /** "南京市·栖霞区" — blank parts dropped. */
    val region: String
        get() = listOf(city, area).filter { it.isNotBlank() }.joinToString("·")

    /** Prefer Baidu's road-snapped navigation guide point when available. */
    val navLat: Double
        get() = naviLat?.takeIf { it.isFinite() && it != 0.0 } ?: lat

    val navLng: Double
        get() = naviLng?.takeIf { it.isFinite() && it != 0.0 } ?: lng

    /** Compact copy suitable for history persistence (drops transient child lists). */
    fun withoutChildren(): SearchPlace =
        if (children.isEmpty()) this else copy(children = emptyList())
}

/** Stable deduplication key across local/remote results and search history. */
fun searchPlaceKey(place: SearchPlace): String =
    place.uid.ifBlank { "${place.name}@${place.city}" }

/**
 * Recently used destinations, most recent first.
 *
 * Stores the resolved POI rather than the typed query: tapping a history row can plan the
 * route immediately, with no second search and no chance of resolving to a different place
 * than the one the user picked before.
 */
class SearchHistoryStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("velora_search", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): List<SearchPlace> = runCatching {
        json.decodeFromString<List<SearchPlace>>(prefs.getString(KEY, "[]") ?: "[]")
    }.getOrDefault(emptyList())

    fun remember(place: SearchPlace): List<SearchPlace> {
        val compact = place.withoutChildren()
        val key = searchPlaceKey(compact)
        val next = (listOf(compact) + load().filterNot { searchPlaceKey(it) == key }).take(MAX)
        persist(next)
        return next
    }

    fun remove(place: SearchPlace): List<SearchPlace> {
        val key = searchPlaceKey(place)
        val next = load().filterNot { searchPlaceKey(it) == key }
        persist(next)
        return next
    }

    fun clear(): List<SearchPlace> {
        runCatching { prefs.edit().remove(KEY).apply() }
        return emptyList()
    }

    private fun persist(list: List<SearchPlace>) {
        runCatching {
            val editor = prefs.edit()
            editor.putString(KEY, json.encodeToString(list))
            editor.apply()
        }
    }

    private companion object {
        const val KEY = "recent_places"
        const val MAX = 10
    }
}

/** Great-circle distance in metres; used when the SDK does not fill `PoiInfo.distance`. */
fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Int {
    if (!lat1.isFinite() || !lng1.isFinite() || !lat2.isFinite() || !lng2.isFinite()) return -1
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
        Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
        Math.sin(dLng / 2) * Math.sin(dLng / 2)
    return (2 * r * Math.asin(kotlin.math.sqrt(a))).toInt()
}

/** "320m" / "1.8km"; blank when unknown. */
fun formatDistance(meters: Int): String = when {
    meters < 0 -> ""
    meters < 1000 -> "${meters}m"
    else -> "%.1fkm".format(meters / 1000.0)
}

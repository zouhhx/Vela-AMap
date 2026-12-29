package com.zouhu.speedlimit.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.PoiItemV2
import com.amap.api.services.geocoder.GeocodeResult
import com.amap.api.services.geocoder.GeocodeSearch
import com.amap.api.services.geocoder.RegeocodeQuery
import com.amap.api.services.geocoder.RegeocodeResult
import com.amap.api.services.help.Inputtips
import com.amap.api.services.help.InputtipsQuery
import com.amap.api.services.help.Tip
import com.amap.api.services.poisearch.PoiResultV2
import com.amap.api.services.poisearch.PoiSearchV2
import com.amap.api.services.poisearch.SubPoiItemV2
import com.amap.api.services.poisearch.VisualSearchResult
import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.nav.AmapNavSource
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.search.SearchChildPlace
import com.zouhu.speedlimit.data.search.SearchHistoryStore
import com.zouhu.speedlimit.data.search.SearchPlace
import com.zouhu.speedlimit.data.search.SearchRanking
import com.zouhu.speedlimit.data.search.distanceMeters
import com.zouhu.speedlimit.data.search.formatDistance
import com.zouhu.speedlimit.data.search.searchPlaceKey
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.ui.CruiseUiState
import com.zouhu.speedlimit.ui.component.SlmBackButton
import com.zouhu.speedlimit.ui.screen.MapLayer
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicBoolean

private enum class SearchPhase { IDLE, SEARCHING, EMPTY, QUOTA_OR_KEY_ERROR }
internal enum class PlanPhase { IDLE, NO_POSITION, PLANNING, FAILED }

internal enum class SuggestOutcomeAction {
    PUBLISH_RESULTS,
    FALLBACK_POI_V2,
    FINISH_EMPTY_NO_FALLBACK,
    QUOTA_OR_KEY_ERROR,
}

/** AMap Search SDK v9.x error codes indicating invalid key or daily/monthly quota exhaustion. */
internal fun isAmapQuotaOrKeyError(rCode: Int): Boolean =
    rCode == 10001 || rCode == 10003 || rCode == 10004 || rCode == 10009 || rCode == 10044

/**
 * Pure policy for Inputtips suggest outcomes that protects AMap's 5,000/month search quota:
 *  - Timeout NEVER triggers a fallback PoiSearchV2 call;
 *  - Late valid Inputtips results arriving after timeout are still published instead of wasted;
 *  - Non-OK SDK error codes NEVER trigger a fallback PoiSearchV2 call;
 *  - Fallback to PoiSearchV2 happens ONLY when Inputtips returns `1000` with genuinely 0 results
 *    before timing out.
 */
internal fun resolveSuggestOutcome(
    timedOut: Boolean,
    rCode: Int?,
    resultCount: Int,
): SuggestOutcomeAction {
    if (timedOut) {
        return if (rCode == AMAP_SEARCH_OK && resultCount > 0) {
            SuggestOutcomeAction.PUBLISH_RESULTS
        } else {
            SuggestOutcomeAction.FINISH_EMPTY_NO_FALLBACK
        }
    }
    val code = rCode ?: return SuggestOutcomeAction.FINISH_EMPTY_NO_FALLBACK
    if (isAmapQuotaOrKeyError(code)) return SuggestOutcomeAction.QUOTA_OR_KEY_ERROR
    if (code != AMAP_SEARCH_OK) return SuggestOutcomeAction.FINISH_EMPTY_NO_FALLBACK
    return if (resultCount > 0) {
        SuggestOutcomeAction.PUBLISH_RESULTS
    } else {
        SuggestOutcomeAction.FALLBACK_POI_V2
    }
}

internal enum class PreviewRevealState {
    /** Route planning or initial map-tile settle in progress behind the neutral placeholder. */
    LOADING,
    /** Route and initial viewport tiles are ready; preview map and route tabs are revealed. */
    READY,
    /** Route planning failed or no position available; keep neutral placeholder with error banner. */
    ERROR,
}

internal fun resolvePreviewRevealState(
    planPhase: PlanPhase,
    hasRoute: Boolean,
    previewMapReady: Boolean,
): PreviewRevealState = when {
    planPhase == PlanPhase.FAILED || planPhase == PlanPhase.NO_POSITION -> PreviewRevealState.ERROR
    planPhase == PlanPhase.PLANNING || !hasRoute || !previewMapReady -> PreviewRevealState.LOADING
    else -> PreviewRevealState.READY
}

/**
 * Determines whether the preview loading/error veil must remain mounted.
 * Once [revealState] reaches [PreviewRevealState.READY] and [coverAlpha] has faded out,
 * the veil MUST unmount so preview map gestures and route-tab clicks are never intercepted.
 */
internal fun shouldShowPreviewCover(
    revealState: PreviewRevealState,
    coverAlpha: Float,
): Boolean = revealState != PreviewRevealState.READY || coverAlpha > 0.001f

/** Returns formatted toll label (e.g. "¥95") only when toll > 0; empty for toll-free routes. */
internal fun formatRouteTabToll(tollCostYuan: Int): String =
    if (tollCostYuan > 0) "¥$tollCostYuan" else ""

/**
 * Card width (dp) when 3+ alternative routes are returned: fits 2 full cards comfortably per
 * screen without ellipsizing long ETA/distance text, with a subtle peek of card #3 on the right.
 */
internal fun resolveScrollableRouteCardWidthDp(availableWidthDp: Float): Float =
    ((availableWidthDp - 16f) * 0.475f).coerceAtLeast(144f)

private sealed interface SearchBanner {
    data object None : SearchBanner
    data class Error(val message: String) : SearchBanner
    data class Progress(val message: String) : SearchBanner
    data class Info(val message: String) : SearchBanner
}

private val SearchJson = Json { ignoreUnknownKeys = true }

/**
 * `SearchPlace` is not `Parcelable`, so it is serialized to JSON for `rememberSaveable`.
 * This preserves all fields (including `tag`, `naviLat`/`naviLng`, and `children`) across
 * process/state restoration without fragile positional lists.
 */
private val SearchPlaceSaver: Saver<SearchPlace?, String> = Saver(
    save = { place -> place?.let { SearchJson.encodeToString(it) } ?: "" },
    restore = { raw ->
        if (raw.isBlank()) null
        else runCatching { SearchJson.decodeFromString<SearchPlace>(raw) }.getOrNull()
    },
)

/** One page is 20 POIs; ShowFields(CHILDREN | NAVI) returns entrance coords & child POIs. */
private const val POI_PAGE_SIZE = 20
/**
 * 50 km distance-sorted search bound for category queries (AMap SearchBound max standard circle).
 * Combined with `setDistanceSort(true)`, urban queries still surface the nearest stations first
 * while highway/suburban drivers searching "服务区"/"收费站"/"换电站"/"地铁站" beyond 5 km are
 * never locked out with 0 results — still a single PoiSearchV2 request (zero extra quota).
 */
internal const val NEARBY_CATEGORY_RADIUS_M = 50_000
private const val MAX_CHILDREN_CHIPS = 4
/** Longer debounce + min length protects AMap personal search quota (5,000/month). */
private const val SUGGEST_DEBOUNCE_MS = 450L
private const val SUGGEST_MIN_CHARS = 2
private const val SEARCH_TIMEOUT_MS = 2_500L
private const val CHILD_DETAIL_TIMEOUT_MS = 1_800L
private const val AMAP_SEARCH_OK = 1000

/** Phase 1: search -> pick POI (or sub-POI) -> multi-route preview on our map -> start navigation. */
@Composable
fun NavSearchScreen(
    source: AmapNavSource,
    cruise: CruiseUiState,
    onStartNav: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val inputFocusRequester = remember { FocusRequester() }

    // Saveable so a font-scale / locale change (now declared in configChanges, so the
    // Activity is no longer recreated) does not discard what the user typed or picked.
    var query by rememberSaveable { mutableStateOf("") }
    // Keep resolved city outside Compose state keys so late reverseGeoCode completion never
    // triggers a redundant re-search flicker while the user is reading results.
    val cityRef = remember { arrayOf("") }
    var results by remember { mutableStateOf<List<SearchPlace>>(emptyList()) }
    var searchPhase by remember { mutableStateOf(SearchPhase.IDLE) }
    var planPhase by remember { mutableStateOf(PlanPhase.IDLE) }
    var selected by rememberSaveable(stateSaver = SearchPlaceSaver) {
        mutableStateOf<SearchPlace?>(null)
    }
    // Parent hub holding sibling child POIs so the route-preview screen can switch between
    // the main entrance and parking lots / gates without leaving preview.
    var selectedAnchor by rememberSaveable(stateSaver = SearchPlaceSaver) {
        mutableStateOf<SearchPlace?>(null)
    }
    var searchSeq by remember { mutableStateOf(0) }
    var detailSeq by remember { mutableStateOf(0) }
    var previewSessionKey by remember { mutableIntStateOf(0) }
    var previewMapReady by remember { mutableStateOf(false) }
    var pendingFocus by remember { mutableStateOf(true) }
    val disposed = remember { AtomicBoolean(false) }

    val history = remember { SearchHistoryStore(context) }
    val searchHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val detailHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var recent by remember { mutableStateOf(history.load()) }
    val resultsListState = rememberLazyListState()

    val navState by source.state.collectAsStateWithLifecycle()
    val navMapOverlay by source.mapOverlay.collectAsStateWithLifecycle()
    val tabs by source.routeTabs.collectAsStateWithLifecycle()
    val selectedTab by source.selectedRouteIndex.collectAsStateWithLifecycle()
    val navStatus by source.status.collectAsStateWithLifecycle()
    val progress = remember { Animatable(1f) }

    val geocode = remember(context) { runCatching { GeocodeSearch(context.applicationContext) }.getOrNull() }

    fun returnToList(focusInput: Boolean = false) {
        detailSeq += 1
        detailHandler.removeCallbacksAndMessages(null)
        source.clearPreviewRoute()
        selected = null
        selectedAnchor = null
        planPhase = PlanPhase.IDLE
        previewMapReady = false
        if (focusInput) {
            pendingFocus = true
        }
    }

    BackHandler {
        if (selected != null) {
            returnToList(focusInput = false)
        } else {
            onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            NavTrace.log("MAP", "search preview dispose")
            disposed.set(true)
            searchSeq += 1
            detailSeq += 1
            searchHandler.removeCallbacksAndMessages(null)
            detailHandler.removeCallbacksAndMessages(null)
        }
    }

    fun currentCenterGcj02(): LatLonPoint? {
        if (!cruise.hasPosition) return null
        val (gLat, gLng) = CoordUtil.wgs84ToGcj02(cruise.latitude, cruise.longitude)
        if (!gLat.isFinite() || !gLng.isFinite()) return null
        return LatLonPoint(gLat, gLng)
    }

    fun mapChildren(raw: List<SubPoiItemV2>?): List<SearchChildPlace> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.mapNotNull { c ->
            val name = c.title.orEmpty().trim()
            if (name.isEmpty()) return@mapNotNull null
            val loc = c.latLonPoint
            SearchChildPlace(
                name = name,
                showName = name,
                uid = c.poiId.orEmpty(),
                lat = loc?.latitude,
                lng = loc?.longitude,
                tag = c.subTypeDes.orEmpty(),
                address = c.snippet.orEmpty(),
            )
        }.distinctBy { it.uid.ifBlank { it.displayLabel } }.take(MAX_CHILDREN_CHIPS)
    }

    fun toPlace(p: PoiItemV2, center: LatLonPoint?): SearchPlace? {
        val loc = p.latLonPoint ?: return null
        val naviLoc = p.poiNavi?.enter
        val distance = center?.let {
            distanceMeters(it.latitude, it.longitude, loc.latitude, loc.longitude)
        } ?: -1
        return SearchPlace(
            name = p.title.orEmpty(),
            uid = p.poiId.orEmpty(),
            lat = loc.latitude,
            lng = loc.longitude,
            address = p.snippet.orEmpty(),
            city = p.cityName.orEmpty(),
            area = p.adName.orEmpty(),
            distanceM = distance,
            tag = p.typeDes.orEmpty(),
            naviLat = naviLoc?.latitude,
            naviLng = naviLoc?.longitude,
            children = mapChildren(p.subPois),
        )
    }

    fun toPlace(item: Tip, center: LatLonPoint?): SearchPlace? {
        val point = item.point ?: return null
        val name = item.name.orEmpty().trim()
        if (name.isEmpty()) return null
        return SearchPlace(
            name = name,
            uid = item.poiID.orEmpty(),
            lat = point.latitude,
            lng = point.longitude,
            address = item.address.orEmpty(),
            city = "",
            area = item.district.orEmpty(),
            distanceM = center?.let {
                distanceMeters(it.latitude, it.longitude, point.latitude, point.longitude)
            } ?: -1,
            tag = "",
            children = emptyList(),
        )
    }

    fun publish(seq: Int, places: List<SearchPlace>, quotaError: Boolean = false) {
        if (disposed.get() || seq != searchSeq) return
        results = places
        // Reset scroll anchor to item 0 so prepended closer matches are never hidden above the
        // viewport by LazyColumn's stable-key anchor preservation (CE-020).
        resultsListState.requestScrollToItem(0)
        searchPhase = when {
            quotaError -> SearchPhase.QUOTA_OR_KEY_ERROR
            places.isEmpty() -> SearchPhase.EMPTY
            else -> SearchPhase.IDLE
        }
    }

    fun runPoiV2(q: String, inCity: String, center: LatLonPoint?, nearby: Boolean, seq: Int) {
        if (disposed.get() || seq != searchSeq) return
        val poiQuery = PoiSearchV2.Query(q, "", inCity).apply {
            pageNum = 1
            pageSize = POI_PAGE_SIZE
            cityLimit = false
            showFields = PoiSearchV2.ShowFields(
                PoiSearchV2.ShowFields.CHILDREN or PoiSearchV2.ShowFields.NAVI,
            )
            if (center != null) location = center
            if (nearby) setDistanceSort(true)
        }
        val searcher = runCatching { PoiSearchV2(context.applicationContext, poiQuery) }.getOrNull()
        if (searcher == null) {
            publish(seq, emptyList())
            return
        }
        if (nearby && center != null) {
            searcher.bound = PoiSearchV2.SearchBound(center, NEARBY_CATEGORY_RADIUS_M, true)
        }
        var timedOut = false
        var completed = false
        val timeoutTask = Runnable {
            if (disposed.get() || completed || seq != searchSeq) return@Runnable
            timedOut = true
            publish(seq, emptyList())
        }
        searcher.setOnPoiSearchListener(object : PoiSearchV2.OnPoiSearchListener {
            override fun onPoiSearched(result: PoiResultV2?, rCode: Int) {
                searchHandler.removeCallbacks(timeoutTask)
                if (disposed.get() || completed || seq != searchSeq) return
                completed = true
                val places = if (rCode == AMAP_SEARCH_OK) {
                    result?.pois.orEmpty().mapNotNull { toPlace(it, center) }
                } else {
                    emptyList()
                }
                NavTrace.log("SEARCH", "amap poiV2 q=$q nearby=$nearby code=$rCode n=${places.size} late=$timedOut")
                val quotaErr = isAmapQuotaOrKeyError(rCode)
                if (!timedOut || places.isNotEmpty() || quotaErr) {
                    publish(seq, SearchRanking.rank(q, places, emptyList()), quotaError = quotaErr)
                }
            }

            override fun onPoiItemSearched(item: PoiItemV2?, rCode: Int) = Unit
            override fun onVisualSearched(result: VisualSearchResult?, rCode: Int) = Unit
        })
        runCatching { searcher.searchPOIAsyn() }.onFailure {
            searchHandler.removeCallbacks(timeoutTask)
            completed = true
            publish(seq, emptyList())
        }
        if (!completed) {
            searchHandler.postDelayed(timeoutTask, SEARCH_TIMEOUT_MS)
        }
    }

    /** Single lightweight Inputtips request while typing to conserve AMap's 5,000/month search quota. */
    fun runSuggest(q: String, center: LatLonPoint?, inCity: String, seq: Int) {
        if (disposed.get() || seq != searchSeq) return
        // Category queries (e.g. "地铁站", "充电") need distance-bounded nearby recall while
        // typing: AMap Inputtips ignores location bias for category keywords and returns an
        // arbitrary city-wide subset. A single nearby PoiSearchV2 call replaces Inputtips
        // (not added on top), so the per-debounce quota consumption is unchanged.
        if (center != null && SearchRanking.isCategoryQuery(q)) {
            runPoiV2(q, inCity, center, nearby = true, seq = seq)
            return
        }
        val tipQuery = InputtipsQuery(q, inCity).apply {
            cityLimit = false
            if (center != null) location = center
        }
        val tips = Inputtips(context.applicationContext, tipQuery)
        var timedOut = false
        var completed = false
        val timeoutTask = Runnable {
            if (disposed.get() || completed || seq != searchSeq) return@Runnable
            timedOut = true
            NavTrace.log("SEARCH", "amap inputtips timeout q=$q (no poiV2 fallback)")
            publish(seq, emptyList())
        }
        tips.setInputtipsListener { list, rCode ->
            searchHandler.removeCallbacks(timeoutTask)
            if (disposed.get() || completed || seq != searchSeq) return@setInputtipsListener
            completed = true
            val places = if (rCode == AMAP_SEARCH_OK) {
                list.orEmpty().mapNotNull { toPlace(it, center) }
            } else {
                emptyList()
            }
            val ranked = SearchRanking.rank(q, places, emptyList())
            val action = resolveSuggestOutcome(
                timedOut = timedOut,
                rCode = rCode,
                resultCount = ranked.size,
            )
            NavTrace.log("SEARCH", "amap inputtips q=$q city=$inCity code=$rCode out=${ranked.size} action=$action")
            when (action) {
                SuggestOutcomeAction.PUBLISH_RESULTS -> publish(seq, ranked)
                SuggestOutcomeAction.FALLBACK_POI_V2 ->
                    runPoiV2(q, inCity, center, nearby = SearchRanking.isCategoryQuery(q), seq = seq)
                SuggestOutcomeAction.QUOTA_OR_KEY_ERROR ->
                    publish(seq, emptyList(), quotaError = true)
                SuggestOutcomeAction.FINISH_EMPTY_NO_FALLBACK ->
                    if (!timedOut) publish(seq, emptyList())
            }
        }
        runCatching { tips.requestInputtipsAsyn() }.onFailure {
            searchHandler.removeCallbacks(timeoutTask)
            completed = true
            publish(seq, emptyList())
        }
        if (!completed) {
            searchHandler.postDelayed(timeoutTask, SEARCH_TIMEOUT_MS)
        }
    }

    /** Explicit IME Search submits PoiSearchV2 with sub-POIs & navigation entrance points. */
    fun runFullSearch(q: String, center: LatLonPoint?, inCity: String, seq: Int) {
        val isCategory = SearchRanking.isCategoryQuery(q)
        runPoiV2(q, inCity, center, nearby = isCategory && center != null, seq = seq)
    }

    fun startRoutePlan(place: SearchPlace) {
        recent = history.remember(place)
        planPhase = PlanPhase.PLANNING
        previewSessionKey += 1
        previewMapReady = false
        NavTrace.log("MAP", "search preview open uid=${place.uid} naviLoc=${place.naviLat != null}")
        source.plan(
            start = NavPoint(cruise.latitude, cruise.longitude),
            end = NavPoint(place.navLat, place.navLng),
            endUid = place.uid,
            endName = place.name,
        ) { ok ->
            if (!disposed.get()) {
                planPhase = if (ok) PlanPhase.IDLE else PlanPhase.FAILED
            }
        }
    }

    fun pick(place: SearchPlace, anchor: SearchPlace? = null) {
        keyboardController?.hide()
        focusManager.clearFocus()
        if (!cruise.hasPosition) {
            planPhase = PlanPhase.NO_POSITION
            return
        }
        detailSeq += 1
        detailHandler.removeCallbacksAndMessages(null)
        selected = place
        selectedAnchor = anchor ?: place.takeIf { it.children.isNotEmpty() }
        startRoutePlan(place)
    }

    fun pickChild(parent: SearchPlace, child: SearchChildPlace) {
        keyboardController?.hide()
        focusManager.clearFocus()
        if (!cruise.hasPosition) {
            planPhase = PlanPhase.NO_POSITION
            return
        }
        val center = currentCenterGcj02()
        if (child.hasLocation) {
            val dist = center?.let {
                distanceMeters(it.latitude, it.longitude, child.lat!!, child.lng!!)
            } ?: parent.distanceM
            pick(child.toSearchPlace(parent, dist), anchor = parent)
            return
        }
        val fallbackPlace = child.toSearchPlace(parent, parent.distanceM)
        if (child.uid.isBlank()) {
            pick(fallbackPlace, anchor = parent)
            return
        }

        val dSeq = detailSeq + 1
        detailSeq = dSeq
        detailHandler.removeCallbacksAndMessages(null)
        selected = fallbackPlace
        selectedAnchor = parent
        planPhase = PlanPhase.PLANNING
        previewSessionKey += 1
        previewMapReady = false

        var resolved = false
        fun finishChild(target: SearchPlace) {
            if (disposed.get() || resolved || dSeq != detailSeq) return
            resolved = true
            detailHandler.removeCallbacksAndMessages(null)
            selected = target
            startRoutePlan(target)
        }

        val searcher = runCatching { PoiSearchV2(context.applicationContext, null) }.getOrNull()
        if (searcher == null) {
            finishChild(fallbackPlace)
            return
        }
        searcher.setOnPoiSearchListener(object : PoiSearchV2.OnPoiSearchListener {
            override fun onPoiSearched(result: PoiResultV2?, rCode: Int) = Unit
            override fun onVisualSearched(result: VisualSearchResult?, rCode: Int) = Unit

            override fun onPoiItemSearched(item: PoiItemV2?, rCode: Int) {
                if (disposed.get() || dSeq != detailSeq) return
                val loc = if (rCode == AMAP_SEARCH_OK) item?.latLonPoint else null
                val navi = item?.poiNavi?.enter
                val resolvedPlace = if (loc != null) {
                    val dist = center?.let {
                        distanceMeters(it.latitude, it.longitude, loc.latitude, loc.longitude)
                    } ?: parent.distanceM
                    fallbackPlace.copy(
                        name = item?.title.orEmpty().ifBlank { fallbackPlace.name },
                        lat = loc.latitude,
                        lng = loc.longitude,
                        address = item?.snippet.orEmpty().ifBlank { fallbackPlace.address },
                        tag = item?.typeDes.orEmpty().ifBlank { fallbackPlace.tag },
                        distanceM = dist,
                        naviLat = navi?.latitude,
                        naviLng = navi?.longitude,
                    )
                } else {
                    fallbackPlace
                }
                finishChild(resolvedPlace)
            }
        })
        runCatching { searcher.searchPOIIdAsyn(child.uid) }.onFailure { finishChild(fallbackPlace) }
        detailHandler.postDelayed({ finishChild(fallbackPlace) }, CHILD_DETAIL_TIMEOUT_MS)
    }

    fun submitSearch() {
        keyboardController?.hide()
        focusManager.clearFocus()
        val q = query.trim()
        if (q.isBlank()) return
        detailSeq += 1
        detailHandler.removeCallbacksAndMessages(null)
        selected = null
        selectedAnchor = null
        planPhase = PlanPhase.IDLE
        val seq = searchSeq + 1
        searchSeq = seq
        searchHandler.removeCallbacksAndMessages(null)
        searchPhase = SearchPhase.SEARCHING
        runFullSearch(q, currentCenterGcj02(), cityRef[0], seq)
    }

    LaunchedEffect(pendingFocus, selected) {
        if (pendingFocus && selected == null) {
            delay(80)
            if (!disposed.get() && selected == null) {
                runCatching { inputFocusRequester.requestFocus() }
                keyboardController?.show()
            }
            pendingFocus = false
        }
    }

    LaunchedEffect(cruise.hasPosition) {
        if (!cruise.hasPosition) return@LaunchedEffect
        if (planPhase == PlanPhase.NO_POSITION) planPhase = PlanPhase.IDLE
        if (cityRef[0].isNotBlank()) return@LaunchedEffect
        val geo = geocode ?: return@LaunchedEffect
        geo.setOnGeocodeSearchListener(object : GeocodeSearch.OnGeocodeSearchListener {
            override fun onGeocodeSearched(result: GeocodeResult?, rCode: Int) = Unit

            override fun onRegeocodeSearched(result: RegeocodeResult?, rCode: Int) {
                if (disposed.get() || rCode != AMAP_SEARCH_OK) return
                val addr = result?.regeocodeAddress
                val resolved = addr?.city.orEmpty().ifBlank { addr?.province.orEmpty() }
                if (resolved.isNotBlank()) cityRef[0] = resolved
            }
        })
        val center = currentCenterGcj02() ?: return@LaunchedEffect
        runCatching { geo.getFromLocationAsyn(RegeocodeQuery(center, 200f, GeocodeSearch.AMAP)) }
    }

    LaunchedEffect(query) {
        if (selected != null) return@LaunchedEffect
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchSeq += 1
            searchHandler.removeCallbacksAndMessages(null)
            results = emptyList()
            resultsListState.requestScrollToItem(0)
            searchPhase = SearchPhase.IDLE
            return@LaunchedEffect
        }
        val seq = searchSeq + 1
        searchSeq = seq
        searchHandler.removeCallbacksAndMessages(null)
        if (trimmed.length < SUGGEST_MIN_CHARS) {
            searchPhase = SearchPhase.IDLE
            return@LaunchedEffect
        }
        delay(SUGGEST_DEBOUNCE_MS)
        if (disposed.get() || seq != searchSeq) return@LaunchedEffect
        searchPhase = SearchPhase.SEARCHING
        runSuggest(trimmed, currentCenterGcj02(), cityRef[0], seq)
    }

    val navFailureHint = remember(navStatus) {
        when {
            navStatus.startsWith("导航启动失败") -> "导航启动失败，请重试"
            navStatus.startsWith("导航初始化失败") -> "导航服务初始化失败，请稍后重试"
            navStatus.startsWith("导航授权失败") -> "导航授权失败，请检查高德 Key 配置"
            navStatus == "导航组件不可用" -> "导航服务暂不可用，请稍后重试"
            else -> ""
        }
    }
    val previewRevealState = resolvePreviewRevealState(
        planPhase = planPhase,
        hasRoute = navState.route.isNotEmpty(),
        previewMapReady = previewMapReady,
    )
    val banner: SearchBanner = when {
        planPhase == PlanPhase.FAILED -> SearchBanner.Error("算路失败，请重试")
        planPhase == PlanPhase.NO_POSITION -> SearchBanner.Error("等待定位后再规划路线")
        navFailureHint.isNotBlank() -> SearchBanner.Error(navFailureHint)
        selected != null && previewRevealState == PreviewRevealState.LOADING ->
            SearchBanner.Progress("规划路线中…")
        planPhase == PlanPhase.PLANNING -> SearchBanner.Progress("规划路线中…")
        searchPhase == SearchPhase.SEARCHING && results.isEmpty() -> SearchBanner.Progress("搜索中…")
        searchPhase == SearchPhase.QUOTA_OR_KEY_ERROR && selected == null ->
            SearchBanner.Error("搜索配额已达上限或 Key 异常，可在设置中填入自有高德 Key")
        searchPhase == SearchPhase.EMPTY && selected == null -> SearchBanner.Info("无结果，换个关键词")
        !cruise.hasPosition && selected == null && query.isBlank() ->
            SearchBanner.Info("未定位：仍可搜索全国目的地，规划路线需等待定位")
        else -> SearchBanner.None
    }

    val liveCenter = remember(cruise.hasPosition, cruise.latitude, cruise.longitude) {
        if (!cruise.hasPosition) null
        else currentCenterGcj02()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.xs),
    ) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                fadeIn(enterFade) togetherWith fadeOut(exitFade)
            },
            label = "searchTopBar",
        ) { pickedHeader ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (pickedHeader == null) {
                    SlmBackButton(onClick = onBack)
                    SearchInputField(
                        value = query,
                        onValueChange = {
                            query = it
                            selected = null
                            selectedAnchor = null
                            planPhase = PlanPhase.IDLE
                        },
                        onClear = {
                            query = ""
                            selected = null
                            selectedAnchor = null
                            planPhase = PlanPhase.IDLE
                            searchPhase = SearchPhase.IDLE
                        },
                        onSearch = { submitSearch() },
                        focusRequester = inputFocusRequester,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    SlmBackButton(
                        onClick = { returnToList(focusInput = false) },
                        contentDescription = "返回搜索结果",
                    )
                    SelectedDestinationHeader(
                        place = pickedHeader,
                        onClick = {
                            if (query.isBlank()) query = pickedHeader.name
                            returnToList(focusInput = true)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        when (banner) {
            SearchBanner.None -> Unit
            is SearchBanner.Error -> Text(
                text = banner.message,
                color = colors.amber,
                style = SlmTypography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
            is SearchBanner.Progress -> Text(
                text = banner.message,
                color = colors.muted,
                style = SlmTypography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
            is SearchBanner.Info -> Text(
                text = banner.message,
                color = colors.muted,
                style = SlmTypography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }

        AnimatedContent(
            targetState = selected != null,
            transitionSpec = {
                val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                fadeIn(enterFade) togetherWith fadeOut(exitFade)
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "searchListOrPreview",
        ) { inPreview ->
            if (!inPreview) {
                if (query.isBlank() && recent.isNotEmpty()) {
                    LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp)) {
                        item(key = "recent_header") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("最近搜索", color = colors.muted, style = SlmTypography.bodySmall)
                                Text(
                                    text = "清空",
                                    color = colors.muted,
                                    style = SlmTypography.bodySmall,
                                    modifier = Modifier
                                        .clip(SlmShapes.sm)
                                        .slmPressable(
                                            onClickLabel = "清空最近搜索",
                                            onClick = { recent = history.clear() },
                                        )
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                        items(recent, key = { "r:" + searchPlaceKey(it) }) { savedPlace ->
                            val liveDistance = liveCenter?.let {
                                distanceMeters(it.latitude, it.longitude, savedPlace.navLat, savedPlace.navLng)
                            } ?: savedPlace.distanceM
                            PlaceRow(
                                place = savedPlace.copy(distanceM = liveDistance),
                                modifier = Modifier.animateItem(),
                                onClick = { pick(savedPlace) },
                                onChildClick = null,
                                onRemove = { recent = history.remove(savedPlace) },
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = colors.hairline)
                        }
                    }
                } else {
                    LazyColumn(
                        state = resultsListState,
                        modifier = Modifier.fillMaxSize().padding(top = 10.dp),
                    ) {
                        items(results, key = { "s:" + searchPlaceKey(it) }) { place ->
                            PlaceRow(
                                place = place,
                                modifier = Modifier.animateItem(),
                                onClick = { pick(place) },
                                onChildClick = { child -> pickChild(place, child) },
                                onRemove = null,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = colors.hairline)
                        }
                    }
                }
            } else {
                val activePlace = selected
                val anchorHub = selectedAnchor
                val coverAlphaState = animateFloatAsState(
                    targetValue = if (previewRevealState == PreviewRevealState.READY) 0f else 1f,
                    animationSpec = SlmMotion.motionOrSnap(
                        reducedMotion,
                        if (previewRevealState == PreviewRevealState.READY) {
                            SlmMotion.FadeOutSpec
                        } else {
                            SlmMotion.FadeInSpec
                        },
                    ),
                    label = "previewCoverAlpha",
                )
                val previewRevealStateRef = rememberUpdatedState(previewRevealState)
                val showPreviewCover by remember {
                    derivedStateOf {
                        shouldShowPreviewCover(
                            revealState = previewRevealStateRef.value,
                            coverAlpha = coverAlphaState.value,
                        )
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    if (anchorHub != null && anchorHub.children.isNotEmpty() && activePlace != null) {
                        PreviewChildChipBar(
                            anchor = anchorHub,
                            active = activePlace,
                            onSelectMain = { pick(anchorHub, anchor = anchorHub) },
                            onSelectChild = { child -> pickChild(anchorHub, child) },
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                    ) {
                        Column(Modifier.fillMaxSize()) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(SlmShapes.lg)
                                    .border(0.5.dp, colors.hairline, SlmShapes.lg),
                            ) {
                                MapLayer(
                                    ak = cruise.mapAk,
                                    latitude = cruise.latitude,
                                    longitude = cruise.longitude,
                                    hasPosition = cruise.hasPosition,
                                    showStatic = true,
                                    loadStatic = true,
                                    homeScale = 1f,
                                    progress = progress,
                                    route = navState.route,
                                    fitRoute = navState.route.isNotEmpty() && planPhase != PlanPhase.PLANNING,
                                    preview = true,
                                    previewSessionKey = previewSessionKey,
                                    onPreviewReady = { previewMapReady = true },
                                    navMapOverlay = navMapOverlay,
                                    mapStyle = cruise.mapStyle,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (tabs.isNotEmpty()) {
                                val tabsInteractive = previewRevealState == PreviewRevealState.READY
                                if (tabs.size <= 2) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        tabs.forEachIndexed { index, tab ->
                                            RouteTabCard(
                                                tab = tab,
                                                selected = index == selectedTab,
                                                enabled = tabsInteractive,
                                                onClick = { source.selectRoute(index) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                } else {
                                    BoxWithConstraints(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp),
                                    ) {
                                        val cardWidth = resolveScrollableRouteCardWidthDp(maxWidth.value).dp
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            tabs.forEachIndexed { index, tab ->
                                                RouteTabCard(
                                                    tab = tab,
                                                    selected = index == selectedTab,
                                                    enabled = tabsInteractive,
                                                    onClick = { source.selectRoute(index) },
                                                    modifier = Modifier.width(cardWidth),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (showPreviewCover) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = coverAlphaState.value }
                                    .clip(SlmShapes.lg)
                                    .background(colors.mapBg)
                                    .border(0.5.dp, colors.hairline, SlmShapes.lg)
                                    .pointerInput(Unit) {},
                            )
                        }
                    }
                    val routeReady = previewRevealState == PreviewRevealState.READY
                    val ctaBg by animateColorAsState(
                        targetValue = if (routeReady) colors.accent else colors.accent.copy(alpha = 0.38f),
                        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
                        label = "startNavCtaBg",
                    )
                    val ctaLabel = when {
                        routeReady -> "开始导航"
                        planPhase == PlanPhase.FAILED -> "算路失败"
                        planPhase == PlanPhase.NO_POSITION -> "等待定位…"
                        else -> "规划路线中…"
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp)
                            .height(48.dp)
                            .clip(SlmShapes.pill)
                            .background(ctaBg)
                            .slmPressable(
                                enabled = routeReady,
                                onClickLabel = "开始导航",
                                onClick = onStartNav,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = ctaLabel,
                            color = Color.White.copy(alpha = if (routeReady) 1f else 0.85f),
                            style = SlmTypography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteTabCard(
    tab: AmapNavSource.RouteTab,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val cardBg by animateColorAsState(
        targetValue = if (selected) colors.accentDim else colors.surface,
        animationSpec = colorSpec,
        label = "routeTabBg",
    )
    val cardBorder by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "routeTabBorder",
    )
    val tollText = formatRouteTabToll(tab.tollCostYuan)

    Column(
        modifier
            .clip(SlmShapes.md)
            .background(cardBg)
            .border(
                width = if (selected) 1.dp else 0.5.dp,
                color = cardBorder,
                shape = SlmShapes.md,
            )
            .slmPressable(
                enabled = enabled,
                onClickLabel = "选择${tab.label}路线",
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tab.label,
                color = if (selected) colors.accent else colors.muted,
                style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (tollText.isNotEmpty()) {
                Text(
                    text = tollText,
                    color = colors.muted,
                    style = SlmTypeTokens.tabular.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Text(
            text = formatNavEtaDuration(tab.timeSec),
            color = colors.text,
            style = SlmTypeTokens.tabular.copy(
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${formatNavEtaDistance(tab.lengthM)} · ${tab.lights}灯",
            color = colors.muted,
            style = SlmTypeTokens.tabular.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchInputField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) colors.accent else colors.hairlineStrong,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "searchInputBorder",
    )

    Row(
        modifier = modifier
            .height(SlmSpace.touchMin)
            .clip(SlmShapes.md)
            .background(colors.surface)
            .border(if (focused) 1.dp else 0.5.dp, borderColor, SlmShapes.md)
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spacer(
            modifier = Modifier
                .size(16.dp)
                .drawWithCache {
                    val r = size.minDimension * 0.34f
                    val cx = size.width * 0.44f
                    val cy = size.height * 0.44f
                    val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    val start = Offset(cx + r * 0.72f, cy + r * 0.72f)
                    val end = Offset(size.width * 0.88f, size.height * 0.88f)
                    onDrawBehind {
                        drawCircle(colors.muted, radius = r, center = Offset(cx, cy), style = stroke)
                        drawLine(colors.muted, start = start, end = end, strokeWidth = stroke.width, cap = StrokeCap.Round)
                    }
                },
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "搜索目的地（全国）",
                    color = colors.muted,
                    style = SlmTypography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = SlmTypography.bodyLarge.copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "清除搜索内容" }
                    .slmPressable(
                        onClickLabel = "清除",
                        onClick = onClear,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(colors.surface3),
                    contentAlignment = Alignment.Center,
                ) {
                    CloseGlyph(color = colors.muted, sizeDp = 8.dp)
                }
            }
        }
    }
}

/**
 * Compact destination summary header shown in route-preview state.
 * Tapping returns to the editable search bar while keeping the previous query ready.
 */
@Composable
private fun SelectedDestinationHeader(
    place: SearchPlace,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val subtitle = formatPlaceSubtitle(place)
    Row(
        modifier = modifier
            .height(SlmSpace.touchMin)
            .clip(SlmShapes.md)
            .background(colors.surface)
            .border(0.5.dp, colors.hairlineStrong, SlmShapes.md)
            .slmPressable(
                pressedScale = 0.985f,
                pressedAlpha = 0.84f,
                role = Role.Button,
                onClickLabel = "修改目的地",
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = place.name,
                color = colors.text,
                style = SlmTypography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = colors.muted,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "修改",
            color = colors.accent,
            style = SlmTypography.labelLarge,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Horizontal sub-POI chip bar inside route preview, allowing one-tap switching between the
 * main venue and its entrances / parking lots (matching the route-tab active token style).
 */
@Composable
private fun PreviewChildChipBar(
    anchor: SearchPlace,
    active: SearchPlace,
    onSelectMain: () -> Unit,
    onSelectChild: (SearchChildPlace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val activeKey = searchPlaceKey(active)
    val mainSelected = activeKey == searchPlaceKey(anchor)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SubPoiChip(
            label = anchor.name,
            selected = mainSelected,
            colorSpec = colorSpec,
            onClick = onSelectMain,
        )
        anchor.children.forEach { child ->
            val childSelected = (child.uid.isNotBlank() && child.uid == active.uid) ||
                (!mainSelected && active.name == child.name)
            SubPoiChip(
                label = child.displayLabel,
                selected = childSelected,
                colorSpec = colorSpec,
                onClick = { onSelectChild(child) },
            )
        }
    }
}

@Composable
private fun SubPoiChip(
    label: String,
    selected: Boolean,
    colorSpec: androidx.compose.animation.core.FiniteAnimationSpec<Color>,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accentDim else colors.surface,
        animationSpec = colorSpec,
        label = "subPoiChipBg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "subPoiChipBorder",
    )
    Box(
        modifier = Modifier
            .clip(SlmShapes.sm)
            .background(bg)
            .border(if (selected) 1.dp else 0.5.dp, border, SlmShapes.sm)
            .slmPressable(
                pressedScale = 0.96f,
                pressedAlpha = 0.80f,
                onClickLabel = "选择$label",
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) colors.accent else colors.text,
            style = SlmTypography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 148.dp),
        )
    }
}

/**
 * One search result or history row:
 * - Main row: POI name + right-aligned tabular distance (+ optional single-item delete for history)
 * - Subtitle: compact region + street address
 * - Optional child POI chips (parking lots, entrances, drop-off zones) for major venues
 */
@Composable
private fun PlaceRow(
    place: SearchPlace,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onChildClick: ((SearchChildPlace) -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val colors = LocalSlmColors.current
    val distText = formatDistance(place.distanceM)
    val subtitle = formatPlaceSubtitle(place)

    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = SlmSpace.rowV, horizontal = 2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(SlmShapes.sm)
                    .slmPressable(
                        pressedScale = 0.99f,
                        pressedAlpha = 0.78f,
                        haptic = false,
                        role = null,
                        onClick = onClick,
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = place.name,
                        color = colors.text,
                        style = SlmTypography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (distText.isNotBlank()) {
                        Text(
                            text = distText,
                            color = colors.muted,
                            style = SlmTypeTokens.tabular.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = colors.muted,
                        style = SlmTypography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            if (onRemove != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = "删除历史记录" }
                        .slmPressable(
                            pressedScale = 0.92f,
                            pressedAlpha = 0.75f,
                            onClickLabel = "删除${place.name}",
                            onClick = onRemove,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    CloseGlyph(color = colors.dim, sizeDp = 9.dp)
                }
            }
        }

        if (onChildClick != null && place.children.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                place.children.forEach { child ->
                    Box(
                        modifier = Modifier
                            .clip(SlmShapes.sm)
                            .background(colors.surface2)
                            .border(0.5.dp, colors.hairline, SlmShapes.sm)
                            .slmPressable(
                                pressedScale = 0.96f,
                                pressedAlpha = 0.80f,
                                onClickLabel = "导航到${child.displayLabel}",
                                onClick = { onChildClick(child) },
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = child.displayLabel,
                            color = colors.text,
                            style = SlmTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 148.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloseGlyph(
    color: Color,
    sizeDp: androidx.compose.ui.unit.Dp,
) {
    Spacer(
        modifier = Modifier
            .size(sizeDp)
            .drawWithCache {
                val sw = 1.6.dp.toPx()
                onDrawBehind {
                    drawLine(
                        color = color,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                        strokeWidth = sw,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = color,
                        start = Offset(size.width, 0f),
                        end = Offset(0f, size.height),
                        strokeWidth = sw,
                        cap = StrokeCap.Round,
                    )
                }
            },
    )
}

/** Combine region ("南京市·栖霞区") and street address without duplicating identical tokens. */
internal fun formatPlaceSubtitle(place: SearchPlace): String {
    val region = place.region
    val addr = place.address.trim()
    val useAddr = addr.isNotBlank() && addr != place.name && addr != region
    return when {
        region.isNotBlank() && useAddr -> {
            val cityPrefix = place.city.isNotBlank() && addr.startsWith(place.city)
            if (cityPrefix) addr else "$region · $addr"
        }
        useAddr -> addr
        else -> region
    }
}

package com.zouhu.speedlimit.data.map.amap

import android.content.Context
import com.amap.api.maps.AMap
import com.amap.api.maps.model.CustomMapStyleOptions
import java.util.concurrent.ConcurrentHashMap

/**
 * Runtime-switchable AMap base-map style catalog for Velora AMap.
 *
 * Bundles two offline GeoHUB custom styles exported for Android SDK 11.3.100+
 * (both browse and navi variants) alongside AMap's built-in driving and standard styles,
 * paired automatically with Velora's light/dark theme.
 */
object AmapMapStyle {
    const val STYLE_VELORA = "velora"
    const val STYLE_NAVI = "navi"
    const val STYLE_STANDARD = "standard"

    data class Option(
        val id: String,
        val label: String,
        val menuLabel: String = label,
    )

    val OPTIONS: List<Option> = listOf(
        Option(STYLE_VELORA, label = "极简", menuLabel = "极简自定义"),
        Option(STYLE_STANDARD, label = "标准", menuLabel = "高德标准"),
        Option(STYLE_NAVI, label = "导航", menuLabel = "高德导航"),
    )

    val VALID_STYLES: Set<String> = OPTIONS.mapTo(mutableSetOf()) { it.id }

    internal data class ResolvedStyle(
        val mapType: Int,
        val customAssetDir: String?,
        val customMapType: Int,
        val signature: String,
    ) {
        /**
         * The underlying native mapType `(mode, time)` that AMap's GL engine actually runs on
         * after this style is applied: custom styles always drive `AMapCustomStyleManager.i()`
         * to `customMapType` (`MAP_TYPE_NORMAL` or `MAP_TYPE_NAVI`, both `time = 0`), while
         * built-in styles drive `mapType` directly.
         */
        val effectiveEngineMapType: Int
            get() = if (customAssetDir != null) customMapType else mapType
    }

    /**
     * AMap SDK 11.3.100 (`AMapDelegateImp.a(int)` + `AMapCustomStyleManager.i()` + native C++
     * `nativeSetMapModeAndStyle`) asynchronously reloads the built-in style whenever the engine
     * changes `(mode, time)` — e.g. exiting night navigation (`MAP_TYPE_NAVI_NIGHT` [mode=2,time=1])
     * back to `极简自定义` (`MAP_TYPE_NORMAL` [mode=0,time=0]). Applying `setCustomStyleData` in the
     * same frame gets clobbered back to AMap's standard map by that native reload (confirmed on
     * device).
     *
     * Therefore cross-mode transitions into a custom style MUST run in two phases:
     * 1) [prepareModeSwitch]: disable custom style + switch `mapType` and let the GL engine settle
     *    behind a frozen-frame cover (zero visible standard-map flash);
     * 2) [applyCustomStyleOnly]: apply the offline custom style bytes without touching `mapType`.
     */
    internal fun needsTwoPhaseStyleSwitch(
        previous: ResolvedStyle?,
        next: ResolvedStyle,
    ): Boolean = previous != null &&
        next.customAssetDir != null &&
        previous.effectiveEngineMapType != next.customMapType

    private data class CachedAssets(
        val styleData: ByteArray,
        val styleExtraData: ByteArray?,
    )

    private val assetCache = ConcurrentHashMap<String, CachedAssets>()

    fun normalize(raw: String?): String = when (raw) {
        STYLE_VELORA, STYLE_NAVI, STYLE_STANDARD -> raw
        else -> STYLE_VELORA
    }

    internal fun resolve(
        styleId: String,
        darkMap: Boolean,
        navActive: Boolean,
    ): ResolvedStyle {
        val normalized = normalize(styleId)
        return when (normalized) {
            STYLE_VELORA -> {
                // Night navigation switches directly to AMap's built-in low-glare MAP_TYPE_NAVI_NIGHT
                // (avoids daytime-lit white 3D buildings and harsh white roads over pure black in
                // custom mode=0), while daytime browse <-> nav stays unified on MAP_TYPE_NORMAL
                // with `velora_light` (zero mode switch and zero standard-map flash).
                if (navActive && darkMap) {
                    ResolvedStyle(
                        mapType = AMap.MAP_TYPE_NAVI_NIGHT,
                        customAssetDir = null,
                        customMapType = AMap.MAP_TYPE_NAVI_NIGHT,
                        signature = "$normalized:${AMap.MAP_TYPE_NAVI_NIGHT}",
                    )
                } else {
                    val baseType = if (darkMap) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                    val assetDir = if (darkMap) "map_styles/velora_dark" else "map_styles/velora_light"
                    ResolvedStyle(
                        mapType = baseType,
                        customAssetDir = assetDir,
                        customMapType = AMap.MAP_TYPE_NORMAL,
                        signature = "$normalized:${AMap.MAP_TYPE_NORMAL}:$assetDir",
                    )
                }
            }
            STYLE_NAVI -> {
                val baseType = if (darkMap) AMap.MAP_TYPE_NAVI_NIGHT else AMap.MAP_TYPE_NAVI
                ResolvedStyle(
                    mapType = baseType,
                    customAssetDir = null,
                    customMapType = baseType,
                    signature = "$normalized:$baseType",
                )
            }
            else -> {
                val baseType = when {
                    navActive && darkMap -> AMap.MAP_TYPE_NAVI_NIGHT
                    navActive -> AMap.MAP_TYPE_NAVI
                    darkMap -> AMap.MAP_TYPE_NIGHT
                    else -> AMap.MAP_TYPE_NORMAL
                }
                ResolvedStyle(
                    mapType = baseType,
                    customAssetDir = null,
                    customMapType = baseType,
                    signature = "$normalized:$baseType",
                )
            }
        }
    }

    /**
     * Phase 1 of a cross-mode custom style transition: disables the previous custom style and
     * switches the native engine to [resolved.customMapType] so the GL thread finishes the
     * built-in mode switch cleanly before [applyCustomStyleOnly] runs.
     */
    internal fun prepareModeSwitch(
        aMap: AMap,
        resolved: ResolvedStyle,
    ): Boolean = runCatching {
        aMap.setCustomMapStyle(CustomMapStyleOptions().setEnable(false))
        aMap.mapType = resolved.customMapType
        aMap.runOnDrawFrame()
    }.isSuccess

    /**
     * Phase 2 of a cross-mode custom style transition: applies the offline custom style bytes
     * without re-writing `aMap.mapType` (which would otherwise invoke `AMapCustomStyleManager.d()`
     * and trigger another same-frame native mode switch).
     */
    internal fun applyCustomStyleOnly(
        context: Context,
        aMap: AMap,
        resolved: ResolvedStyle,
    ): String? {
        val dir = resolved.customAssetDir ?: return null
        val cached = loadAssets(context, dir) ?: return null
        val ok = runCatching {
            val opts = CustomMapStyleOptions()
                .setEnable(true)
                .setMapType(resolved.customMapType)
                .setStyleData(cached.styleData)
            cached.styleExtraData?.let { opts.setStyleExtraData(it) }
            aMap.setCustomMapStyle(opts)
            aMap.runOnDrawFrame()
        }.isSuccess
        return if (ok) resolved.signature else null
    }

    /**
     * Applies [styleId] to [aMap] synchronously using cached offline bytes (zero network).
     * Returns the applied signature string on success so callers can guard redundant JNI writes.
     */
    fun apply(
        context: Context,
        aMap: AMap,
        styleId: String,
        darkMap: Boolean,
        navActive: Boolean,
    ): String? {
        val resolved = resolve(styleId, darkMap, navActive)
        val ok = runCatching {
            val dir = resolved.customAssetDir
            val cached = if (dir != null) loadAssets(context, dir) else null
            if (cached != null) {
                // Do NOT call `aMap.mapType = resolved.customMapType` here: `AMapDelegateImp.a(int)`
                // queues an async GL runnable (`m0$j`) that runs BEFORE `renderAMap()`, whereas
                // `AMapCustomStyleManager.i()` runs AFTER `renderAMap()` and already switches
                // `setNativeMapModeAndStyle(mode, 0)` + `setCustomStyleData` atomically in one call.
                val opts = CustomMapStyleOptions()
                    .setEnable(true)
                    .setMapType(resolved.customMapType)
                    .setStyleData(cached.styleData)
                cached.styleExtraData?.let { opts.setStyleExtraData(it) }
                aMap.setCustomMapStyle(opts)
                aMap.runOnDrawFrame()
            } else {
                aMap.mapType = resolved.mapType
                aMap.setCustomMapStyle(CustomMapStyleOptions().setEnable(false))
                aMap.runOnDrawFrame()
            }
        }.isSuccess
        return if (ok) resolved.signature else null
    }

    private fun loadAssets(context: Context, dir: String): CachedAssets? {
        assetCache[dir]?.let { return it }
        val assets = context.applicationContext.assets
        val styleBytes = runCatching {
            assets.open("$dir/style.data").use { it.readBytes() }
        }.getOrNull() ?: return null
        val extraBytes = runCatching {
            assets.open("$dir/style_extra.data").use { it.readBytes() }
        }.getOrNull()
        return CachedAssets(styleBytes, extraBytes).also { assetCache[dir] = it }
    }
}

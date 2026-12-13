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
    )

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
                val baseType = when {
                    navActive && darkMap -> AMap.MAP_TYPE_NAVI_NIGHT
                    navActive -> AMap.MAP_TYPE_NAVI
                    darkMap -> AMap.MAP_TYPE_NIGHT
                    else -> AMap.MAP_TYPE_NORMAL
                }
                val assetDir = when {
                    darkMap && navActive -> "map_styles/velora_dark_navi"
                    darkMap -> "map_styles/velora_dark"
                    navActive -> "map_styles/velora_light_navi"
                    else -> "map_styles/velora_light"
                }
                val customType = if (navActive) AMap.MAP_TYPE_NAVI else AMap.MAP_TYPE_NORMAL
                ResolvedStyle(
                    mapType = baseType,
                    customAssetDir = assetDir,
                    customMapType = customType,
                    signature = "$normalized:$baseType:$assetDir",
                )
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
            aMap.mapType = resolved.mapType
            val dir = resolved.customAssetDir
            val cached = if (dir != null) loadAssets(context, dir) else null
            if (cached != null) {
                val opts = CustomMapStyleOptions()
                    .setEnable(true)
                    .setMapType(resolved.customMapType)
                    .setStyleData(cached.styleData)
                cached.styleExtraData?.let { opts.setStyleExtraData(it) }
                aMap.setCustomMapStyle(opts)
            } else {
                aMap.setCustomMapStyle(CustomMapStyleOptions().setEnable(false))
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

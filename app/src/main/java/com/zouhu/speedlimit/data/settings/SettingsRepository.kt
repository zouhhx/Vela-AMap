package com.zouhu.speedlimit.data.settings

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.data.nav.NavCameraConfig
import com.zouhu.speedlimit.data.tts.VoiceConfig
import com.zouhu.speedlimit.ui.theme.ThemePolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import java.io.File

// Remove the old vendor credential before exposing any settings to consumers.
internal class GatewaySettingsMigration : DataMigration<Preferences> {
    private val legacyKey = stringPreferencesKey("ak")
    private val mode = stringPreferencesKey("mode")
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        currentData.contains(legacyKey) || currentData[mode] == "baidu" || currentData[mode] == "simulation"

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        remove(legacyKey)
        if (this[mode] == "baidu") this[mode] = "remote"
        if (this[mode] == "simulation") this[mode] = "direct"
    }
    override suspend fun cleanUp() = Unit
}

data class AppSettings(
    val thresholdPct: Int = 10,
    val keepScreenOn: Boolean = true,
    val ttsEnabled: Boolean = true,
    /** Navigation voice source: "compact" (NavVoiceText) | "baidu_native" (SDK callback). */
    val navVoiceSource: String = VoiceConfig.SOURCE_COMPACT,
    /** Baidu native voice verbosity: "detailed" | "concise" | "warning" | "mute". */
    val baiduVoiceMode: String = VoiceConfig.BAIDU_MODE_DETAILED,
    /** MiMo-V2.5-TTS preset Voice ID (`audio.voice`). */
    val mimoVoice: String = VoiceConfig.MIMO_VOICE_DEFAULT,
    val providerMode: String = "direct",
    val gatewayUrl: String = "",
    val gatewayToken: String = "",
    /** Baidu server AK: Horizon WebSocket, HTTP cruise and lamp. */
    val directAk: String = "",
    /** Optional server SK; current Baidu endpoints authenticate with AK only. */
    val serverSk: String = "",
    /** MiMo TTS bearer key. */
    val mimoKey: String = "",
    /** Android map/navi/search AK. Applied on the next app start. */
    val mapAk: String = "",
    val debugLog: Boolean = false,
    /** Real-time traffic overlay on the expanded browse map; off by default. */
    val mapTrafficEnabled: Boolean = false,
    /** Navigation camera height preset: "auto" | "high" | "standard" | "close". */
    val navCameraHeight: String = NavCameraConfig.MODE_AUTO,
    /**
     * Global appearance mode: "system" | "light" | "dark".
     *
     * Replaces the old map-only day/night toggle; legacy "day"/"night" values in
     * DataStore are automatically normalized on read.
     */
    val appearanceMode: String = ThemePolicy.MODE_SYSTEM,
    /** Runtime-switchable AMap base-map style: "velora" | "navi" | "standard". */
    val mapStyle: String = AmapMapStyle.STYLE_VELORA,
) {
    override fun toString(): String = "AppSettings(providerMode=$providerMode, credentials=redacted)"
}

class SettingsRepository(context: Context) {
    private val ds = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        migrations = listOf(GatewaySettingsMigration()),
    ) {
        context.preferencesDataStoreFile("slm_settings")
    }
    // Legacy no-backup DataStore. It is only a one-time migration source now;
    // new secrets live in SecretStore (EncryptedSharedPreferences).
    private val auth = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) {
        File(context.noBackupFilesDir, "gateway_auth.preferences_pb")
    }
    private val secrets = SecretStore.get(context)

    private object Keys {
        val THRESHOLD = intPreferencesKey("threshold")
        val KEEP_ON = booleanPreferencesKey("keep_on")
        val TTS = booleanPreferencesKey("tts")
        val NAV_VOICE_SOURCE = stringPreferencesKey("nav_voice_source")
        val BAIDU_VOICE_MODE = stringPreferencesKey("baidu_voice_mode")
        val MIMO_VOICE = stringPreferencesKey("mimo_voice")
        val MODE = stringPreferencesKey("mode")
        val URL = stringPreferencesKey("gateway_url")
        val TOKEN = stringPreferencesKey("gateway_token")
        val LEGACY_DIRECT_AK = stringPreferencesKey("direct_ak")
        val LOG = booleanPreferencesKey("log")
        val MAP_TRAFFIC = booleanPreferencesKey("map_traffic")
        val NAV_CAMERA_HEIGHT = stringPreferencesKey("nav_camera_height")
        val DAY_NIGHT = stringPreferencesKey("map_day_night")
        val APPEARANCE = stringPreferencesKey("appearance_mode")
        val MAP_STYLE = stringPreferencesKey("map_style")
    }

    @Volatile
    var latest: AppSettings = AppSettings()
        private set

    val settings: Flow<AppSettings> = combine(ds.data, auth.data, secrets.state) { p, credentials, secret ->
        val legacyAk = credentials[Keys.LEGACY_DIRECT_AK]
        AppSettings(
            thresholdPct = p[Keys.THRESHOLD] ?: 10,
            keepScreenOn = p[Keys.KEEP_ON] ?: true,
            ttsEnabled = p[Keys.TTS] ?: true,
            navVoiceSource = VoiceConfig.normalizeSource(p[Keys.NAV_VOICE_SOURCE]),
            baiduVoiceMode = VoiceConfig.normalizeBaiduMode(p[Keys.BAIDU_VOICE_MODE]),
            mimoVoice = VoiceConfig.normalizeMimoVoice(p[Keys.MIMO_VOICE]),
            providerMode = if (p[Keys.MODE] == "remote") "remote" else "direct",
            gatewayUrl = p[Keys.URL] ?: "",
            gatewayToken = credentials[Keys.TOKEN] ?: "",
            // A saved encrypted value wins; otherwise keep an old install's AK for
            // migration, then fall back to the build-time default.
            directAk = secret.serverAk.ifBlank {
                legacyAk ?: com.zouhu.speedlimit.BuildConfig.HORIZON_AK
            },
            serverSk = secret.serverSk.ifBlank { com.zouhu.speedlimit.BuildConfig.HORIZON_SK },
            mimoKey = secret.mimoKey.ifBlank { com.zouhu.speedlimit.BuildConfig.MIMO_API_KEY },
            mapAk = secret.mapAk.ifBlank { com.zouhu.speedlimit.BuildConfig.AMAP_API_KEY },
            debugLog = p[Keys.LOG] ?: false,
            mapTrafficEnabled = p[Keys.MAP_TRAFFIC] ?: false,
            navCameraHeight = NavCameraConfig.normalize(p[Keys.NAV_CAMERA_HEIGHT]),
            appearanceMode = ThemePolicy.normalize(p[Keys.APPEARANCE] ?: p[Keys.DAY_NIGHT]),
            mapStyle = AmapMapStyle.normalize(p[Keys.MAP_STYLE]),
        )
    }.onEach { latest = it }

    suspend fun setThreshold(v: Int) { ds.edit { it[Keys.THRESHOLD] = v } }
    suspend fun setKeepScreenOn(v: Boolean) { ds.edit { it[Keys.KEEP_ON] = v } }
    suspend fun setTtsEnabled(v: Boolean) { ds.edit { it[Keys.TTS] = v } }
    suspend fun setNavVoiceSource(v: String) {
        val normalized = VoiceConfig.normalizeSource(v)
        require(normalized in VoiceConfig.VALID_SOURCES)
        ds.edit { it[Keys.NAV_VOICE_SOURCE] = normalized }
    }
    suspend fun setBaiduVoiceMode(v: String) {
        val normalized = VoiceConfig.normalizeBaiduMode(v)
        require(normalized in VoiceConfig.VALID_BAIDU_MODES)
        ds.edit { it[Keys.BAIDU_VOICE_MODE] = normalized }
    }
    suspend fun setMimoVoice(v: String) {
        val normalized = VoiceConfig.normalizeMimoVoice(v)
        require(normalized in VoiceConfig.VALID_MIMO_VOICES)
        ds.edit { it[Keys.MIMO_VOICE] = normalized }
    }
    suspend fun setProviderMode(v: String) {
        require(v == "remote" || v == "direct")
        ds.edit { it[Keys.MODE] = v }
    }
    suspend fun setGatewayUrl(v: String) { ds.edit { it[Keys.URL] = v } }
    suspend fun setGatewayToken(v: String) { auth.edit { it[Keys.TOKEN] = v } }

    suspend fun setDirectAk(v: String) {
        secrets.update { it.copy(serverAk = v.trim()) }
        auth.edit { it.remove(Keys.LEGACY_DIRECT_AK) }
    }

    suspend fun setServerSk(v: String) {
        secrets.update { it.copy(serverSk = v.trim()) }
    }

    suspend fun setMimoKey(v: String) {
        secrets.update { it.copy(mimoKey = v.trim()) }
    }

    suspend fun setMapAk(v: String) {
        secrets.update { it.copy(mapAk = v.trim()) }
    }

    /** Q-25: drop the saved server AK so the build's HORIZON_AK becomes effective. */
    suspend fun resetDirectAk() {
        secrets.update { it.copy(serverAk = "") }
        auth.edit { it.remove(Keys.LEGACY_DIRECT_AK) }
    }

    suspend fun resetServerSk() {
        secrets.update { it.copy(serverSk = "") }
    }

    suspend fun resetMimoKey() {
        secrets.update { it.copy(mimoKey = "") }
    }

    suspend fun resetMapAk() {
        secrets.update { it.copy(mapAk = "") }
    }

    /**
     * One-time migration from the old plaintext no-backup DataStore. Called by
     * AppGraph before it starts collecting settings; the flow keeps a fallback so
     * existing installs are not briefly left without a key.
     */
    suspend fun migrateLegacySecrets() {
        runCatching {
            val legacy = auth.data.first()
            val oldAk = legacy[Keys.LEGACY_DIRECT_AK]
            if (!oldAk.isNullOrBlank() && secrets.current().serverAk.isBlank()) {
                secrets.update { it.copy(serverAk = oldAk) }
            }
            auth.edit {
                it.remove(Keys.LEGACY_DIRECT_AK)
                it.remove(Keys.TOKEN)
            }
        }
    }

    /** Synchronous reads for SDK initialization and TTS, never logged. */
    fun currentMimoKey(): String = secrets.current().mimoKey.ifBlank {
        com.zouhu.speedlimit.BuildConfig.MIMO_API_KEY
    }

    fun currentMimoVoice(): String = VoiceConfig.normalizeMimoVoice(latest.mimoVoice)

    fun currentMapAk(): String = secrets.current().mapAk.ifBlank {
        com.zouhu.speedlimit.BuildConfig.AMAP_API_KEY
    }

    suspend fun setDebugLog(v: Boolean) { ds.edit { it[Keys.LOG] = v } }
    suspend fun setMapTrafficEnabled(v: Boolean) { ds.edit { it[Keys.MAP_TRAFFIC] = v } }
    suspend fun setNavCameraHeight(v: String) {
        val normalized = NavCameraConfig.normalize(v)
        require(normalized in NavCameraConfig.VALID_MODES)
        ds.edit { it[Keys.NAV_CAMERA_HEIGHT] = normalized }
    }
    suspend fun setAppearanceMode(v: String) {
        val normalized = ThemePolicy.normalize(v)
        require(normalized in ThemePolicy.VALID_MODES)
        ds.edit {
            it[Keys.APPEARANCE] = normalized
            it.remove(Keys.DAY_NIGHT)
        }
    }
    suspend fun setMapStyle(v: String) {
        val normalized = AmapMapStyle.normalize(v)
        require(normalized in AmapMapStyle.VALID_STYLES)
        ds.edit { it[Keys.MAP_STYLE] = normalized }
    }
}

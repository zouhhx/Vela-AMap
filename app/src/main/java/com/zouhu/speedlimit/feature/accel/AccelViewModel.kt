package com.zouhu.speedlimit.feature.accel

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zouhu.speedlimit.BuildConfig
import com.zouhu.speedlimit.data.location.LocationQuality
import com.zouhu.speedlimit.data.location.LocationRepository
import com.zouhu.speedlimit.di.AppGraph
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.LocationSource
import com.zouhu.speedlimit.feature.accel.core.AccelSpeedFilter
import com.zouhu.speedlimit.feature.accel.core.GnssFix
import com.zouhu.speedlimit.feature.accel.core.PerformanceCalculator
import com.zouhu.speedlimit.feature.accel.core.SegmentResult
import com.zouhu.speedlimit.feature.accel.core.TestMode
import com.zouhu.speedlimit.feature.accel.core.TestRecord
import com.zouhu.speedlimit.feature.accel.core.TestStore
import com.zouhu.speedlimit.feature.accel.core.ZeroHundredSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class AccelAction {
    NONE,
    CANCEL,
    RETRY,
}

data class AccelResultUi(
    val durationText: String,
    val zeroTo60Text: String,
    val zeroTo100Text: String,
    val bestText: String,
    val valid: Boolean,
    val qualityText: String,
    val reason: String?,
    val isNewBest: Boolean,
)

data class AccelHistoryItem(
    val id: Long,
    val durationText: String,
    val startedAtMs: Long,
    val valid: Boolean,
    val qualityText: String,
    val gpsRateText: String,
    val reason: String?,
    val totalGText: String,
    val assistEnabled: Boolean,
    val assistValidated: Boolean,
    val isBest: Boolean,
)

data class AccelSegmentItem(
    val rangeLabel: String,
    val durationText: String,
    val avgGText: String,
    val valid: Boolean,
)

data class AccelHistoryDetail(
    val id: Long,
    val zeroTo60Text: String,
    val totalGText: String,
    val assistText: String,
    val segments: List<AccelSegmentItem>,
)

/**
 * Pure formatting helpers for persisted zero-to-100 runs so JVM unit tests can verify best-run
 * selection, duration precision, signal quality labels, and 0-60 / 10 km/h segment derivation
 * without Android SQLite.
 */
internal object AccelHistoryFormatter {
    fun formatDuration(ms: Long, rateHz: Double): String {
        if (ms <= 0L) return "—"
        val seconds = ms / 1000.0
        return if (rateHz >= 5.0) {
            String.format(Locale.US, "%.2f", seconds)
        } else {
            String.format(Locale.US, "%.1f", seconds)
        }
    }

    fun formatDurationWithUnit(ms: Long, rateHz: Double): String {
        val core = formatDuration(ms, rateHz)
        return if (core == "—") core else "$core s"
    }

    fun qualityLabel(quality: String?): String = when (quality) {
        TestRecord.QUALITY_GOOD -> "正常"
        TestRecord.QUALITY_FAIR -> "一般"
        TestRecord.QUALITY_POOR -> "低置信"
        TestRecord.QUALITY_INTERRUPTED -> "信号中断"
        TestRecord.QUALITY_ABORTED -> "已取消"
        else -> "数据不足"
    }

    fun shortInvalidBadge(rawReason: String?): String {
        val text = rawReason?.trim().orEmpty()
        return when {
            text.isEmpty() -> "无效"
            text.contains("中断") || text.contains("超时") && text.contains("确认") -> "信号中断"
            text.contains("定位") -> "定位异常"
            text.contains("减速") -> "中途减速"
            text.contains("超时") -> "已超时"
            text.contains("跳变") || text.contains("回落") -> "数据异常"
            text.contains("取消") || text.contains("后台") -> "已取消"
            else -> "无效"
        }
    }

    fun formatGpsRate(rateHz: Double): String {
        if (!rateHz.isFinite() || rateHz <= 0.0) return ""
        return if (rateHz >= 1.5) {
            String.format(Locale.US, "%.0f Hz", rateHz)
        } else {
            String.format(Locale.US, "%.1f Hz", rateHz)
        }
    }

    fun formatG(g: Double): String =
        if (g.isFinite() && g > 0.0) String.format(Locale.US, "%.2f G", g) else "—"

    fun formatTimestamp(epochMs: Long, locale: Locale = Locale.getDefault()): String {
        if (epochMs <= 0L) return ""
        val fmt = SimpleDateFormat("M月d日 HH:mm", locale)
        return fmt.format(Date(epochMs))
    }

    fun buildHistoryItems(
        records: List<TestRecord>,
        mode: TestMode = TestMode.ZERO_100,
    ): List<AccelHistoryItem> {
        val filtered = records.filter { it.mode == null || it.mode == mode }
        val bestId = filtered
            .filter { it.valid && it.durationMs > 0L }
            .minWithOrNull(compareBy<TestRecord> { it.durationMs }.thenByDescending { it.startedAtMs })
            ?.id
        return filtered.map { record ->
            val timestamp = if (record.startedAtMs > 0L) record.startedAtMs else record.createdAtMs
            AccelHistoryItem(
                id = record.id,
                durationText = if (record.valid && record.durationMs > 0L) {
                    formatDurationWithUnit(record.durationMs, record.gpsRateHz)
                } else {
                    "—"
                },
                startedAtMs = timestamp,
                valid = record.valid && record.durationMs > 0L,
                qualityText = qualityLabel(record.quality),
                gpsRateText = formatGpsRate(record.gpsRateHz),
                reason = record.reason?.takeIf { !record.valid && it.isNotBlank() },
                totalGText = formatG(record.totalG),
                assistEnabled = record.assistEnabled,
                assistValidated = record.assistValidated,
                isBest = bestId != null && record.id == bestId,
            )
        }
    }

    fun buildDetail(record: TestRecord): AccelHistoryDetail {
        val rate = record.gpsRateHz
        val crossing60 = PerformanceCalculator.crossing(record.samples, 60.0)?.tMs
        val zeroTo60Text = if (record.valid && crossing60 != null) {
            formatDurationWithUnit(crossing60.roundToLong(), rate)
        } else {
            // Fallback: sum valid 0..60 km/h segments if raw samples are absent.
            val segs60 = record.segments.filter { it.upperKmh <= 60.0 + 1e-6 }
            val allValid = segs60.size == 6 && segs60.all { it.durationMs != null && it.durationMs > 0L }
            if (record.valid && allValid) {
                val sumMs = segs60.sumOf { it.durationMs ?: 0L }
                formatDurationWithUnit(sumMs, rate)
            } else {
                "—"
            }
        }
        val assistText = when {
            !record.assistEnabled -> "未启用"
            record.assistValidated -> "已辅助"
            else -> "未触发"
        }
        val segments = record.segments.map { seg ->
            val validSeg = seg.durationMs != null && seg.durationMs > 0L &&
                (seg.status == SegmentResult.OK || seg.status == SegmentResult.LOW)
            AccelSegmentItem(
                rangeLabel = seg.label(),
                durationText = if (seg.durationMs != null && seg.durationMs > 0L) {
                    String.format(Locale.US, "%.2f s", seg.durationMs / 1000.0)
                } else {
                    "—"
                },
                avgGText = if (seg.avgG != null && seg.avgG.isFinite() && seg.avgG > 0.0) {
                    String.format(Locale.US, "%.2f G", seg.avgG)
                } else {
                    "—"
                },
                valid = validSeg,
            )
        }
        return AccelHistoryDetail(
            id = record.id,
            zeroTo60Text = zeroTo60Text,
            totalGText = formatG(record.totalG),
            assistText = assistText,
            segments = segments,
        )
    }
}

/**
 * Structured status so the UI never branches on display copy.
 */
enum class AccelStatusKind {
    WAITING_GPS,
    WAITING_STANDSTILL,
    READY_LAUNCH,
    RUNNING,
    FINISHED_VALID,
    FINISHED_INVALID,
}

data class AccelUiState(
    val statusKind: AccelStatusKind = AccelStatusKind.WAITING_GPS,
    val timerText: String = "0.00",
    val speedKmh: Int = 0,
    val progress: Float = 0f,
    val hasFix: Boolean = false,
    val zeroTo60Text: String = "—",
    val zeroTo100Text: String = "—",
    val bestText: String = "—",
    val bestDateMs: Long? = null,
    val voiceEnabled: Boolean = true,
    val assistEnabled: Boolean = true,
    val assistAvailable: Boolean = true,
    val assistToggleEnabled: Boolean = true,
    val action: AccelAction = AccelAction.NONE,
    val invalidBadge: String? = null,
    val isNewBest: Boolean = false,
    val history: List<AccelHistoryItem> = emptyList(),
    val historyValidCount: Int = 0,
    val expandedHistoryId: Long? = null,
    val expandedDetail: AccelHistoryDetail? = null,
    val loadingDetailId: Long? = null,
)

/**
 * Read-only adapter around Velora's existing location flow.
 *
 * Auto-arms on foreground so the driver never taps "Start" or "Reset": stop 2 s -> launch ->
 * local MiMo voice calls "60" and "100" -> locks final result. Low-speed casual driving aborts
 * silently re-arm without polluting history.
 */
class AccelViewModel(app: Application) : AndroidViewModel(app) {
    private val mode = TestMode.ZERO_100
    private val location: LocationRepository = AppGraph.locationRepository(app)
    private val store = TestStore(app)
    private val storeExecutor = Executors.newSingleThreadExecutor()
    private val filter = AccelSpeedFilter()
    private val recent = ArrayDeque<GnssFix>()
    private val prefs = app.getSharedPreferences("velora_accel_prefs", Context.MODE_PRIVATE)
    private var assistEnabled = prefs.getBoolean(KEY_ASSIST, true)
    private var voiceEnabled = prefs.getBoolean(KEY_VOICE, true)
    private val assistSensor = AccelAssistSensor(app) { linear, gyro, eventNs ->
        session?.onAccel(linear, gyro, eventNs)
    }
    private val voiceCuePlayer = AccelVoiceCuePlayer(app)
    private val milestoneTracker = AccelMilestoneTracker()
    private var assistAvailable = assistSensor.available

    private var session: ZeroHundredSession? = null
    private var lastRecord: TestRecord? = null
    private var bestRecord: TestRecord? = null
    private var historyItems: List<AccelHistoryItem> = emptyList()
    private var expandedHistoryId: Long? = null
    private var expandedDetail: AccelHistoryDetail? = null
    private var loadingDetailId: Long? = null
    private var lastFixNanos = 0L
    private var foreground = false
    private var newBest = false
    private var manualCancelling = false
    private var debugSimActive = false
    private var debugPersistRuns = false

    private val _state = kotlinx.coroutines.flow.MutableStateFlow(AccelUiState())
    val state: kotlinx.coroutines.flow.StateFlow<AccelUiState> = _state

    private val listener = object : ZeroHundredSession.Listener {
        override fun onSessionUpdated() {
            updateState()
        }

        override fun onTestFinished(record: TestRecord?) {
            val peakKmh = session?.maxRunSpeedKmh ?: 0.0
            val wasManualCancel = manualCancelling
            manualCancelling = false

            if (record != null && record.valid) {
                lastRecord = record
                val oldBest = bestRecord?.durationMs
                newBest = oldBest == null || oldBest <= 0L || record.durationMs < oldBest
                maybeSpeakCue(ZeroHundredSession.State.FINISHED, 100.0)
                assistSensor.stop()
                updateState()
                if (!debugSimActive || debugPersistRuns) {
                    saveRecord(record)
                }
                return
            }

            // Silent re-arm for manual cancels, pre-launch rejections, or casual low-speed
            // driving (<40 km/h) so normal traffic never stalls the screen or clutters history.
            if (wasManualCancel || record == null || peakKmh < AUTO_REARM_PEAK_KMH) {
                if (foreground) {
                    armSession(usePreRoll = false)
                } else {
                    session = null
                    lastRecord = null
                    newBest = false
                    milestoneTracker.reset()
                    assistSensor.stop()
                    updateState()
                }
                return
            }

            // High-speed pull failed (e.g. GPS drop at 80 km/h): show concise badge until retry,
            // without polluting SQLite history with invalid entries.
            lastRecord = record
            newBest = false
            assistSensor.stop()
            updateState()
        }
    }

    init {
        loadHistory()
        viewModelScope.launch {
            location.latest.collect { sample -> onLocation(sample) }
        }
        viewModelScope.launch {
            while (isActive) {
                val active = foreground && (session?.isRunningLike == true || filter.displayKmh() > 0.5)
                delay(if (active) 50L else 200L)
                if (foreground) {
                    session?.tick(SystemClock.elapsedRealtimeNanos())
                    updateState()
                }
            }
        }
    }

    fun onHostStart() {
        foreground = true
        voiceCuePlayer.prepare(currentConfiguredMimoVoice())
        if (session == null) {
            armSession(usePreRoll = true)
        } else {
            syncAssistSensor()
            updateState()
        }
    }

    fun onHostStop() {
        foreground = false
        assistSensor.stop()
        voiceCuePlayer.stop()
        session?.let { if (it.isRunningLike) it.stopAndInvalidate() }
        updateState()
    }

    fun setVoiceEnabled(enabled: Boolean) {
        voiceEnabled = enabled
        prefs.edit().putBoolean(KEY_VOICE, enabled).apply()
        if (!enabled) voiceCuePlayer.stop()
        updateState()
    }

    fun setAssistEnabled(enabled: Boolean) {
        if (session?.isRunningLike == true) return
        assistEnabled = enabled
        prefs.edit().putBoolean(KEY_ASSIST, enabled).apply()
        session?.setAssistEnabled(enabled)
        syncAssistSensor()
        updateState()
    }

    fun toggleExpandHistory(id: Long) {
        if (expandedHistoryId == id) {
            expandedHistoryId = null
            expandedDetail = null
            loadingDetailId = null
            updateState()
            return
        }
        expandedHistoryId = id
        expandedDetail = null
        loadingDetailId = id
        updateState()
        storeExecutor.execute {
            val loaded = runCatching { store.load(id) }.getOrNull()
            val detail = loaded?.let { AccelHistoryFormatter.buildDetail(it) }
            viewModelScope.launch(Dispatchers.Main.immediate) {
                if (expandedHistoryId == id) {
                    expandedDetail = detail
                    loadingDetailId = null
                    updateState()
                }
            }
        }
    }

    fun deleteHistoryRecord(id: Long) {
        if (expandedHistoryId == id) {
            expandedHistoryId = null
            expandedDetail = null
            loadingDetailId = null
        }
        if (lastRecord?.id == id) {
            lastRecord = null
            newBest = false
        }
        storeExecutor.execute {
            runCatching { store.delete(id) }
            val all = runCatching { store.loadAll() }.getOrDefault(emptyList())
            val best = runCatching { store.bestValid(mode) }.getOrNull()
            val items = AccelHistoryFormatter.buildHistoryItems(all, mode)
            viewModelScope.launch(Dispatchers.Main.immediate) {
                bestRecord = best
                historyItems = items
                updateState()
            }
        }
    }

    fun clearHistory() {
        expandedHistoryId = null
        expandedDetail = null
        loadingDetailId = null
        lastRecord = null
        newBest = false
        storeExecutor.execute {
            runCatching { store.deleteAll() }
            viewModelScope.launch(Dispatchers.Main.immediate) {
                bestRecord = null
                historyItems = emptyList()
                updateState()
            }
        }
    }

    fun onPrimaryAction() {
        val current = session
        when {
            current == null -> armSession(usePreRoll = true)
            current.isRunningLike -> {
                manualCancelling = true
                voiceCuePlayer.stop()
                current.cancel()
            }
            current.isFinishedLike -> armSession(usePreRoll = true)
            else -> Unit
        }
    }

    /** Debug-only hooks (strictly no-op in release builds) for bench testing without a car. */
    internal fun setDebugSimulationMode(active: Boolean, persistRuns: Boolean = false) {
        if (!BuildConfig.DEBUG) return
        debugSimActive = active
        debugPersistRuns = active && persistRuns
        if (active) {
            filter.reset()
            lastFixNanos = 0L
            recent.clear()
            armSession(usePreRoll = false)
        } else {
            filter.reset()
            lastFixNanos = 0L
            recent.clear()
            voiceCuePlayer.prepare(currentConfiguredMimoVoice())
            armSession(usePreRoll = false)
        }
    }

    internal fun injectDebugFix(speedKmh: Double, elapsedNanos: Long = SystemClock.elapsedRealtimeNanos()) {
        if (!BuildConfig.DEBUG || !debugSimActive) return
        val clampedNanos = if (lastFixNanos > 0L && elapsedNanos <= lastFixNanos) {
            lastFixNanos + 1_000_000L
        } else {
            elapsedNanos
        }
        val fix = GnssFix(
            clampedNanos,
            System.currentTimeMillis(),
            speedKmh / 3.6,
            3.0,
            0.2,
            32.0603,
            118.7969,
        )
        lastFixNanos = fix.elapsedNanos
        filter.onFix(fix.speedMps, fix.elapsedNanos)
        if (foreground) {
            val current = session
            if (current != null) {
                current.onGnssFix(fix)
                maybeSpeakCue(current.state, fix.speedKmh())
            }
            updateState()
        }
    }

    internal fun injectDebugAccel(
        linearMps2: Float,
        gyroRadS: Float = 0.05f,
        eventNs: Long = SystemClock.elapsedRealtimeNanos(),
    ) {
        if (!BuildConfig.DEBUG || !debugSimActive) return
        session?.onAccel(linearMps2, gyroRadS, eventNs)
    }

    internal fun debugClearFix() {
        if (!BuildConfig.DEBUG) return
        filter.reset()
        lastFixNanos = 0L
        armSession(usePreRoll = false)
    }

    internal fun debugAuditionVoice(voiceId: String, cue: AccelVoiceCue) {
        if (!BuildConfig.DEBUG) return
        voiceCuePlayer.prepare(voiceId)
        voiceCuePlayer.play(cue)
    }

    internal fun debugRestoreConfiguredVoice() {
        if (!BuildConfig.DEBUG) return
        voiceCuePlayer.prepare(currentConfiguredMimoVoice())
    }

    internal fun currentConfiguredMimoVoice(): String =
        AccelVoiceAssets.normalizeVoice(prefs.getString(KEY_VOICE_ID, AccelVoiceAssets.DEFAULT_VOICE))

    private fun armSession(usePreRoll: Boolean) {
        session = null
        lastRecord = null
        newBest = false
        manualCancelling = false
        milestoneTracker.reset()
        voiceCuePlayer.stop()

        val next = ZeroHundredSession(listener, mode)
        next.setAssistEnabled(assistEnabled)
        next.setForcedStart(false)
        next.setAssistSensorMissing(!assistAvailable)
        if (usePreRoll && mode.isStationary) {
            val cutoff = SystemClock.elapsedRealtimeNanos() - 4_000_000_000L
            for (fix in recent) {
                if (fix.elapsedNanos >= cutoff) {
                    next.onGnssFix(fix)
                }
            }
            if (next.isFinishedLike) {
                next.reset()
            }
        }
        session = next
        syncAssistSensor()
        updateState()
    }

    private fun syncAssistSensor() {
        if (!assistAvailable) {
            assistSensor.stop()
            session?.setAssistSensorMissing(true)
            return
        }
        val current = session
        val should = AccelAssistPolicy.shouldRegister(
            assistEnabled = assistEnabled,
            foreground = foreground,
            sessionActive = current != null,
            sessionFinished = current?.isFinishedLike == true,
            sensorAvailable = assistAvailable,
        )
        if (should) {
            if (!assistSensor.start()) {
                assistAvailable = false
                session?.setAssistSensorMissing(true)
            }
        } else {
            assistSensor.stop()
        }
        session?.setAssistEnabled(assistEnabled)
    }

    private fun onLocation(sample: GpsSample) {
        if (debugSimActive) return
        if (!isUsableAccelSample(sample)) return
        if (lastFixNanos > 0L && sample.elapsedRealtimeNanos <= lastFixNanos) return

        val fix = GnssFix(
            sample.elapsedRealtimeNanos,
            sample.timestampMs,
            sample.speedMps,
            if (sample.hasAccuracy) sample.accuracyM.toDouble() else Double.NaN,
            if (sample.hasSpeedAccuracy) sample.speedAccuracyMps.toDouble() else Double.NaN,
            sample.latitude,
            sample.longitude,
        )
        lastFixNanos = fix.elapsedNanos
        recent.addLast(fix)
        while (recent.isNotEmpty() && recent.first.elapsedNanos < fix.elapsedNanos - 6_000_000_000L) {
            recent.removeFirst()
        }
        filter.onFix(sample.speedMps, fix.elapsedNanos)
        if (foreground) {
            val current = session
            if (current != null) {
                current.onGnssFix(fix)
                maybeSpeakCue(current.state, fix.speedKmh())
            }
            updateState()
        }
    }

    private fun maybeSpeakCue(state: ZeroHundredSession.State, rawSpeedKmh: Double) {
        val cue = milestoneTracker.evaluate(state, rawSpeedKmh) ?: return
        if (voiceEnabled && foreground) {
            voiceCuePlayer.play(cue)
        }
    }

    private fun updateState() {
        val now = SystemClock.elapsedRealtimeNanos()
        val current = session
        val hasFix = lastFixNanos > 0L && now - lastFixNanos <= 3_000_000_000L
        val displayKmh = if (hasFix) filter.tick(now) else 0.0
        val record = lastRecord

        val statusKind = when {
            current == null -> if (hasFix) AccelStatusKind.WAITING_STANDSTILL else AccelStatusKind.WAITING_GPS
            current.isFinishedLike ->
                if (record?.valid == true) AccelStatusKind.FINISHED_VALID
                else AccelStatusKind.FINISHED_INVALID
            current.isRunningLike -> AccelStatusKind.RUNNING
            !hasFix -> AccelStatusKind.WAITING_GPS
            current.state == ZeroHundredSession.State.WAITING_LAUNCH -> AccelStatusKind.READY_LAUNCH
            else -> AccelStatusKind.WAITING_STANDSTILL
        }

        val timerText = when {
            statusKind == AccelStatusKind.FINISHED_VALID && record != null ->
                AccelHistoryFormatter.formatDuration(record.durationMs, record.gpsRateHz)
            current != null && (current.isRunningLike || statusKind == AccelStatusKind.FINISHED_INVALID) ->
                formatTimer(current.getElapsedMs(now))
            else -> "0.00"
        }

        val progress = when {
            statusKind == AccelStatusKind.FINISHED_VALID -> 1f
            statusKind == AccelStatusKind.FINISHED_INVALID -> 0f
            hasFix -> (displayKmh / 100.0).toFloat().coerceIn(0f, 1f)
            else -> 0f
        }

        val action = when (statusKind) {
            AccelStatusKind.RUNNING -> AccelAction.CANCEL
            AccelStatusKind.FINISHED_VALID, AccelStatusKind.FINISHED_INVALID -> AccelAction.RETRY
            else -> AccelAction.NONE
        }

        val zeroTo60Text = when {
            statusKind == AccelStatusKind.FINISHED_VALID && record != null -> {
                val c60 = PerformanceCalculator.crossing(record.samples, 60.0)?.tMs
                if (c60 != null) {
                    AccelHistoryFormatter.formatDurationWithUnit(c60.roundToLong(), record.gpsRateHz)
                } else {
                    "—"
                }
            }
            statusKind == AccelStatusKind.RUNNING && current != null -> {
                val c60 = current.crossing60Ms
                if (c60.isFinite() && c60 > 0.0) {
                    AccelHistoryFormatter.formatDurationWithUnit(c60.roundToLong(), current.gpsRateHz)
                } else {
                    "—"
                }
            }
            else -> "—"
        }

        val zeroTo100Text = if (statusKind == AccelStatusKind.FINISHED_VALID && record != null) {
            AccelHistoryFormatter.formatDurationWithUnit(record.durationMs, record.gpsRateHz)
        } else {
            "—"
        }

        val best = bestRecord?.takeIf { it.durationMs > 0L }
        val bestText = best?.let {
            AccelHistoryFormatter.formatDurationWithUnit(it.durationMs, it.gpsRateHz)
        } ?: "—"

        val invalidBadge = if (statusKind == AccelStatusKind.FINISHED_INVALID) {
            AccelHistoryFormatter.shortInvalidBadge(record?.reason ?: current?.invalidReason)
        } else {
            null
        }

        _state.value = AccelUiState(
            statusKind = statusKind,
            timerText = timerText,
            speedKmh = displayKmh.roundToInt().coerceAtLeast(0),
            progress = progress,
            hasFix = hasFix,
            zeroTo60Text = zeroTo60Text,
            zeroTo100Text = zeroTo100Text,
            bestText = bestText,
            bestDateMs = best?.startedAtMs?.takeIf { it > 0L },
            voiceEnabled = voiceEnabled,
            assistEnabled = assistEnabled,
            assistAvailable = assistAvailable,
            assistToggleEnabled = AccelAssistPolicy.canToggle(current?.isRunningLike == true),
            action = action,
            invalidBadge = invalidBadge,
            isNewBest = statusKind == AccelStatusKind.FINISHED_VALID && newBest,
            history = historyItems,
            historyValidCount = historyItems.count { it.valid },
            expandedHistoryId = expandedHistoryId,
            expandedDetail = expandedDetail,
            loadingDetailId = loadingDetailId,
        )
    }

    private fun saveRecord(record: TestRecord) {
        storeExecutor.execute {
            runCatching { store.save(record) }
            val all = runCatching { store.loadAll() }.getOrDefault(emptyList())
            val best = runCatching { store.bestValid(mode) }.getOrNull()
            val items = AccelHistoryFormatter.buildHistoryItems(all, mode)
            viewModelScope.launch(Dispatchers.Main.immediate) {
                bestRecord = best
                historyItems = items
                updateState()
            }
        }
    }

    private fun loadHistory() {
        storeExecutor.execute {
            val all = runCatching { store.loadAll() }.getOrDefault(emptyList())
            val best = runCatching { store.bestValid(mode) }.getOrNull()
            val items = AccelHistoryFormatter.buildHistoryItems(all, mode)
            viewModelScope.launch(Dispatchers.Main.immediate) {
                bestRecord = best
                historyItems = items
                updateState()
            }
        }
    }

    private fun formatTimer(ms: Double): String {
        if (ms <= 0.0) return "0.00"
        return String.format(Locale.US, "%.2f", ms / 1000.0)
    }

    private companion object {
        const val KEY_ASSIST = "zero100_assist"
        const val KEY_VOICE = "zero100_voice"
        const val KEY_VOICE_ID = "zero100_voice_id"
        const val AUTO_REARM_PEAK_KMH = 40.0
    }

    override fun onCleared() {
        assistSensor.stop()
        voiceCuePlayer.release()
        storeExecutor.execute { runCatching { store.close() } }
        storeExecutor.shutdown()
        super.onCleared()
    }
}

/**
 * Pure GNSS speed gate for zero-to-100 timing aligned with [LocationQuality.canShowSpeed].
 *
 * Accepts native GPS (when satellite count is absent or >= 4) and FUSED fixes that carry either
 * borrowed GNSS speed (`speedFromGnss`) OR a real platform GNSS satellite count (>= 4), while
 * still rejecting indoor/unbacked FUSED fixes and mocked locations.
 */
internal fun isUsableAccelSample(sample: GpsSample): Boolean {
    if (!sample.hasFix || !sample.hasSpeed || sample.elapsedRealtimeNanos <= 0L) return false
    if (sample.isMock) return false
    if (sample.hasSatelliteCount && sample.satelliteCount < LocationQuality.MIN_SPEED_SATELLITES) {
        return false
    }
    return when (sample.source) {
        LocationSource.GPS -> true
        LocationSource.FUSED -> sample.speedFromGnss || sample.hasSatelliteCount
        else -> false
    }
}

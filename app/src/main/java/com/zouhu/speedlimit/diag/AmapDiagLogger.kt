package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.data.location.LocationStatus
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.data.settings.SecretRedaction
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.RoadData
import java.io.File
import java.io.FileWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Thread-safe, size-bounded diagnostic logger, formatter, and single-file report bundler
 * for [AmapDiagActivity] (available in both Debug and Release builds via 7-tap version unlock).
 *
 * - Uses immutable `java.time.format.DateTimeFormatter` (safe across binder/main/IO threads).
 * - Redacts credentials via [SecretRedaction.redact] before storing, displaying, or exporting.
 * - Omits raw GPS / facility coordinates from live diagnostic snapshots and exports.
 * - Serializes disk writes onto a dedicated single-thread writer with strict size rotation.
 */
class AmapDiagLogger(
    private val logFile: File?,
    private val maxLines: Int = 400,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val formatter: DateTimeFormatter = DateTimeFormatter
        .ofPattern("HH:mm:ss.SSS", Locale.US)
        .withZone(zoneId)
    private val bufferLock = Any()
    private val ring = ArrayDeque<String>(maxLines.coerceAtLeast(1))
    private val writerExecutor: ExecutorService? = if (logFile != null) {
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "VeloraAmapDiagWriter").apply { isDaemon = true }
        }
    } else {
        null
    }

    @Volatile
    private var closed = false

    fun append(tag: String, message: String): String {
        val stamp = formatter.format(Instant.ofEpochMilli(clock()))
        val safeMsg = SecretRedaction.redact(message)
        val line = "$stamp [$tag] $safeMsg"
        synchronized(bufferLock) {
            ring.addLast(line)
            while (ring.size > maxLines) {
                ring.removeFirst()
            }
        }
        val file = logFile
        val exec = writerExecutor
        if (!closed && file != null && exec != null) {
            runCatching {
                exec.execute {
                    runCatching {
                        appendWithRotation(file, line + "\n", maxFileBytes)
                    }
                }
            }
        }
        return line
    }

    fun clear() {
        synchronized(bufferLock) {
            ring.clear()
        }
        val file = logFile
        val exec = writerExecutor
        if (!closed && file != null && exec != null) {
            runCatching {
                exec.execute {
                    runCatching {
                        if (file.exists()) file.writeText("")
                        val rotated = File(file.parentFile, "${file.name}.1")
                        if (rotated.exists()) rotated.delete()
                    }
                }
            }
        }
    }

    fun snapshotLines(): List<String> = synchronized(bufferLock) { ring.toList() }

    fun snapshotText(): String = snapshotLines().joinToString("\n")

    fun flushAndClose(timeoutMs: Long = 1_500L) {
        closed = true
        writerExecutor?.let { exec ->
            exec.shutdown()
            runCatching { exec.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS) }
        }
    }

    companion object {
        const val NAV_TRACE_FILE = "nav-trace.log"
        const val CRASH_FILE = "crash.log"
        const val AMAP_LIVE_FILE = "amap-diag.log"
        const val DEFAULT_MAX_FILE_BYTES = 1024L * 1024L
        private const val EXPORT_PREFIX = "velora-diag-"

        internal fun appendWithRotation(target: File, content: String, maxBytes: Long) {
            target.parentFile?.mkdirs()
            if (maxBytes > 0L && target.exists() && target.length() >= maxBytes) {
                val rotated = File(target.parentFile, "${target.name}.1")
                runCatching { rotated.delete() }
                runCatching { target.renameTo(rotated) }
            }
            FileWriter(target, true).use { fw ->
                fw.append(content)
            }
        }

        fun readTail(file: File, maxChars: Int = 120_000): String {
            val previous = File(file.parentFile, "${file.name}.1")
            val curText = if (file.exists()) runCatching { file.readText() }.getOrDefault("") else ""
            val combined = if (curText.length >= maxChars || !previous.exists()) {
                curText.takeLast(maxChars)
            } else {
                val need = maxChars - curText.length
                val prevText = runCatching { previous.readText().takeLast(need) }.getOrDefault("")
                (prevText + curText).takeLast(maxChars)
            }
            return SecretRedaction.redact(combined).trimEnd()
        }

        /**
         * Bundles runtime state, process exit records, crash stack, nav trace, and live AMap
         * observer logs into a single redacted plain-text file for one-tap sharing.
         */
        fun buildUnifiedReport(
            headerLines: List<String>,
            exitSummary: String,
            diagDir: File,
            liveSnapshot: String = "",
            maxSectionChars: Int = 120_000,
        ): String = buildString {
            appendLine("Velora AMap Diagnostic Report")
            headerLines.forEach { appendLine(SecretRedaction.redact(it)) }
            appendLine()

            if (exitSummary.isNotBlank()) {
                appendLine("===== process exits =====")
                appendLine(SecretRedaction.redact(exitSummary.trimEnd()))
                appendLine()
            }

            val crash = readTail(File(diagDir, CRASH_FILE), maxSectionChars)
            if (crash.isNotEmpty()) {
                appendLine("===== crash.log =====")
                appendLine(crash)
                appendLine()
            }

            val navTrace = readTail(File(diagDir, NAV_TRACE_FILE), maxSectionChars)
            appendLine("===== nav-trace.log =====")
            appendLine(navTrace.ifEmpty { "(empty)" })
            appendLine()

            val live = liveSnapshot.ifBlank { readTail(File(diagDir, AMAP_LIVE_FILE), maxSectionChars) }
            if (live.isNotEmpty()) {
                appendLine("===== amap-live =====")
                appendLine(SecretRedaction.redact(live.trimEnd()))
                appendLine()
            }
        }

        /** Delete old exported report files so repeated shares never accumulate stale files. */
        fun pruneOldExports(diagDir: File, keepFile: File? = null): Int {
            val files = diagDir.listFiles { f ->
                f.isFile &&
                    (f.name.startsWith(EXPORT_PREFIX) || f.name.startsWith("nav-diag-")) &&
                    f.name.endsWith(".txt")
            } ?: return 0
            var deleted = 0
            for (f in files) {
                if (keepFile != null && f.absolutePath == keepFile.absolutePath) continue
                if (runCatching { f.delete() }.getOrDefault(false)) deleted++
            }
            return deleted
        }

        /**
         * Summarizes location health & speed without raw GPS latitude/longitude so exported
         * reports never leak personal travel coordinates.
         */
        fun formatLocation(sample: GpsSample, status: LocationStatus): String =
            "tier=${status.tier} pos=${status.hasPosition} cruise=${status.cruiseData} " +
                "spd=${String.format(Locale.US, "%.1f", sample.speedKmh)}kmh " +
                "acc=${status.accuracyM?.let { "${it.toInt()}m" } ?: "-"}"

        fun formatRoadData(road: RoadData): String =
            "valid=${road.isValid} roadLimit=${road.speedLimit ?: "null"} " +
                "camAhead=${road.cameraAhead} type=${road.cameraType} " +
                "camLimit=${road.cameraSpeedLimit ?: "null"} " +
                "dist=${road.distanceToCameraM.toInt()}m cams=${road.cameras.size}"

        fun formatStyle(
            styleId: String,
            appearanceMode: String,
            darkMap: Boolean,
            navActive: Boolean,
            trafficEnabled: Boolean,
        ): String {
            val resolved = AmapMapStyle.resolve(styleId, darkMap = darkMap, navActive = navActive)
            return "style=${AmapMapStyle.normalize(styleId)} appearance=$appearanceMode " +
                "darkMap=$darkMap navActive=$navActive traffic=$trafficEnabled " +
                "mapType=${resolved.mapType} custom=${resolved.customAssetDir ?: "none"}"
        }
    }
}

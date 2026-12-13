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
 * Thread-safe diagnostic logger and formatter for [AmapDiagActivity].
 *
 * - Uses immutable `java.time.format.DateTimeFormatter` (safe across binder/main/IO threads).
 * - Redacts credentials via [SecretRedaction.redact] before storing or persisting any line.
 * - Serializes all disk appends onto a dedicated single-thread writer so callback threads
 *   never race on file I/O or interleave partial lines.
 */
class AmapDiagLogger(
    private val logFile: File?,
    private val maxLines: Int = 400,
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
                        file.parentFile?.mkdirs()
                        FileWriter(file, true).use { fw ->
                            fw.append(line).append('\n')
                        }
                    }
                }
            }
        }
        return line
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
        fun formatLocation(sample: GpsSample, status: LocationStatus): String =
            "tier=${status.tier} pos=${status.hasPosition} cruise=${status.cruiseData} " +
                "lat=${formatCoord(sample.latitude)} lng=${formatCoord(sample.longitude)} " +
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

        private fun formatCoord(v: Double): String =
            if (v.isFinite() && v != 0.0) String.format(Locale.US, "%.5f", v) else "-"
    }
}

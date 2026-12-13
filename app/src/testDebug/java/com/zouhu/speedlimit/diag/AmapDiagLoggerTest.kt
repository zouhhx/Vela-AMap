package com.zouhu.speedlimit.diag

import com.zouhu.speedlimit.data.location.LocationStatus
import com.zouhu.speedlimit.data.location.LocationTier
import com.zouhu.speedlimit.data.map.amap.AmapMapStyle
import com.zouhu.speedlimit.domain.model.CameraType
import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.RoadData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AmapDiagLoggerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `concurrent appends are thread-safe, bounded in memory, redacted, and complete on disk`() {
        val logFile = File(tempFolder.root, "amap-diag.log")
        val logger = AmapDiagLogger(
            logFile = logFile,
            maxLines = 50,
            zoneId = ZoneOffset.UTC,
            clock = { 1_700_000_000_123L },
        )

        val threads = 8
        val perThread = 25
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)
        for (t in 0 until threads) {
            pool.execute {
                try {
                    for (i in 0 until perThread) {
                        logger.append("T$t", "msg=$i ak=TEST_SECRET_KEY_1234567890")
                    }
                } finally {
                    latch.countDown()
                }
            }
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        pool.shutdown()
        logger.flushAndClose()

        val inMemory = logger.snapshotLines()
        assertEquals(50, inMemory.size)
        inMemory.forEach { line ->
            assertFalse("Secret must be redacted", line.contains("TEST_SECRET_KEY_1234567890"))
            assertTrue("Timestamp format expected", line.matches(Regex("^\\d{2}:\\d{2}:\\d{2}\\.\\d{3} \\[T\\d] .*$")))
        }

        val diskLines = logFile.readLines()
        assertEquals(threads * perThread, diskLines.size)
        assertTrue(diskLines.none { it.contains("TEST_SECRET_KEY_1234567890") })
    }

    @Test
    fun `snapshot formatters summarize location, road data, and resolved map style`() {
        val locText = AmapDiagLogger.formatLocation(
            sample = GpsSample(latitude = 32.0415, longitude = 118.7841, speedMps = 20.0),
            status = LocationStatus(
                tier = LocationTier.GOOD,
                hasPosition = true,
                cruiseData = true,
                speed = true,
                accuracyM = 8.4f,
            ),
        )
        assertTrue(locText.contains("tier=GOOD"))
        assertTrue(locText.contains("72.0kmh"))
        assertTrue(locText.contains("acc=8m"))

        val roadText = AmapDiagLogger.formatRoadData(
            RoadData(
                speedLimit = null,
                cameraAhead = true,
                cameraType = CameraType.SPEED,
                cameraSpeedLimit = 80,
                distanceToCameraM = 320.0,
                isValid = true,
            ),
        )
        assertTrue(roadText.contains("roadLimit=null"))
        assertTrue(roadText.contains("camAhead=true"))
        assertTrue(roadText.contains("camLimit=80"))

        val styleText = AmapDiagLogger.formatStyle(
            styleId = AmapMapStyle.STYLE_VELORA,
            appearanceMode = "system",
            darkMap = true,
            navActive = false,
            trafficEnabled = false,
        )
        assertTrue(styleText.contains("style=velora"))
        assertTrue(styleText.contains("custom=map_styles/velora_dark"))

        val nightNavStyleText = AmapDiagLogger.formatStyle(
            styleId = AmapMapStyle.STYLE_VELORA,
            appearanceMode = "system",
            darkMap = true,
            navActive = true,
            trafficEnabled = true,
        )
        assertTrue(nightNavStyleText.contains("custom=none"))
    }

    @Test
    fun `unified report bundles redacted crash, trace, live logs and prunes old exports`() {
        val dir = tempFolder.newFolder("diag")
        File(dir, AmapDiagLogger.NAV_TRACE_FILE).writeText("01-01 12:00:00 [AMAP_LANE] count=3 rec=1 ak=SECRET_KEY_ABC\n")
        File(dir, AmapDiagLogger.CRASH_FILE).writeText("RuntimeException: boom\n")
        File(dir, "velora-diag-20260101-000000.txt").writeText("old1")
        File(dir, "nav-diag-20260101-000000.txt").writeText("old2")
        val kept = File(dir, "velora-diag-20261213-190000.txt").apply { writeText("new") }

        val report = AmapDiagLogger.buildUnifiedReport(
            headerLines = listOf("pkg=com.zouhu.speedlimit.amap"),
            exitSummary = "(none)",
            diagDir = dir,
            liveSnapshot = "19:00:00.000 [LOC] tier=GOOD",
        )
        assertTrue(report.contains("Velora AMap Diagnostic Report"))
        assertTrue(report.contains("===== crash.log ====="))
        assertTrue(report.contains("RuntimeException: boom"))
        assertTrue(report.contains("[AMAP_LANE] count=3 rec=1"))
        assertTrue(report.contains("===== amap-live ====="))
        assertTrue(report.contains("[LOC] tier=GOOD"))
        assertFalse("Secrets must be redacted in exported report", report.contains("SECRET_KEY_ABC"))

        val pruned = AmapDiagLogger.pruneOldExports(dir, keepFile = kept)
        assertEquals(2, pruned)
        assertTrue(kept.exists())
        assertTrue(File(dir, AmapDiagLogger.NAV_TRACE_FILE).exists())
    }

    @Test
    fun `clear resets in-memory buffer and truncates backing file`() {
        val logFile = File(tempFolder.root, "amap-live-clear.log")
        val logger = AmapDiagLogger(logFile = logFile, zoneId = ZoneOffset.UTC, clock = { 1_700_000_000_000L })
        logger.append("INIT", "hello")
        assertEquals(1, logger.snapshotLines().size)
        logger.clear()
        logger.flushAndClose()
        assertTrue(logger.snapshotLines().isEmpty())
        assertEquals("", logFile.readText())
    }
}

package com.zouhu.speedlimit.feature.accel

import com.zouhu.speedlimit.feature.accel.core.SegmentResult
import com.zouhu.speedlimit.feature.accel.core.TestMode
import com.zouhu.speedlimit.feature.accel.core.TestRecord
import com.zouhu.speedlimit.feature.accel.core.TestSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccelHistoryFormatterTest {

    private fun record(
        id: Long,
        durationMs: Long,
        valid: Boolean = true,
        quality: String = TestRecord.QUALITY_GOOD,
        rateHz: Double = 5.0,
        startedAtMs: Long = 1_700_000_000_000L + id * 60_000L,
        mode: TestMode = TestMode.ZERO_100,
        reason: String = "",
        totalG: Double = 0.45,
        assistEnabled: Boolean = false,
        assistValidated: Boolean = false,
    ): TestRecord = TestRecord().apply {
        this.id = id
        this.durationMs = durationMs
        this.valid = valid
        this.quality = quality
        this.gpsRateHz = rateHz
        this.startedAtMs = startedAtMs
        this.mode = mode
        this.reason = reason
        this.totalG = totalG
        this.assistEnabled = assistEnabled
        this.assistValidated = assistValidated
    }

    @Test
    fun `buildHistoryItems marks fastest valid run as best and ignores invalid runs`() {
        val runs = listOf(
            record(id = 1, durationMs = 5_200L, valid = false, quality = TestRecord.QUALITY_INTERRUPTED, reason = "信号中断"),
            record(id = 2, durationMs = 7_150L, valid = true, rateHz = 5.0),
            record(id = 3, durationMs = 6_420L, valid = true, rateHz = 10.0),
            record(id = 4, durationMs = 6_800L, valid = true, rateHz = 1.0),
        )
        val items = AccelHistoryFormatter.buildHistoryItems(runs, TestMode.ZERO_100)
        assertEquals(4, items.size)
        assertFalse(items[0].isBest)
        assertEquals("—", items[0].durationText)
        assertEquals("信号中断", items[0].reason)
        assertFalse(items[1].isBest)
        assertEquals("7.15 s", items[1].durationText)
        assertTrue(items[2].isBest)
        assertEquals("6.42 s", items[2].durationText)
        assertEquals("10 Hz", items[2].gpsRateText)
        // Low-rate (1 Hz) rounds to 0.1 s precision.
        assertEquals("6.8 s", items[3].durationText)
        assertEquals("1.0 Hz", items[3].gpsRateText)
    }

    @Test
    fun `buildDetail derives 0-60 from samples and maps 10 kmh segments`() {
        val rec = record(id = 10, durationMs = 6_500L, rateHz = 5.0, totalG = 0.44, assistEnabled = true, assistValidated = true)
        // Linear acceleration from 0 to 108 km/h (30 m/s) over 6.0 s -> 60 km/h (16.667 m/s) at ~3333 ms.
        rec.addSample(TestSample(0L, 0L, 0.0, 2.0, 0.2, 32.0, 118.0))
        rec.addSample(TestSample(3_000L, 3_000L, 15.0, 2.0, 0.2, 32.0, 118.0))
        rec.addSample(TestSample(4_000L, 4_000L, 20.0, 2.0, 0.2, 32.0, 118.0))
        rec.addSample(TestSample(6_000L, 6_000L, 30.0, 2.0, 0.2, 32.0, 118.0))
        rec.addSegment(SegmentResult(0, 0.5, 10.0, 520L, 0.54, SegmentResult.OK, ""))
        rec.addSegment(SegmentResult(1, 10.0, 20.0, 480L, 0.59, SegmentResult.OK, ""))

        val detail = AccelHistoryFormatter.buildDetail(rec)
        assertEquals("3.33 s", detail.zeroTo60Text)
        assertEquals("0.44 G", detail.totalGText)
        assertEquals("已辅助", detail.assistText)
        assertEquals(2, detail.segments.size)
        assertEquals("0–10", detail.segments[0].rangeLabel)
        assertEquals("0.52 s", detail.segments[0].durationText)
        assertTrue(detail.segments[0].valid)
    }

    @Test
    fun `buildDetail falls back to 0-60 segment sum when raw samples are missing`() {
        val rec = record(id = 11, durationMs = 7_000L, rateHz = 5.0, assistEnabled = true, assistValidated = false)
        for (i in 0 until 6) {
            rec.addSegment(
                SegmentResult(i, i * 10.0, (i + 1) * 10.0, 600L, 0.47, SegmentResult.OK, ""),
            )
        }
        val detail = AccelHistoryFormatter.buildDetail(rec)
        assertEquals("3.60 s", detail.zeroTo60Text)
        assertEquals("未触发", detail.assistText)
    }

    @Test
    fun `buildDetail hides 0-60 for invalid runs`() {
        val rec = record(id = 12, durationMs = -1L, valid = false, quality = TestRecord.QUALITY_ABORTED)
        val detail = AccelHistoryFormatter.buildDetail(rec)
        assertEquals("—", detail.zeroTo60Text)
        assertEquals("未启用", detail.assistText)
    }

    @Test
    fun `shortInvalidBadge compresses verbose session reasons to concise labels`() {
        assertEquals("信号中断", AccelHistoryFormatter.shortInvalidBadge("GPS 中断"))
        assertEquals("信号中断", AccelHistoryFormatter.shortInvalidBadge("终点确认时 GPS 中断"))
        assertEquals("中途减速", AccelHistoryFormatter.shortInvalidBadge("中途减速，成绩无效"))
        assertEquals("定位异常", AccelHistoryFormatter.shortInvalidBadge("定位误差过大"))
        assertEquals("数据异常", AccelHistoryFormatter.shortInvalidBadge("终点后速度回落，疑似跳变"))
        assertEquals("已超时", AccelHistoryFormatter.shortInvalidBadge("超时"))
    }
}

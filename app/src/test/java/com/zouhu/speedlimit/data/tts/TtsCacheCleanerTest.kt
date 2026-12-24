package com.zouhu.speedlimit.data.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** M11: temporary TTS WAV files use unique sequence names and orphans are pruned safely. */
class TtsCacheCleanerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `fileName isolates generation and sequence`() {
        val first = TtsCacheCleaner.fileName(generation = 1, sequence = 1L)
        val second = TtsCacheCleaner.fileName(generation = 1, sequence = 2L)
        val nextGen = TtsCacheCleaner.fileName(generation = 2, sequence = 1L)

        assertTrue(first.startsWith(TtsCacheCleaner.FILE_PREFIX))
        assertTrue(first.endsWith(TtsCacheCleaner.FILE_SUFFIX))
        assertNotEquals(first, second)
        assertNotEquals(first, nextGen)
    }

    @Test
    fun `pruneOrphans deletes stale velora-tts wav files and preserves unrelated files`() {
        val dir = tempFolder.newFolder("cache")
        val legacyOrphan = File(dir, "velora-tts-0.wav").apply { writeBytes(byteArrayOf(1, 2)) }
        val seqOrphan = File(dir, TtsCacheCleaner.fileName(2, 7)).apply { writeBytes(byteArrayOf(3, 4)) }
        val otherWav = File(dir, "other-audio.wav").apply { writeBytes(byteArrayOf(5)) }
        val otherExt = File(dir, "velora-tts-1.tmp").apply { writeBytes(byteArrayOf(6)) }
        val subDir = File(dir, "velora-tts-dir.wav").apply { mkdirs() }

        val deleted = TtsCacheCleaner.pruneOrphans(dir)

        assertEquals(2, deleted)
        assertFalse(legacyOrphan.exists())
        assertFalse(seqOrphan.exists())
        assertTrue(otherWav.exists())
        assertTrue(otherExt.exists())
        assertTrue(subDir.exists())
    }

    @Test
    fun `pruneOrphans preserves active keepFile while removing other orphans`() {
        val dir = tempFolder.newFolder("cache-keep")
        val active = File(dir, TtsCacheCleaner.fileName(3, 10)).apply { writeBytes(byteArrayOf(1)) }
        val orphan = File(dir, TtsCacheCleaner.fileName(3, 9)).apply { writeBytes(byteArrayOf(2)) }

        val deleted = TtsCacheCleaner.pruneOrphans(dir, keepFile = active)

        assertEquals(1, deleted)
        assertTrue(active.exists())
        assertFalse(orphan.exists())
    }

    @Test
    fun `pruneOrphans returns zero on missing directory`() {
        val missing = File(tempFolder.root, "does-not-exist")
        assertEquals(0, TtsCacheCleaner.pruneOrphans(missing))
    }

    @Test
    fun `MimoTtsPrompt inserts pause comma between meter distance and turn verb idempotently`() {
        assertEquals("前方300米，左转进入铭鸿路", MimoTtsPrompt.normalizeSpokenText("前方300米左转进入铭鸿路"))
        assertEquals("前方300米，左转进入铭鸿路", MimoTtsPrompt.normalizeSpokenText("前方300米，左转进入铭鸿路"))
        assertEquals("前方50米，稍向右转进入无名道路", MimoTtsPrompt.normalizeSpokenText("前方50米稍向右转进入无名道路"))
        assertEquals("前方200米直行", MimoTtsPrompt.normalizeSpokenText("前方200米直行"))
    }

    @Test
    fun `MimoTtsPrompt adds third-tone turn hint only when turning polyphone appears`() {
        val leftPrompt = MimoTtsPrompt.buildStyleInstruction("前方300米，左转进入铭鸿路")
        val rightPrompt = MimoTtsPrompt.buildStyleInstruction("前方500米，右转进入鸿雁路")
        val turnInPrompt = MimoTtsPrompt.buildStyleInstruction("前方200米，转入辅路")
        val roundaboutPrompt = MimoTtsPrompt.buildStyleInstruction("前方200米，经过转盘")
        val arrivePrompt = MimoTtsPrompt.buildStyleInstruction("已到达目的地")
        val straightPrompt = MimoTtsPrompt.buildStyleInstruction("前方200米，直行")

        assertTrue(leftPrompt.contains(MimoTtsPrompt.TURN_PRONUNCIATION_HINT))
        assertTrue(rightPrompt.contains(MimoTtsPrompt.TURN_PRONUNCIATION_HINT))
        assertTrue(turnInPrompt.contains(MimoTtsPrompt.TURN_PRONUNCIATION_HINT))
        assertEquals(MimoTtsPrompt.BASE_STYLE_INSTRUCTION, roundaboutPrompt)
        assertEquals(MimoTtsPrompt.BASE_STYLE_INSTRUCTION, arrivePrompt)
        assertEquals(MimoTtsPrompt.BASE_STYLE_INSTRUCTION, straightPrompt)
    }

    @Test
    fun `MimoTtsPrompt adds whole-word rare place hints and extra hints without mutating spoken text`() {
        val text = "前方200米，右转进入甪直大道"
        assertEquals(text, MimoTtsPrompt.normalizeSpokenText(text))
        val prompt = MimoTtsPrompt.buildStyleInstruction(text)
        assertTrue(prompt.contains(MimoTtsPrompt.TURN_PRONUNCIATION_HINT))
        assertTrue(prompt.contains("“甪直”的“甪”读 lù"))

        val withExtra = MimoTtsPrompt.buildStyleInstruction(
            "前方500米，进入银行路",
            extraHints = listOf("“行”读 háng", "“行”读 háng"),
        )
        assertTrue(withExtra.contains("读音提示：“行”读 háng。"))

        // Ordinary words sharing a single char with rare place names must NOT trigger misfire hints.
        assertEquals(
            MimoTtsPrompt.BASE_STYLE_INSTRUCTION,
            MimoTtsPrompt.buildStyleInstruction("前方200米，经过六楼大路重阳桥"),
        )
    }

    @Test
    fun `TtsRetryPolicy retries transient IOException at most once when active and same generation`() {
        assertEquals(1, TtsRetryPolicy.MAX_IO_RETRIES)
        assertEquals(250L, TtsRetryPolicy.IO_RETRY_DELAY_MS)
        assertTrue(TtsRetryPolicy.shouldRetryIo(attempt = 0, isCancelled = false, generationMatches = true))
        assertFalse(TtsRetryPolicy.shouldRetryIo(attempt = 1, isCancelled = false, generationMatches = true))
        assertFalse(TtsRetryPolicy.shouldRetryIo(attempt = 0, isCancelled = true, generationMatches = true))
        assertFalse(TtsRetryPolicy.shouldRetryIo(attempt = 0, isCancelled = false, generationMatches = false))
    }
}

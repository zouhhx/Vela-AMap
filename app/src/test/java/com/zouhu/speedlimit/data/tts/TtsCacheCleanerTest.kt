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
}

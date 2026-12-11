package com.zouhu.speedlimit.ui

import com.zouhu.speedlimit.data.settings.SecretRedaction
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** H5: CruiseUiState must not carry server/TTS secrets and must mask mapAk in toString(). */
class CruiseUiStateRedactionTest {

    @Test
    fun `toString redacts mapAk and never exposes raw credential`() {
        val rawMapAk = "5QQBtTestAndroidAk9999"
        val state = CruiseUiState(speedKmh = 68, limit = 80, mapAk = rawMapAk)
        val text = state.toString()

        assertFalse(text.contains(rawMapAk))
        assertTrue(text.contains("mapAk=${SecretRedaction.mask(rawMapAk)}"))
    }

    @Test
    fun `CruiseUiState no longer declares directAk serverSk or mimoKey fields`() {
        val fieldNames = CruiseUiState::class.java.declaredFields.map { it.name }.toSet()

        assertFalse("directAk must not live in CruiseUiState", "directAk" in fieldNames)
        assertFalse("serverSk must not live in CruiseUiState", "serverSk" in fieldNames)
        assertFalse("mimoKey must not live in CruiseUiState", "mimoKey" in fieldNames)
    }
}

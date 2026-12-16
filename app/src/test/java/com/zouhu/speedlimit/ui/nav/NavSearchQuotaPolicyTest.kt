package com.zouhu.speedlimit.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavSearchQuotaPolicyTest {
    @Test
    fun `inputtips timeout never triggers PoiSearchV2 fallback`() {
        assertEquals(
            SuggestOutcomeAction.FINISH_EMPTY_NO_FALLBACK,
            resolveSuggestOutcome(timedOut = true, rCode = null, resultCount = 0),
        )
        assertEquals(
            SuggestOutcomeAction.FINISH_EMPTY_NO_FALLBACK,
            resolveSuggestOutcome(timedOut = true, rCode = 1000, resultCount = 0),
        )
    }

    @Test
    fun `late valid inputtips results arriving after timeout are still published`() {
        assertEquals(
            SuggestOutcomeAction.PUBLISH_RESULTS,
            resolveSuggestOutcome(timedOut = true, rCode = 1000, resultCount = 3),
        )
    }

    @Test
    fun `inputtips falls back to PoiSearchV2 only when rCode is 1000 with genuinely zero results before timeout`() {
        assertEquals(
            SuggestOutcomeAction.FALLBACK_POI_V2,
            resolveSuggestOutcome(timedOut = false, rCode = 1000, resultCount = 0),
        )
        assertEquals(
            SuggestOutcomeAction.PUBLISH_RESULTS,
            resolveSuggestOutcome(timedOut = false, rCode = 1000, resultCount = 2),
        )
    }

    @Test
    fun `network or quota errors never burn a fallback PoiSearchV2 call`() {
        assertEquals(
            SuggestOutcomeAction.FINISH_EMPTY_NO_FALLBACK,
            resolveSuggestOutcome(timedOut = false, rCode = 1804, resultCount = 0),
        )
        assertEquals(
            SuggestOutcomeAction.QUOTA_OR_KEY_ERROR,
            resolveSuggestOutcome(timedOut = false, rCode = 10003, resultCount = 0),
        )
        assertEquals(
            SuggestOutcomeAction.QUOTA_OR_KEY_ERROR,
            resolveSuggestOutcome(timedOut = false, rCode = 10044, resultCount = 0),
        )
        assertTrue(isAmapQuotaOrKeyError(10001))
        assertTrue(isAmapQuotaOrKeyError(10003))
        assertTrue(isAmapQuotaOrKeyError(10044))
        assertFalse(isAmapQuotaOrKeyError(1000))
        assertFalse(isAmapQuotaOrKeyError(1804))
    }
}

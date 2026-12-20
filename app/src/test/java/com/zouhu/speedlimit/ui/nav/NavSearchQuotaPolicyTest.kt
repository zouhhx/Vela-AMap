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

    @Test
    fun `preview cover unmounts once revealState is READY and fade alpha reaches zero`() {
        assertTrue(shouldShowPreviewCover(PreviewRevealState.LOADING, coverAlpha = 1f))
        assertTrue(shouldShowPreviewCover(PreviewRevealState.LOADING, coverAlpha = 0f))
        assertTrue(shouldShowPreviewCover(PreviewRevealState.ERROR, coverAlpha = 0f))
        assertTrue(shouldShowPreviewCover(PreviewRevealState.READY, coverAlpha = 0.25f))
        assertFalse(shouldShowPreviewCover(PreviewRevealState.READY, coverAlpha = 0.0005f))
        assertFalse(shouldShowPreviewCover(PreviewRevealState.READY, coverAlpha = 0f))
    }

    @Test
    fun `route tab toll label renders only when toll cost is positive`() {
        assertEquals("", formatRouteTabToll(0))
        assertEquals("", formatRouteTabToll(-10))
        assertEquals("¥95", formatRouteTabToll(95))
    }

    @Test
    fun `scrollable 3-route card width fits 2 full cards with subtle peek on 360dp phones`() {
        val available360 = 328f // 360dp screen - 32dp horizontal padding
        val cardW = resolveScrollableRouteCardWidthDp(available360)
        assertTrue("Card must be wide enough for long ETA/distance without ellipsis", cardW >= 144f)
        // Two full cards + gap + 8dp trailing gap still leaves a right-edge peek of card #3
        assertTrue(cardW * 2f + 16f < available360)
        // Very narrow screens keep the minimum comfortable card width
        assertEquals(144f, resolveScrollableRouteCardWidthDp(260f), 0.01f)
    }

    @Test
    fun `category nearby search bound covers highway and suburban distances within AMap 50km circle limit`() {
        assertTrue(NEARBY_CATEGORY_RADIUS_M in 30_000..50_000)
    }
}

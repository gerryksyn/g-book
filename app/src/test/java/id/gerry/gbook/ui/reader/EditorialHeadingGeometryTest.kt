package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Geometry safety for taller bold headings, the maximum text size, the widest side margins and
 * short windows. Side margins only change horizontal space; these checks prove the vertical
 * follower still produces finite, stable decisions for the tallest heading rows.
 */
class EditorialHeadingGeometryTest {

    // A 44 sp bold heading on a 1080x600 window with the top bar and the player bar measured.
    private fun shortWindowArea(
        topChromePx: Float = 300f,
        bottomChromePx: Float = 380f
    ): ComfortZoneArea {
        val safe = readerSafeArea(
            viewportTop = 0f,
            viewportBottom = 600f,
            topChromePx = topChromePx,
            bottomChromePx = bottomChromePx,
            topFallbackPx = 240f,
            bottomFallbackPx = 300f,
            chromeGapPx = 16f,
            focusInsetPx = 12f,
            contentGapPx = 12f
        )
        assertTrue(safe.viewport.bottom >= safe.viewport.top)
        assertTrue(safe.focusTop.isFinite())
        return comfortZoneArea(safe.viewport, safe.focusTop)
    }

    @Test
    fun shortWindowWithOversizedChromeNeverInvertsTheSafeArea() {
        val area = shortWindowArea()
        assertTrue(area.height >= 0f)
        assertTrue(area.anchor.isFinite())
        assertTrue(area.comfortBottom.isFinite())
        val decision = comfortZoneDecision(SentenceBox(area.viewport.top, area.viewport.top + 220f), area)
        assertTrue(decision.delta.isFinite())
    }

    @Test
    fun tallHeadingSentenceBelowTheComfortZoneGlidesToTheAnchor() {
        val area = shortWindowArea(topChromePx = 160f, bottomChromePx = 200f)
        assertTrue(area.height > 0f)
        val heading = SentenceBox(area.comfortBottom + 40f, area.comfortBottom + 40f + 180f)
        val decision = comfortZoneDecision(heading, area)
        assertTrue(decision.shouldScroll)
        assertTrue(decision.delta.isFinite())
        assertEquals(area.anchor, heading.top - decision.delta, 0f)
    }

    @Test
    fun headingTallerThanTheViewportAnchorsItsFirstLineWithoutOscillating() {
        val area = shortWindowArea(topChromePx = 120f, bottomChromePx = 140f)
        val oversized = SentenceBox(area.anchor + 90f, area.anchor + 90f + area.height * 2f)
        val decision = comfortZoneDecision(oversized, area)
        assertEquals(ScrollCause.OVERSIZED, decision.cause)
        assertTrue(decision.shouldScroll)
        assertEquals(area.anchor, oversized.top - decision.delta, 0f)

        val settled = oversized.copy(top = area.anchor, bottom = area.anchor + area.height * 2f)
        assertFalse(comfortZoneDecision(settled, area).shouldScroll)
    }

    @Test
    fun zeroHeightWindowProducesANoOpInsteadOfAThrow() {
        val area = comfortZoneArea(SentenceViewport(390f, 390f), 390f)
        val decision = comfortZoneDecision(SentenceBox(390f, 700f), area)
        assertFalse(decision.shouldScroll)
        assertEquals(ScrollCause.NONE, decision.cause)
        assertEquals(0f, decision.delta, 0f)
    }

    @Test
    fun nonFiniteHeadingGeometryIsRejectedSafely() {
        val area = shortWindowArea()
        assertFalse(comfortZoneDecision(SentenceBox(Float.NaN, 900f), area).shouldScroll)
        assertFalse(comfortZoneDecision(SentenceBox(300f, Float.POSITIVE_INFINITY), area).shouldScroll)
        assertFalse(comfortZoneDecision(SentenceBox(300f, 500f), comfortZoneArea(SentenceViewport(Float.NaN, Float.NaN), Float.NaN)).shouldScroll)
    }
}

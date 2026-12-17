package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceViewportTest {
    private val viewport = SentenceViewport(top = 180f, bottom = 900f)
    private val focusTop = 192f

    @Test
    fun aFullyVisibleSentenceIsLeftAlone() {
        val box = SentenceBox(300f, 520f)
        assertEquals(0f, sentenceScrollDelta(box, viewport, focusTop), 0f)
    }

    @Test
    fun aSentenceAboveTheReadableAreaMovesBackDown() {
        // The header covers everything above 180. The highlight used to sit at y=40.
        val box = SentenceBox(40f, 260f)
        assertEquals(-152f, sentenceScrollDelta(box, viewport, focusTop), 0f)
    }

    @Test
    fun aSentencePastTheBottomReturnsToTheTopFocus() {
        val box = SentenceBox(700f, 980f)
        assertEquals(508f, sentenceScrollDelta(box, viewport, focusTop), 0f)
    }

    @Test
    fun aSentenceNearTheBottomReturnsToTheTopFocus() {
        // It is still fully visible, but it has reached the reset line.
        val box = SentenceBox(400f, 800f)
        assertEquals(208f, sentenceScrollDelta(box, viewport, focusTop), 0f)
    }

    @Test
    fun aSentenceTallerThanTheViewportAlignsItsFirstLineToTheTrueTopAnchor() {
        val box = SentenceBox(100f, 1400f)
        assertEquals(box.top - focusTop, sentenceScrollDelta(box, viewport, focusTop), 0f)
    }

    @Test
    fun playbackStartAlwaysFocusesTheSentence() {
        val box = SentenceBox(400f, 620f)
        assertEquals(208f, sentenceScrollDelta(box, viewport, focusTop, force = true), 0f)
    }

    @Test
    fun theFocusPointStaysInsideTheReadableArea() {
        val box = SentenceBox(100f, 320f)
        val delta = sentenceScrollDelta(box, viewport, focusTop = 5_000f)
        assertEquals(-580f, delta, 0f)
    }

    @Test
    fun firstSentenceCanReachTheFocusLineAtScrollZero() {
        val area = readerSafeArea(
            viewportTop = 0f,
            viewportBottom = 1_000f,
            topChromePx = 0f,
            bottomChromePx = 0f,
            topFallbackPx = 80f,
            bottomFallbackPx = 96f,
            chromeGapPx = 16f,
            focusInsetPx = 12f,
            contentGapPx = 12f
        )

        // The list's top padding is the focus line, so no scroll is needed at the book start.
        assertEquals(92f, area.contentTopPx, 0f)
        assertEquals(92f, area.focusTop, 0f)
        assertEquals(SentenceViewport(80f, 904f), area.viewport)
        val firstSentence = SentenceBox(area.focusTop, area.focusTop + 180f)
        assertEquals(0f, sentenceScrollDelta(firstSentence, area.viewport, area.focusTop), 0f)
    }

    @Test
    fun measuredChromeWinsOverTheFallback() {
        val area = readerSafeArea(
            viewportTop = 0f,
            viewportBottom = 1_000f,
            topChromePx = 100f,
            bottomChromePx = 90f,
            topFallbackPx = 80f,
            bottomFallbackPx = 96f,
            chromeGapPx = 16f,
            focusInsetPx = 12f,
            contentGapPx = 12f
        )

        assertEquals(SentenceViewport(116f, 894f), area.viewport)
        assertEquals(128f, area.focusTop, 0f)
        assertEquals(128f, area.contentTopPx, 0f)
        assertEquals(118f, area.contentBottomPx, 0f)
    }

    @Test
    fun lastSentenceNearBottomReturnsToFocusInsteadOfClipping() {
        val area = readerSafeArea(
            viewportTop = 0f,
            viewportBottom = 1_000f,
            topChromePx = 0f,
            bottomChromePx = 0f,
            topFallbackPx = 80f,
            bottomFallbackPx = 96f,
            chromeGapPx = 16f,
            focusInsetPx = 12f,
            contentGapPx = 12f
        )
        // Its bottom sits exactly at the safe content edge, so the reset line is passed.
        val lastSentence = SentenceBox(700f, 1_000f - area.contentBottomPx)

        assertEquals(608f, sentenceScrollDelta(lastSentence, area.viewport, area.focusTop), 0f)
    }

    @Test
    fun everyTextSizeStaysInsideTheSafeAreaAfterOneCorrection() {
        listOf(600f, 900f, 1_200f).forEach { screenBottom ->
            val area = readerSafeArea(
                viewportTop = 0f,
                viewportBottom = screenBottom,
                topChromePx = 0f,
                bottomChromePx = 0f,
                topFallbackPx = 80f,
                bottomFallbackPx = 96f,
                chromeGapPx = 16f,
                focusInsetPx = 12f,
                contentGapPx = 12f
            )
            val viewportHeight = area.viewport.bottom - area.viewport.top
            listOf(40f, 120f, 300f, 700f, 1_000f).forEach { sentenceHeight ->
                val starts = listOf(
                    -80f,
                    area.focusTop,
                    area.viewport.bottom - sentenceHeight * 0.7f
                )
                starts.forEach { start ->
                    val box = SentenceBox(start, start + sentenceHeight)
                    val delta = sentenceScrollDelta(box, area.viewport, area.focusTop)
                    // animateScrollBy moves the content opposite to the scroll delta.
                    val after = SentenceBox(box.top - delta, box.bottom - delta)
                    if (sentenceHeight >= viewportHeight) {
                        assertEquals(area.focusTop, after.top, 0f)
                    } else {
                        assertTrue("top ${after.top} in ${area.viewport}", after.top >= area.viewport.top)
                        assertTrue("bottom ${after.bottom} in ${area.viewport}", after.bottom <= area.viewport.bottom)
                    }
                }
            }
        }
    }

    @Test
    fun degenerateGeometryNeverScrolls() {
        assertEquals(0f, sentenceScrollDelta(SentenceBox(1f, 1f), viewport, focusTop), 0f)
        assertEquals(
            0f,
            sentenceScrollDelta(SentenceBox(1f, 9f), SentenceViewport(1f, 1f), focusTop),
            0f
        )
    }

    @Test
    fun chromeTallerThanAShortWindowKeepsTheViewportUpright() {
        // Portrait-derived chrome heights applied to a landscape window at maximum font size.
        val area = readerSafeArea(
            viewportTop = 0f,
            viewportBottom = 390f,
            topChromePx = 700f,
            bottomChromePx = 500f,
            topFallbackPx = 80f,
            bottomFallbackPx = 96f,
            chromeGapPx = 16f,
            focusInsetPx = 12f,
            contentGapPx = 12f
        )
        assertTrue(area.viewport.bottom >= area.viewport.top)
        assertTrue(area.focusTop.isFinite())
        assertTrue(area.contentTopPx >= 0f)
        assertTrue(area.contentBottomPx >= 0f)
        assertEquals(0f, sentenceScrollDelta(SentenceBox(0f, 900f), area.viewport, area.focusTop), 0f)
    }

    @Test
    fun unmeasuredAndNonFiniteWindowsNeverProduceAnInvertedViewport() {
        listOf(0f, -40f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
            .forEach { broken ->
                val area = readerSafeArea(
                    viewportTop = broken,
                    viewportBottom = broken,
                    topChromePx = 120f,
                    bottomChromePx = 100f,
                    topFallbackPx = 80f,
                    bottomFallbackPx = 96f,
                    chromeGapPx = 16f,
                    focusInsetPx = 12f,
                    contentGapPx = 12f
                )
                assertTrue(area.viewport.bottom >= area.viewport.top)
                assertTrue(area.focusTop.isFinite())
                assertTrue(area.contentTopPx >= 0f)
                assertTrue(area.contentBottomPx >= 0f)
            }
    }
}

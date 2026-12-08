package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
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
    fun aSentenceTallerThanTheViewportAlignsToTheSafeTop() {
        val box = SentenceBox(100f, 1400f)
        assertEquals(-80f, sentenceScrollDelta(box, viewport, focusTop), 0f)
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
    fun degenerateGeometryNeverScrolls() {
        assertEquals(0f, sentenceScrollDelta(SentenceBox(1f, 1f), viewport, focusTop), 0f)
        assertEquals(
            0f,
            sentenceScrollDelta(SentenceBox(1f, 9f), SentenceViewport(1f, 1f), focusTop),
            0f
        )
    }
}

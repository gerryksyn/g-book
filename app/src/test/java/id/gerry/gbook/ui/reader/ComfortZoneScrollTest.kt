package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComfortZoneScrollTest {
    private val viewport = SentenceViewport(top = 200f, bottom = 1_000f)
    private val anchor = 256f
    private val area = comfortZoneArea(viewport, anchor)

    @Test
    fun aSentenceInsideTheComfortZoneNeverScrolls() {
        val decision = comfortZoneDecision(SentenceBox(300f, 500f), area)
        assertEquals(0f, decision.delta, 0f)
        assertEquals(ScrollCause.INSIDE_COMFORT_ZONE, decision.cause)
        assertFalse(decision.shouldScroll)
    }

    @Test
    fun crossingTheSeventyPercentLineGlidesToTheTrueTopAnchor() {
        // The comfort zone ends at 200 + 0.70 * 800 = 760.
        val box = SentenceBox(600f, 780f)
        val decision = comfortZoneDecision(box, area)

        assertTrue(decision.shouldScroll)
        assertEquals(ScrollCause.BELOW_COMFORT_ZONE, decision.cause)
        assertEquals(box.top - anchor, decision.delta, 0f)
        assertEquals(anchor, box.top - decision.delta, 0f)
    }

    @Test
    fun aSentenceAboveTheAnchorAfterSkippingBackComesHome() {
        val box = SentenceBox(90f, 260f)
        val decision = comfortZoneDecision(box, area)

        assertEquals(ScrollCause.ABOVE_ANCHOR, decision.cause)
        assertEquals(box.top - anchor, decision.delta, 0f)
        assertEquals(anchor, box.top - decision.delta, 0f)
    }

    @Test
    fun anOversizedSentenceAnchorsItsFirstLineWithoutOscillating() {
        val box = SentenceBox(100f, 1_600f)
        val first = comfortZoneDecision(box, area)
        assertEquals(ScrollCause.OVERSIZED, first.cause)
        assertEquals(anchor, box.top - first.delta, 0f)

        val settled = box.copy(top = anchor, bottom = anchor + 1_500f)
        val second = comfortZoneDecision(settled, area)
        assertFalse(second.shouldScroll)
        assertEquals(0f, second.delta, 0f)
    }

    @Test
    fun aManualScrollSuppressesEvenAForcedFocus() {
        val below = SentenceBox(600f, 780f)
        val decision = comfortZoneDecision(below, area, force = true, manualHold = true)
        assertEquals(ScrollCause.MANUAL_HOLD, decision.cause)
        assertFalse(decision.shouldScroll)
        assertEquals(0f, decision.delta, 0f)
    }

    @Test
    fun aFreshPlayPressFocusesAComfortableSentenceOnce() {
        val box = SentenceBox(300f, 500f)
        val idle = comfortZoneDecision(box, area, force = false)
        val started = comfortZoneDecision(box, area, force = true)
        assertFalse(idle.shouldScroll)
        assertTrue(started.shouldScroll)
        assertEquals(ScrollCause.FORCED, started.cause)
        assertEquals(anchor, box.top - started.delta, 0f)
    }

    @Test
    fun subPixelCorrectionsAreNotScrollTriggers() {
        val box = SentenceBox(anchor + 1f, anchor + 120f)
        assertFalse(comfortZoneDecision(box, area).shouldScroll)
        assertFalse(comfortZoneDecision(box, area, force = true).shouldScroll)
    }

    @Test
    fun theAnchorStaysInsideTheUsableViewport() {
        val outside = comfortZoneArea(viewport, anchor = 20_000f)
        assertEquals(viewport.bottom, outside.anchor, 0f)
        val inside = comfortZoneArea(viewport, anchor = -40f)
        assertEquals(viewport.top, inside.anchor, 0f)
    }

    @Test
    fun theComfortZoneAlwaysLeavesRoomAboveTheBottomControls() {
        assertEquals(760f, area.comfortBottom, 0f)
        assertTrue(area.comfortBottom < area.viewport.bottom)
        assertTrue(area.anchor > area.viewport.top)
    }

    @Test
    fun degenerateGeometryNeverStartsAGlide() {
        assertEquals(
            ScrollCause.NONE,
            comfortZoneDecision(SentenceBox(300f, 300f), area).cause
        )
        assertEquals(
            ScrollCause.NONE,
            comfortZoneDecision(
                SentenceBox(300f, 400f),
                comfortZoneArea(SentenceViewport(10f, 10f), 10f)
            ).cause
        )
    }
}

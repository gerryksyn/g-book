package id.gerry.gbook.ui.reader

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The long-drag engine: frame-by-frame auto-scroll, gap-tolerant hit-testing and independent
 * handle geometry. All fixtures are synthetic floats and short invented paragraphs; no reading
 * app state or real book text is involved.
 */
class SelectionDragEngineTest {

    // Synthetic page geometry. Ten paragraphs, 60 px tall with a 20 px gutter between them.
    private val paragraphs = List(10) { "P$it paragraph with a few words of text." }
    private val top0 = 100f
    private val pitch = 80f
    private val bandHeight = 60f

    private fun bands(): List<ParagraphBand> = List(paragraphs.size) { i ->
        val top = top0 + i * pitch
        ParagraphBand(i, top, top + bandHeight)
    }

    private fun bandTop(i: Int) = top0 + i * pitch

    // ---- gap-tolerant hit-testing ------------------------------------------------------

    @Test
    fun aFingerInsideAParagraphResolvesToThatParagraph() {
        val bands = bands()
        assertEquals(3, nearestParagraphAt(bandTop(3) + 10f, bands))
        assertEquals(3, nearestParagraphAt(bandTop(3) + bandHeight - 1f, bands))
    }

    @Test
    fun aFingerInTheGutterSnapsToTheNearestParagraphAndNeverReturnsNull() {
        val bands = bands()
        val gutterStart = bandTop(1) + bandHeight                    // 240
        // Just below the first paragraph, it still belongs to that paragraph ...
        assertEquals(1, nearestParagraphAt(gutterStart + 5f, bands))
        // ... while the other half of the gutter belongs to the next paragraph.
        assertEquals(2, nearestParagraphAt(gutterStart + 15f, bands))
        // Even a finger far outside the laid-out content still snaps to the nearest band.
        assertEquals(0, nearestParagraphAt(-500f, bands))
        assertEquals(9, nearestParagraphAt(5_000f, bands))
    }

    @Test
    fun aFingerWithinTwoPixelsOfABandEdgeKeepsThatContainingParagraph() {
        val bands = bands()
        assertEquals(2, nearestParagraphAt(bandTop(2) - 1f, bands))
        assertEquals(1, nearestParagraphAt(bandTop(1) + bandHeight + 1f, bands))
    }

    @Test
    fun anEmptyPageHasNoParagraphToSnapTo() {
        assertNull(nearestParagraphAt(100f, emptyList()))
    }

    // ---- frame-rate independent auto-scroll --------------------------------------------

    @Test
    fun edgeScrollIsZeroInTheMiddleZoneOfTheViewport() {
        val step = DragScrollMath.nextFrame(
            rootY = 400f, previousNanos = 0L, nowNanos = 0L,
            safeTop = 100f, safeBottom = 700f, edgePx = 96f, maxStepPx = 18f
        )
        assertEquals(0f, step.scrollDelta, 0.0001f)
        assertEquals(400f, step.contentPointerY, 0.0001f)
    }

    @Test
    fun bottomEdgeScrollsForwardAndMovesTheContentPointerDown() {
        val frame = DragScrollMath.nextFrame(
            rootY = 690f, previousNanos = 0L, nowNanos = 0L,
            safeTop = 100f, safeBottom = 700f, edgePx = 96f, maxStepPx = 18f
        )
        assertTrue(frame.scrollDelta > 0f)
        assertTrue(frame.scrollDelta <= 18f)
        // Finger stayed put on screen; the content under it moved forward by the same amount.
        assertEquals(frame.contentPointerY, 690f + frame.scrollDelta, 0.0001f)
    }

    @Test
    fun topEdgeScrollsBackwardAndMovesTheContentPointerUp() {
        val frame = DragScrollMath.nextFrame(
            rootY = 110f, previousNanos = 0L, nowNanos = 0L,
            safeTop = 100f, safeBottom = 700f, edgePx = 96f, maxStepPx = 18f
        )
        assertTrue(frame.scrollDelta < 0f)
        assertTrue(frame.scrollDelta >= -18f)
        assertEquals(frame.contentPointerY, 110f + frame.scrollDelta, 0.0001f)
    }

    @Test
    fun theBottomTriggerStartsStrictlyBelowTheToolbarOnlyInsideTheSafeViewport() {
        // safeBottom excludes the floating selection toolbar. A finger resting on the toolbar
        // itself (below safeBottom) still scrolls, while one a pixel above the zone does not.
        val insideZone = DragScrollMath.nextFrame(
            rootY = 640f, previousNanos = 0L, nowNanos = 0L,
            safeTop = 100f, safeBottom = 700f, edgePx = 96f, maxStepPx = 18f
        )
        val aboveZone = DragScrollMath.nextFrame(
            rootY = 600f, previousNanos = 0L, nowNanos = 0L,
            safeTop = 100f, safeBottom = 700f, edgePx = 96f, maxStepPx = 18f
        )
        assertTrue(insideZone.scrollDelta > 0f)
        assertEquals(0f, aboveZone.scrollDelta, 0.0001f)
    }

    @Test
    fun theSameElapsedTimeScrollsAtNearlyTheSameSpeedAt60HzAnd120Hz() {
        // The per-frame delta is scaled by elapsed frame time, so a 120 Hz device scrolls half
        // as far per frame as a 60 Hz one and ends the same second in the same place.
        val at60Hz = accumulate(intervals = 60, nanosPerFrame = 16_666_667L)
        val at120Hz = accumulate(intervals = 120, nanosPerFrame = 8_333_333L)
        // The first frame of a gesture uses the nominal 60 Hz interval, so over one second the
        // 60 Hz run has 60 nominal frames and the 120 Hz run has 1 nominal + 119 half frames.
        // 86 px past the bottom zone start (safeBottom 700, edge 96, zone begins at 604) is
        // 86/96 of the 18 px maximum per frame: 16.125 px per 60 Hz frame.
        val frameStep = 18f * 86f / 96f
        assertEquals(60f * frameStep, at60Hz, 0.5f)
        assertEquals(frameStep + 119f * frameStep / 2f, at120Hz, 0.5f)
        assertTrue("60 Hz: $at60Hz 120 Hz: $at120Hz", abs(at60Hz - at120Hz) <= frameStep)
    }

    @Test
    fun aVeryLongFrameIsCappedSoThePageNeverJumps() {
        val normal = DragScrollMath.nextFrame(
            rootY = 690f, previousNanos = 0L, nowNanos = 0L,
            safeTop = 100f, safeBottom = 700f, edgePx = 96f, maxStepPx = 18f
        )
        val resumed = DragScrollMath.nextFrame(
            rootY = 690f, previousNanos = 1_000_000L, nowNanos = 1_000_000L + 500_000_000L,
            safeTop = 100f, safeBottom = 700f, edgePx = 96f, maxStepPx = 18f
        )
        assertEquals(normal.scrollDelta * DragScrollMath.MAX_FRAME_MULTIPLE, resumed.scrollDelta, 0.01f)
        assertTrue(resumed.scrollDelta <= 18f * DragScrollMath.MAX_FRAME_MULTIPLE + 0.01f)
    }

    @Test
    fun aStationaryFingerInTheBottomZoneAdvancesTheSelectionAcrossManyParagraphsWithoutStalling() {
        // Mirror of the reader loop: one frame at a time while the finger never moves. The
        // paragraph bands stay at their root positions; the pointer moves through them because
        // the reader adds the scrolled distance to the finger's content position each frame.
        val bands = bands()
        var previous = 0L
        var scrolled = 0f
        var lastContentPointer = Float.NaN
        var lastParagraph = -1
        var lastOffset = -1
        val paragraphsVisited = LinkedHashSet<Int>()
        var monotonic = true
        var firstFrame = true

        // The fixture is unrolled around the finger: the finger hovers at root y = 690 for the
        // whole gesture, and the page moves beneath it by the scroll delta. The content pointer
        // for the hit test starts in the first paragraph at that height.
        val fingerRootY = 690f
        var contentPointer = bandTop(0) + 20f

        repeat(240) { frameIndex ->
            val now = (frameIndex + 1) * 16_666_667L
            val frame = DragScrollMath.nextFrame(
                rootY = fingerRootY,
                previousNanos = if (frameIndex == 0) 0L else previous,
                nowNanos = now,
                safeTop = 100f,
                safeBottom = 700f,
                edgePx = 96f,
                maxStepPx = 18f
            )
            previous = now
            scrolled += frame.scrollDelta
            contentPointer += frame.scrollDelta

            val paragraph = nearestParagraphAt(contentPointer, bands)
            assertNotNull("frame $frameIndex lost the paragraph", paragraph)
            val para = paragraph!!
            val offset = ((contentPointer - bandTop(para)) / bandHeight * paragraphs[para].length)
                .toInt()
                .coerceIn(0, paragraphs[para].length)
            if (!firstFrame && contentPointer < lastContentPointer) monotonic = false
            if (!firstFrame && (para < lastParagraph ||
                    (para == lastParagraph && offset < lastOffset))
            ) monotonic = false
            firstFrame = false
            lastContentPointer = contentPointer
            lastParagraph = para
            lastOffset = offset
            paragraphsVisited += para
        }

        assertTrue("content pointer went backwards", monotonic)
        assertTrue("selection stalled: $paragraphsVisited", paragraphsVisited.size >= 8)
        assertTrue("never reached the last paragraph: $paragraphsVisited", 9 in paragraphsVisited)
        assertTrue("no scroll was produced", scrolled > 0f)
    }

    @Test
    fun anUpwardDragInTheTopZoneVisitsParagraphsInReverseOrder() {
        val bands = bands()
        // Start near the top of the page with every paragraph below the finger still scrollable.
        var previous = 0L
        var scrolled = 0f
        val visited = LinkedHashSet<Int>()
        // Finger held in the top edge zone; the page moves downward under it as contentPointer
        // decreases past the paragraphs in reverse. Start eight paragraphs down the page.
        val fingerRootY = 110f // top edge zone, safeTop = 100
        var contentPointer = bandTop(8) + 20f

        repeat(120) { frameIndex ->
            val now = (frameIndex + 1) * 16_666_667L
            val frame = DragScrollMath.nextFrame(
                rootY = fingerRootY,
                previousNanos = if (frameIndex == 0) 0L else previous,
                nowNanos = now,
                safeTop = 100f,
                safeBottom = 700f,
                edgePx = 96f,
                maxStepPx = 18f
            )
            previous = now
            scrolled += frame.scrollDelta
            contentPointer += frame.scrollDelta
            visited += nearestParagraphAt(contentPointer, bands)!!
        }

        assertTrue("expected backward scrolling, got $scrolled", scrolled < 0f)
        assertEquals("upward drag wandered out of order: $visited", visited.sortedDescending(), visited.toList())
        assertTrue("upward drag never left the first paragraph: $visited", visited.size >= 2)
    }

    @Test
    fun aDragNeverDropsAnUpdateWhileCrossingGutters() {
        val bands = bands()
        // Every 0.5 px from above to below the whole page resolves to a paragraph: the old
        // gap path returned null and the highlight froze on long drags.
        var y = -20f
        var updates = 0
        while (y < 1_000f) {
            val para = nearestParagraphAt(y, bands)
            assertNotNull("dropped at y=$y", para)
            updates++
            y += 0.5f
        }
        assertEquals(2_040, updates)
    }

    // ---- independent handle geometry ---------------------------------------------------

    @Test
    fun theEndHandleStaysAddressableWhenTheStartParagraphHasRecycledOffscreen() {
        // Start anchor is far above the viewport; the dragged end anchor sits near the bottom.
        val startAnchorY = -800f
        val endAnchorY = 690f
        val viewportTop = 100f
        val viewportBottom = 700f
        val touch = 56f

        assertFalse(handleAddressable(startAnchorY, viewportTop, viewportBottom, touch))
        assertTrue(handleAddressable(endAnchorY, viewportTop, viewportBottom, touch))
    }

    @Test
    fun theStartHandleStaysAddressableWhenTheEndParagraphHasRecycledOffscreen() {
        // Upward drag: focus is above the viewport, anchor is inside it.
        val startAnchorY = 120f
        val endAnchorY = 1_200f
        val viewportTop = 100f
        val viewportBottom = 700f
        val touch = 56f

        assertTrue(handleAddressable(startAnchorY, viewportTop, viewportBottom, touch))
        assertFalse(handleAddressable(endAnchorY, viewportTop, viewportBottom, touch))
    }

    @Test
    fun handleAddressableIsTwoSidedWithTheTouchSlopIncluded() {
        // Just outside the viewport the handle's touch box can still reach the finger.
        assertTrue(handleAddressable(700f + 30f, 100f, 700f, 56f))
        assertFalse(handleAddressable(700f + 80f, 100f, 700f, 56f))
        assertTrue(handleAddressable(100f - 30f, 100f, 700f, 56f))
        assertFalse(handleAddressable(100f - 80f, 100f, 700f, 56f))
    }

    @Test
    fun aClampedDraggedHandleNeverLeavesTheViewportEvenWhenItsAnchorIsFarAway() {
        val placement = placeHandle(
            anchorX = 240f,
            anchorY = 4_000f,
            viewportLeft = 0f,
            viewportTop = 100f,
            viewportRight = 1080f,
            viewportBottom = 700f,
            touchSizePx = 56f,
            headRadiusPx = 14f,
            edgePaddingPx = 4f
        )
        assertTrue(placement.top >= 100f + 4f)
        assertTrue(placement.top + placement.size <= 700f - 4f)
        assertTrue(placement.left >= 4f)
        assertTrue(placement.left + placement.size <= 1080f - 4f)
    }

    @Test
    fun crossingTheHandlesSwapsRolesWithoutLosingTheEndpoints() {
        // End handle dragged above the start: the dragged endpoint is still the focus, while
        // start()/end() normalise to reading order. Neither endpoint disappears.
        val start = TextPoint(5, 0)
        val focus = TextPoint(2, 10)
        val selection = TextSelection(anchor = start, focus = focus)

        assertEquals(TextPoint(2, 10), selection.start())
        assertEquals(TextPoint(5, 0), selection.end())
        assertFalse(selection.isEmpty())
        val slices = selectionSlices(selection, paragraphs)
        assertEquals((2..4).toList(), slices.map { it.paragraph })
    }

    @Test
    fun theDraggedEndpointUpdatingToTheOtherSideKeepsItAsFocus() {
        val current = TextSelection(TextPoint(3, 0), TextPoint(6, 4))
        // Dragging the end handle up past the start handle: anchor stays 3/0, focus becomes 1/2.
        val next = current.moved(handleIsStart = false, point = TextPoint(1, 2), paragraphLength = { paragraphs[it].length })
        assertEquals(TextPoint(3, 0), next.anchor)
        assertEquals(TextPoint(1, 2), next.focus)
        assertEquals(TextPoint(1, 2), next.start())
        assertEquals(TextPoint(3, 0), next.end())
    }

    @Test
    fun crossingExactlyOntoTheOtherEndpointNudgesOneCharacterInsteadOfCollapsing() {
        val selection = TextSelection(TextPoint(3, 10), TextPoint(3, 10))
        val moved = selection.moved(
            handleIsStart = false,
            point = TextPoint(3, 10),
            paragraphLength = { paragraphs[it].length }
        )
        assertFalse(moved.isEmpty())
        assertTrue(moved.anchor != moved.focus)
    }

    // ---- helpers -----------------------------------------------------------------------

    private fun accumulate(intervals: Int, nanosPerFrame: Long): Float {
        var previous = 0L
        var total = 0f
        for (i in 0 until intervals) {
            val now = (i + 1) * nanosPerFrame
            val frame = DragScrollMath.nextFrame(
                rootY = 690f,
                previousNanos = if (i == 0) 0L else previous,
                nowNanos = now,
                safeTop = 100f,
                safeBottom = 700f,
                edgePx = 96f,
                maxStepPx = 18f
            )
            previous = now
            total += frame.scrollDelta
        }
        return total
    }
}

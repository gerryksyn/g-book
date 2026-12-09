package id.gerry.gbook.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure gesture maths behind the fullscreen EPUB image viewer. */
class ImageViewerGesturesTest {

    private fun assertFloat(expected: Float, actual: Float, tolerance: Float = 0.01f) {
        assertTrue("expected $expected but got $actual", kotlin.math.abs(expected - actual) <= tolerance)
    }

    @Test
    fun fittedImageKeepsAspectRatioInsideTheViewport() {
        val fitted = fittedImageSize(1200, 600, 800f, 800f)

        assertFloat(800f, fitted.width)
        assertFloat(400f, fitted.height)
    }

    @Test
    fun pinchZoomStaysWithinOneToFiveTimes() {
        val (zoomedIn, _) = zoomAboutPoint(
            currentScale = 4.8f,
            currentOffset = Offset.Zero,
            zoom = 2f,
            centroid = Offset(100f, 100f),
            center = Offset(100f, 100f)
        )
        val (zoomedOut, _) = zoomAboutPoint(
            currentScale = 1.2f,
            currentOffset = Offset.Zero,
            zoom = 0.1f,
            centroid = Offset(100f, 100f),
            center = Offset(100f, 100f)
        )

        assertEquals(ViewerMaxZoom, zoomedIn)
        assertEquals(ViewerMinZoom, zoomedOut)
        assertFloat(2.5f, ViewerDoubleTapZoom)
    }

    @Test
    fun pinchZoomKeepsThePointUnderTheFingersFixed() {
        val center = Offset(400f, 400f)
        val centroid = Offset(520f, 300f)
        val startScale = 1.4f
        val startOffset = Offset(30f, -20f)

        val imagePointBefore = (centroid - center - startOffset) / startScale
        val (scale, offset) = zoomAboutPoint(
            currentScale = startScale,
            currentOffset = startOffset,
            zoom = 2f,
            centroid = centroid,
            center = center
        )
        val imagePointAfter = (centroid - center - offset) / scale

        assertFloat(imagePointBefore.x, imagePointAfter.x)
        assertFloat(imagePointBefore.y, imagePointAfter.y)
    }

    @Test
    fun doubleTapZoomOutCollapsesPanTowardsCentre() {
        val (scale, offset) = zoomAboutPoint(
            currentScale = ViewerDoubleTapZoom,
            currentOffset = Offset(120f, -80f),
            zoom = 1f,
            centroid = Offset(300f, 300f),
            center = Offset(300f, 300f),
            targetScale = ViewerMinZoom
        )

        assertEquals(ViewerMinZoom, scale)
        // The anchoring helper scales the pan towards the tap point. At 1x the clamp then
        // centres the image, which is what the viewer actually applies.
        assertFloat(48f, offset.x)
        assertFloat(-32f, offset.y)
        assertEquals(
            Offset.Zero,
            clampViewerOffset(offset, scale, fittedImageSize(1200, 600, 800f, 400f), Size(800f, 400f))
        )
    }

    @Test
    fun panIsCentredAtOneTimesAndClampedWhenZoomed() {
        val fitted = fittedImageSize(1200, 600, 800f, 400f)

        assertEquals(Offset.Zero, clampViewerOffset(Offset(500f, -500f), 1f, fitted, fitted))
        val clamped = clampViewerOffset(Offset(1_000f, -1_000f), 2f, fitted, fitted)
        assertEquals(400f, clamped.x, 0.01f)
        assertEquals(-200f, clamped.y, 0.01f)
    }

    @Test
    fun onlyADecisiveVerticalDragDismissesTheViewer() {
        assertFalse(shouldDismissBySwipe(40f))
        assertTrue(shouldDismissBySwipe(-200f))
        assertTrue(shouldDismissBySwipe(ViewerSwipeDismissPxForTest))

        val alpha = swipeDismissAlpha(300f, 1_000f)
        assertTrue(alpha in 0.25f..1f)
        assertTrue(alpha < swipeDismissAlpha(60f, 1_000f))
    }

    private val ViewerSwipeDismissPxForTest = 140f

    @Test
    fun zoomedViewerNeverAllowsSwipeDismiss() {
        assertTrue(viewerAllowsDismiss(1f))
        assertTrue(viewerAllowsDismiss(1.01f))
        assertFalse(viewerAllowsDismiss(1.02f))
        assertFalse(viewerAllowsDismiss(ViewerDoubleTapZoom))
        assertFalse(viewerAllowsDismiss(ViewerMaxZoom))
    }

    @Test
    fun oneFingerPanMovesAtOneToOneSpeedInEveryDirection() {
        val drag = Offset(24f, -18f)
        assertEquals(drag, viewerPanDelta(2f, drag))
        assertEquals(drag, viewerPanDelta(1.02f, drag))
        assertEquals(Offset.Zero, viewerPanDelta(1f, drag))

        val fitted = fittedImageSize(2400, 1200, 800f, 400f)
        val viewport = Size(800f, 400f)
        val start = Offset.Zero
        val next = viewerDragOffset(start, 2f, drag, fitted, viewport)
        assertFloat(start.x + drag.x, next.x)
        assertFloat(start.y + drag.y, next.y)
    }

    @Test
    fun zoomedPanStillClampsAtTheImageEdges() {
        val fitted = fittedImageSize(1200, 600, 800f, 400f)
        val viewport = Size(800f, 400f)

        val right = viewerDragOffset(Offset(390f, 0f), 2f, Offset(50f, -300f), fitted, viewport)
        assertFloat(400f, right.x)
        assertFloat(-200f, right.y)

        val left = viewerDragOffset(Offset(-390f, 0f), 2f, Offset(-50f, 300f), fitted, viewport)
        assertFloat(-400f, left.x)
        assertFloat(200f, left.y)
    }

    @Test
    fun dismissDragIsIgnoredAsSoonAsTheImageIsZoomed() {
        val drag = Offset(0f, 260f)
        assertEquals(Offset.Zero, viewerPanDelta(1f, drag))
        assertEquals(drag, viewerPanDelta(1.01f + 0.01f, drag))

        val fitted = fittedImageSize(1200, 600, 800f, 400f)
        val clamped = viewerDragOffset(Offset.Zero, ViewerDoubleTapZoom, drag, fitted, viewport = fitted)
        // A 260px vertical drag is a pan while zoomed, never a dismiss offset.
        assertFloat(260f, clamped.y)
        assertFalse(viewerAllowsDismiss(ViewerDoubleTapZoom))
    }

    @Test
    fun pinchScaleIsAbsoluteAndStaysWhereTheFingersLifted() {
        val zoomed = pinchScale(startScale = 1f, startSpan = 100f, currentSpan = 250f)
        assertFloat(2.5f, zoomed)
        // A frame that stops moving does not change the scale, and neither does release.
        assertFloat(2.5f, pinchScale(1f, 100f, 250f))
        assertFloat(2.5f, retainedZoom(zoomed))

        val overZoomed = pinchScale(startScale = 1f, startSpan = 100f, currentSpan = 900f)
        assertEquals(ViewerMaxZoom, overZoomed)
        assertFloat(ViewerMaxZoom, retainedZoom(overZoomed))

        val underZoomed = pinchScale(startScale = 2.5f, startSpan = 250f, currentSpan = 40f)
        assertEquals(ViewerMinZoom, underZoomed)
        assertFloat(ViewerMinZoom, retainedZoom(underZoomed))
    }

    @Test
    fun pinchOutFromAnAlreadyZoomedImageUsesTheCapturedBaseline() {
        val zoomed = pinchScale(startScale = 2.5f, startSpan = 200f, currentSpan = 320f)
        assertFloat(4f, zoomed)

        val (scale, offset) = zoomAboutPoint(
            currentScale = 2.5f,
            currentOffset = Offset(40f, -30f),
            zoom = 1f,
            centroid = Offset(300f, 300f),
            center = Offset(300f, 300f),
            targetScale = zoomed
        )
        assertFloat(4f, scale)
        assertFloat(64f, offset.x)
        assertFloat(-48f, offset.y)
    }

    @Test
    fun doubleTapTogglesBetweenOneAndTwoAndAHalfTimes() {
        assertFloat(ViewerDoubleTapZoom, doubleTapZoomTarget(ViewerMinZoom))
        assertFloat(ViewerMinZoom, doubleTapZoomTarget(ViewerDoubleTapZoom))
        assertFloat(ViewerMinZoom, doubleTapZoomTarget(3.2f))
        // A hair above 1x is still treated as 1x, so a stray tap cannot kill a pinch.
        assertFloat(ViewerDoubleTapZoom, doubleTapZoomTarget(1.02f))
    }

    @Test
    fun zoomedOneFingerPanClampsAlongEveryAxis() {
        val fitted = fittedImageSize(1800, 900, 600f, 300f)
        val viewport = Size(600f, 300f)
        // At 2.5x the image is 1500x750, so each axis may move 450px and 225px.
        val far = viewerDragOffset(Offset.Zero, ViewerDoubleTapZoom, Offset(900f, -900f), fitted, viewport)
        assertFloat(450f, far.x)
        assertFloat(-225f, far.y)

        val near = viewerDragOffset(Offset.Zero, ViewerDoubleTapZoom, Offset(-900f, 900f), fitted, viewport)
        assertFloat(-450f, near.x)
        assertFloat(225f, near.y)

        val inside = viewerDragOffset(Offset.Zero, ViewerDoubleTapZoom, Offset(30f, -20f), fitted, viewport)
        assertFloat(30f, inside.x)
        assertFloat(-20f, inside.y)
    }

    // --- v1.1.4: true focal-point zoom -------------------------------------------------

    /** Image coordinate currently sitting under [focal], given the viewer's scale and offset. */
    private fun imagePointUnder(focal: Offset, offset: Offset, scale: Float, center: Offset): Offset =
        (focal - center - offset) / scale

    @Test
    fun aCornerTapStaysFocusedInsteadOfDriftingToTheCentre() {
        val fitted = fittedImageSize(1800, 900, 600f, 300f)
        val viewport = Size(600f, 300f)
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        val focal = Offset(40f, 40f)

        val before = imagePointUnder(focal, Offset.Zero, ViewerMinZoom, center)
        val (scale, offset) = zoomAboutPoint(
            currentScale = ViewerMinZoom,
            currentOffset = Offset.Zero,
            zoom = 1f,
            centroid = focal,
            center = center,
            targetScale = ViewerDoubleTapZoom
        )
        val after = imagePointUnder(focal, offset, scale, center)

        assertFloat(ViewerDoubleTapZoom, scale)
        assertFloat(before.x, after.x)
        assertFloat(before.y, after.y)
        // The anchored offset is reachable, so the edge clamp leaves it untouched.
        assertEquals(offset, clampViewerOffset(offset, scale, fitted, viewport))
        assertTrue(before.x < 0f && before.y < 0f)
    }

    @Test
    fun everyFrameOfTheZoomAnimationKeepsTheFocalPixelFixed() {
        val center = Offset(300f, 150f)
        val focal = Offset(70f, 250f)
        val startScale = ViewerMinZoom
        val targetScale = ViewerDoubleTapZoom
        val anchored = imagePointUnder(focal, Offset.Zero, startScale, center)

        var previousScale = startScale
        for (step in 1..12) {
            val scaleNow = startScale + (targetScale - startScale) * step / 12f
            val offset = focalZoomOffset(Offset.Zero, startScale, scaleNow, focal, center)
            val frame = imagePointUnder(focal, offset, scaleNow, center)

            assertFloat(anchored.x, frame.x)
            assertFloat(anchored.y, frame.y)
            // Monotonic zoom in, no overshoot back towards 1x on any frame.
            assertTrue(scaleNow > previousScale)
            previousScale = scaleNow
        }
    }

    @Test
    fun focalZoomFromAnAlreadyZoomedImageUsesTheLiveOffset() {
        val center = Offset(300f, 150f)
        val focal = Offset(540f, 120f)
        val startScale = 1.6f
        val startOffset = Offset(-90f, 40f)

        val before = imagePointUnder(focal, startOffset, startScale, center)
        val after = focalZoomOffset(startOffset, startScale, ViewerDoubleTapZoom, focal, center)
        val anchored = imagePointUnder(focal, after, ViewerDoubleTapZoom, center)

        assertFloat(before.x, anchored.x)
        assertFloat(before.y, anchored.y)
    }

    @Test
    fun anImpossibleCornerAnchorIsClampedWithoutLeavingAGap() {
        // A wide image letterboxed in the viewport: 600x150 inside 600x300.
        val fitted = fittedImageSize(1800, 450, 600f, 300f)
        val viewport = Size(600f, 300f)
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        // Pinning the very corner at 2.5x would pull the top edge 225px into the viewport, which
        // would leave a gap. The clamp wins, and the edge lands exactly on the viewport edge.
        val raw = focalZoomOffset(Offset.Zero, ViewerMinZoom, ViewerDoubleTapZoom, Offset(0f, 0f), center)
        val clamped = clampViewerOffset(raw, ViewerDoubleTapZoom, fitted, viewport)

        assertFloat(225f, raw.y)
        assertTrue(raw.y > clamped.y)
        assertFloat((fitted.height * ViewerDoubleTapZoom - viewport.height) / 2f, clamped.y)
        assertFloat((fitted.width * ViewerDoubleTapZoom - viewport.width) / 2f, clamped.x)
    }

    // --- v1.1.4: fling momentum ---------------------------------------------------------

    @Test
    fun aThrowFlingOnlyStartsForAZoomedMovingImage() {
        assertFalse(shouldStartFling(ViewerMinZoom, Offset(2_000f, 0f)))
        assertFalse(shouldStartFling(ViewerDoubleTapZoom, Offset(30f, 20f)))
        assertTrue(shouldStartFling(ViewerDoubleTapZoom, Offset(600f, 0f)))
        assertTrue(shouldStartFling(1.2f, Offset(0f, -FlingMinVelocityPxPerSec)))
    }

    @Test
    fun flingVelocityDecaysEveryFrameInsteadOfSnapping() {
        var position = Offset.Zero
        var velocity = Offset(3_000f, 0f)
        var frames = 0
        var previousSpeed = velocity.getDistance()

        while (shouldStartFling(ViewerDoubleTapZoom, velocity) && frames < 600) {
            val (nextPosition, nextVelocity) = flingStep(position, velocity, 1f / 120f)
            assertTrue(nextPosition.x > position.x)
            assertTrue(nextVelocity.getDistance() < previousSpeed)
            previousSpeed = nextVelocity.getDistance()
            position = nextPosition
            velocity = nextVelocity
            frames++
        }

        // A 3000px/s throw glides for well over a third of a second, so the motion reads as
        // momentum rather than a jump, and it travels roughly v / friction pixels.
        assertTrue("only $frames frames", frames > 30)
        assertTrue("travelled ${position.x}", position.x in 500f..700f)
        assertTrue(velocity.getDistance() < FlingMinVelocityPxPerSec)
    }

    @Test
    fun flingStopsExactlyAtTheImageEdge() {
        val fitted = fittedImageSize(1800, 900, 600f, 300f)
        val viewport = Size(600f, 300f)
        // At 2.5x the image is 1500x750, so the pan may not exceed 450px horizontally.
        var position = Offset(430f, 0f)
        var velocity = Offset(4_000f, 0f)
        var last = position
        var stopped = false

        while (!stopped && velocity.getDistance() >= FlingMinVelocityPxPerSec) {
            val (next, nextVelocity) = flingStep(position, velocity, 1f / 120f)
            val clamped = clampViewerOffset(next, ViewerDoubleTapZoom, fitted, viewport)
            last = clamped
            if (clamped != next) {
                stopped = true
            } else {
                position = next
                velocity = nextVelocity
            }
        }

        assertTrue(stopped)
        assertFloat(450f, last.x)
        assertFloat(0f, last.y)
    }

    @Test
    fun velocityTrackerReadsPixelsPerSecondFromRecentSamples() {
        assertEquals(Offset.Zero, PanVelocityTracker().velocity())

        val tracker = PanVelocityTracker()
        tracker.reset(Offset(0f, 0f), 0L)
        assertEquals(Offset.Zero, tracker.velocity())
        tracker.add(Offset(40f, -20f), 40L)
        tracker.add(Offset(80f, -40f), 80L)

        assertFloat(1_000f, tracker.velocity().x, 5f)
        assertFloat(-500f, tracker.velocity().y, 5f)

        // A new touch starts a new history, so a previous flick cannot leak into it.
        tracker.reset(Offset(500f, 500f), 1_000L)
        assertEquals(Offset.Zero, tracker.velocity())
    }
}

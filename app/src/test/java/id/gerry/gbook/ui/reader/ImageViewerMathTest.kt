package id.gerry.gbook.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fullscreen viewer's zoom and pan decisions are pure maths, so they are asserted here rather
 * than on a phone. The v1.3.2 bug was that a first pinch was discarded: either a stacked gesture
 * detector claimed the first finger, or unmeasured (`IntSize.Zero`) bounds clamped the first
 * frame's offset to zero. Both classes of failure are covered below.
 */
class ImageViewerMathTest {

    private val screen = IntSize(1000, 800)
    private val artwork = IntSize(500, 400)

    // ---- scale ------------------------------------------------------------------

    @Test
    fun scaleIsClampedToTheConfiguredRange() {
        assertEquals(1f, ImageViewerMath.clampScale(0.2f), 0f)
        assertEquals(5f, ImageViewerMath.clampScale(12f), 0f)
        assertEquals(2.5f, ImageViewerMath.clampScale(2.5f), 0f)
    }

    @Test
    fun aBrokenScaleNeverPoisonsAFrame() {
        assertEquals(ImageViewerMath.MIN_SCALE, ImageViewerMath.clampScale(Float.NaN), 0f)
        assertEquals(ImageViewerMath.MIN_SCALE, ImageViewerMath.clampScale(Float.NEGATIVE_INFINITY), 0f)
        assertEquals(ImageViewerMath.MAX_SCALE, ImageViewerMath.clampScale(Float.POSITIVE_INFINITY), 0f)
    }

    // ---- geometry ---------------------------------------------------------------

    @Test
    fun centroidSitsHalfwayBetweenTheFingers() {
        val centre = ImageViewerMath.centroid(Offset(200f, 100f), Offset(400f, 300f))
        assertEquals(300f, centre.x, 0f)
        assertEquals(200f, centre.y, 0f)
    }

    @Test
    fun distanceUsesBothAxes() {
        assertEquals(5f, ImageViewerMath.distance(Offset(0f, 0f), Offset(3f, 4f)), 0.0001f)
        assertEquals(0f, ImageViewerMath.distance(Offset(10f, 10f), Offset(10f, 10f)), 0f)
    }

    @Test
    fun fitScaleFollowsContentScaleFitAndEnlargesSmallBitmaps() {
        // A 500x400 plate must grow to the 1000x800 viewport, not open at native pixel size.
        assertEquals(2f, ImageViewerMath.fitScale(screen, artwork), 0f)
        assertEquals(1000f, ImageViewerMath.displayedWidth(screen, artwork), 0f)
        assertEquals(800f, ImageViewerMath.displayedHeight(screen, artwork), 0f)
        assertEquals(
            0.25f,
            ImageViewerMath.fitScale(IntSize(200, 200), IntSize(800, 400)),
            0f
        )
    }

    // ---- first-frame safety -----------------------------------------------------

    @Test
    fun unmeasuredBoundsDoNotClampTheFirstPinchAway() {
        val zero = IntSize.Zero
        assertEquals(
            47.5f,
            ImageViewerMath.clampOffsetX(47.5f, 2f, zero, artwork),
            0f
        )
        assertEquals(
            -31.25f,
            ImageViewerMath.clampOffsetY(-31.25f, 2f, screen, zero),
            0f
        )
        assertTrue(ImageViewerMath.clampOffsetX(47.5f, 2f, zero, zero).isFinite())
        assertEquals(
            0f,
            ImageViewerMath.clampOffsetX(Float.NaN, 2f, screen, artwork),
            0f
        )
    }

    @Test
    fun fitScaleWithZeroBoundsIsSafe() {
        assertEquals(1f, ImageViewerMath.fitScale(IntSize.Zero, artwork), 0f)
        assertEquals(1f, ImageViewerMath.fitScale(screen, IntSize.Zero), 0f)
    }

    // ---- clamping ---------------------------------------------------------------

    @Test
    fun panningIsLockedAtFitZoom() {
        assertEquals(0f, ImageViewerMath.clampOffsetX(80f, 1f, screen, artwork), 0f)
        assertEquals(0f, ImageViewerMath.clampOffsetY(80f, 1f, screen, artwork), 0f)
    }

    @Test
    fun panningStopsAtHalfTheOverflowOfTheFittedImage() {
        // The artwork fits the viewport at 2x. At 3x its displayed size is 3000x2400,
        // so the pan limit is half the overflow of those fitted bounds, not of 500x400.
        assertEquals(1000f, ImageViewerMath.clampOffsetX(9000f, 3f, screen, artwork), 0f)
        assertEquals(-1000f, ImageViewerMath.clampOffsetX(-9000f, 3f, screen, artwork), 0f)
        assertEquals(800f, ImageViewerMath.clampOffsetY(9000f, 3f, screen, artwork), 0f)
        assertEquals(-800f, ImageViewerMath.clampOffsetY(-9000f, 3f, screen, artwork), 0f)
    }

    @Test
    fun smallPanInsideTheOverflowIsLeftAlone() {
        assertEquals(37f, ImageViewerMath.clampOffsetX(37f, 3f, screen, artwork), 0f)
        assertEquals(-19f, ImageViewerMath.clampOffsetY(-19f, 3f, screen, artwork), 0f)
    }

    // ---- the first pinch --------------------------------------------------------

    @Test
    fun theFirstPinchMovesTheImageAtScaleOne() {
        val pivot = 500f
        val offset = ImageViewerMath.zoomedOffset(
            focalBefore = 480f,
            focalAfter = 520f,
            pivot = pivot,
            beforeScale = 1f,
            afterScale = 1.2f,
            previousOffset = 0f
        )
        // The point that sat at 480 before the pinch must still sit under the finger at 520.
        assertEquals(
            520f,
            pivot + 1.2f * (480f - pivot) + offset,
            0.0001f
        )
        assertTrue(offset.isFinite())
    }

    @Test
    fun aPinchKeepsTheFocalPointUnderTheFingersAcrossFrames() {
        val pivot = 500f
        var scale = 1f
        var offset = 0f
        var focalBefore = 480f
        for (focalAfter in listOf(484f, 492f, 510f, 540f)) {
            val previousScale = scale
            val previousOffset = offset
            val next = ImageViewerMath.clampScale(scale * 1.08f)
            offset = ImageViewerMath.zoomedOffset(
                focalBefore, focalAfter, pivot, previousScale, next, previousOffset
            )
            // Reconstruct where the same layout point now sits on screen.
            val layoutPoint = focalBefore
            val onScreen =
                pivot + next * (layoutPoint - pivot - previousOffset) / previousScale + offset
            assertEquals(focalAfter, onScreen, 0.001f)
            scale = next
            focalBefore = focalAfter
        }
        assertTrue(scale > 1f)
    }

    @Test
    fun aStaggeredSecondFingerArmsZoomOnTheFirstGesture() {
        // One pointer down, then a second 120 ms later, then one finger lifts to pan.
        var entered = false
        val samples = listOf(1, 1, 2, 2, 1)
        assertFalse(ImageViewerMath.armZoom(entered, samples[0]))
        assertFalse(ImageViewerMath.armZoom(entered, samples[1]))
        entered = ImageViewerMath.armZoom(entered, samples[2])
        assertTrue(entered)
        // Sticky: dropping back to one finger must not turn the gesture into a tap.
        assertTrue(ImageViewerMath.armZoom(entered, samples[4]))
    }

    @Test
    fun firstPinchSurvivesZeroBoundsEndToEnd() {
        val container = IntSize.Zero
        var scale = 1f
        var offsetX = 0f
        var offsetY = 0f
        var focalBefore = ImageViewerMath.centroid(Offset(100f, 100f), Offset(140f, 100f))
        var distanceBefore = 40f
        for (seed in listOf(60f, 90f, 130f)) {
            val focalAfter = ImageViewerMath.centroid(Offset(80f, 100f), Offset(80f + seed, 100f))
            val distanceAfter = seed
            val before = scale
            scale = ImageViewerMath.clampScale(before * (distanceAfter / distanceBefore))
            offsetX = ImageViewerMath.clampOffsetX(
                ImageViewerMath.zoomedOffset(
                    focalBefore.x, focalAfter.x, 0f, before, scale, offsetX
                ), scale, container, artwork
            )
            offsetY = ImageViewerMath.clampOffsetY(
                ImageViewerMath.zoomedOffset(
                    focalBefore.y, focalAfter.y, 0f, before, scale, offsetY
                ), scale, container, artwork
            )
            focalBefore = focalAfter
            distanceBefore = distanceAfter
        }
        assertTrue("first pinch must actually zoom", scale > 1f)
        assertTrue("offset must stay finite with zero bounds", offsetX.isFinite() && offsetY.isFinite())
    }

    // ---- tap discrimination -----------------------------------------------------

    @Test
    fun onlyACleanQuickPressIsATap() {
        assertTrue(ImageViewerMath.isTap(0f, 90L))
        assertTrue(ImageViewerMath.isTap(8f, 200L))
        assertFalse(ImageViewerMath.isTap(11f, 90L))
        assertFalse(ImageViewerMath.isTap(0f, 301L))
        assertFalse(ImageViewerMath.isTap(0f, -1L))
    }

    @Test
    fun multiTouchNeedsTwoOrMoreFingers() {
        assertFalse(ImageViewerMath.isMultiTouch(0))
        assertFalse(ImageViewerMath.isMultiTouch(1))
        assertTrue(ImageViewerMath.isMultiTouch(2))
        assertTrue(ImageViewerMath.isMultiTouch(3))
    }

    // ---- v1.3.3 viewport fit and swipe -----------------------------------------

    @Test
    fun aSmallBitmapFillsTheViewportInsteadOfOpeningAsAThumbnail() {
        val viewport = IntSize(1080, 2400)
        val small = IntSize(300, 450)
        val scale = ImageViewerMath.fitScale(viewport, small)
        // 1080/300 = 3.6, 2400/450 = 5.33, so width is the limiting axis.
        assertEquals(3.6f, scale, 0.0001f)
        assertEquals(1080f, ImageViewerMath.displayedWidth(viewport, small), 0.001f)
        assertEquals(1620f, ImageViewerMath.displayedHeight(viewport, small), 0.001f)
        // At fit scale the image cannot pan; that is not the same as being drawn at 300px.
        assertEquals(0f, ImageViewerMath.clampOffsetX(600f, 1f, viewport, small), 0f)
    }

    @Test
    fun panUsesTheFittedSizeOfASmallBitmap() {
        val viewport = IntSize(1080, 2400)
        val small = IntSize(300, 450)
        // At 2x the fitted display is 2160x3240, so the horizontal limit is (2160-1080)/2.
        assertEquals(540f, ImageViewerMath.clampOffsetX(9999f, 2f, viewport, small), 0.001f)
        assertEquals(420f, ImageViewerMath.clampOffsetY(9999f, 2f, viewport, small), 0.001f)
    }

    @Test
    fun swipeNeedsRealTravelAndReleasesByDistanceOrFlick() {
        val threshold = ImageViewerMath.dismissThresholdPx(3f)
        assertEquals(360f, threshold, 0f)
        assertFalse(ImageViewerMath.isSwipe(8f))
        assertTrue(ImageViewerMath.isSwipe(11f))
        assertTrue(ImageViewerMath.shouldDismiss(360f, threshold, 0f))
        assertTrue(ImageViewerMath.shouldDismiss(-360f, threshold, 0f))
        assertTrue(ImageViewerMath.shouldDismiss(40f, threshold, 900f))
        assertFalse(ImageViewerMath.shouldDismiss(40f, threshold, 100f))
        assertEquals(1f, ImageViewerMath.scrimAlpha(0f, threshold), 0f)
        assertEquals(0.55f, ImageViewerMath.scrimAlpha(500f, threshold), 0.0001f)
    }

    @Test
    fun aSecondFingerCancelsThePendingDismissBeforeTheFirstPinch() {
        val threshold = ImageViewerMath.dismissThresholdPx(3f)
        assertEquals(120f, ImageViewerMath.cancelSwipeOnZoom(1, 120f), 0f)
        assertEquals(0f, ImageViewerMath.cancelSwipeOnZoom(2, 120f), 0f)
        // The cancelled offset cannot keep the scrim faded.
        assertEquals(
            1f,
            ImageViewerMath.scrimAlpha(ImageViewerMath.cancelSwipeOnZoom(2, 120f), threshold),
            0f
        )
        assertTrue(ImageViewerMath.armZoom(false, 2))
    }

    @Test
    fun firstPinchFromFitScaleZoomsEvenWithUnmeasuredBounds() {
        var scale = ImageViewerMath.MIN_SCALE
        var offsetX = 0f
        var offsetY = 0f
        val zero = IntSize.Zero
        val focalBefore = ImageViewerMath.centroid(Offset(200f, 300f), Offset(200f, 300f))
        var distanceBefore = 90f
        for (distanceAfter in listOf(96f, 120f, 180f)) {
            val focalAfter = ImageViewerMath.centroid(Offset(80f, 100f), Offset(80f, 100f))
            val before = scale
            scale = ImageViewerMath.clampScale(before * distanceAfter / distanceBefore)
            offsetX = ImageViewerMath.clampOffsetX(
                ImageViewerMath.zoomedOffset(
                    focalBefore.x, focalAfter.x, 0f, before, scale, offsetX
                ), scale, zero, IntSize(300, 450)
            )
            offsetY = ImageViewerMath.clampOffsetY(
                ImageViewerMath.zoomedOffset(
                    focalBefore.y, focalAfter.y, 0f, before, scale, offsetY
                ), scale, zero, IntSize(300, 450)
            )
            distanceBefore = distanceAfter
        }
        assertTrue("first pinch must zoom", scale > 1f)
        assertTrue(offsetX.isFinite() && offsetY.isFinite())
    }
}

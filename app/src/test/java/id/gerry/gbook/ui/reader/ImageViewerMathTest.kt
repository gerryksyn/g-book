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
    fun fitScaleFollowsContentScaleInsideAndNeverEnlarges() {
        // 1000x800 container, 500x400 image: both axes fit at 2x, but Inside caps at 1x.
        assertEquals(1f, ImageViewerMath.fitScale(screen, artwork), 0f)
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
    fun panningStopsAtHalfTheOverflow() {
        // At 3x the 500px artwork is 1500px wide in a 1000px container: 250px each side.
        assertEquals(250f, ImageViewerMath.clampOffsetX(900f, 3f, screen, artwork), 0f)
        assertEquals(-250f, ImageViewerMath.clampOffsetX(-900f, 3f, screen, artwork), 0f)
        // 400px at 3x is 1200px in an 800px container: 200px each side.
        assertEquals(200f, ImageViewerMath.clampOffsetY(900f, 3f, screen, artwork), 0f)
        assertEquals(-200f, ImageViewerMath.clampOffsetY(-900f, 3f, screen, artwork), 0f)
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
}

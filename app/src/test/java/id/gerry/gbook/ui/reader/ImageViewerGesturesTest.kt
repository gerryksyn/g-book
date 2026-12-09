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
}

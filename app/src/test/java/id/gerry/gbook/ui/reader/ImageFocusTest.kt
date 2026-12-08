package id.gerry.gbook.ui.reader

import id.gerry.gbook.BookImage
import id.gerry.gbook.ImagePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageFocusTest {
    private fun image(paragraph: Int, placement: ImagePlacement) = BookImage(
        path = "/books/image-$paragraph-$placement.jpg",
        paragraphIndex = paragraph,
        placement = placement
    )

    private fun imagesOf(vararg pairs: Pair<Int, ImagePlacement>) = pairs
        .groupBy({ it.first }, { image(it.first, it.second) })
        .mapValues { (_, values) -> values }

    @Test
    fun afterImageOnPreviousParagraphForcesFocus() {
        val images = imagesOf(2 to ImagePlacement.After)
        assertTrue(imageFocusRequired(previousParagraph = 2, activeParagraph = 3, images = images))
    }

    @Test
    fun beforeImageOnActiveParagraphForcesFocus() {
        val images = imagesOf(3 to ImagePlacement.Before)
        assertTrue(imageFocusRequired(previousParagraph = 2, activeParagraph = 3, images = images))
    }

    @Test
    fun bothImageEdgesForceFocus() {
        val images = imagesOf(2 to ImagePlacement.After, 3 to ImagePlacement.Before)
        assertTrue(imageFocusRequired(previousParagraph = 2, activeParagraph = 3, images = images))
    }

    @Test
    fun sentencesInsideTheSameRowNeverCrossAnImage() {
        val images = imagesOf(2 to ImagePlacement.After, 2 to ImagePlacement.Before)
        assertFalse(imageFocusRequired(previousParagraph = 2, activeParagraph = 2, images = images))
    }

    @Test
    fun firstSentenceAboveABeforeImageForcesFocus() {
        val images = imagesOf(0 to ImagePlacement.Before)
        assertTrue(imageFocusRequired(previousParagraph = -1, activeParagraph = 0, images = images))
    }

    @Test
    fun unrelatedImageDoesNotForceFocus() {
        val images = imagesOf(7 to ImagePlacement.After, 8 to ImagePlacement.Before)
        assertFalse(imageFocusRequired(previousParagraph = 1, activeParagraph = 2, images = images))
    }

    @Test
    fun plainParagraphsDoNotForceFocus() {
        assertFalse(imageFocusRequired(1, 2, emptyMap()))
    }

    @Test
    fun forcedFocusAlignsTheSentenceAfterAnImageToTheFocusLine() {
        val area = readerSafeArea(
            viewportTop = 0f,
            viewportBottom = 1_000f,
            topChromePx = 80f,
            bottomChromePx = 90f,
            topFallbackPx = 80f,
            bottomFallbackPx = 96f,
            chromeGapPx = 16f,
            focusInsetPx = 12f,
            contentGapPx = 12f
        )
        // The first sentence below a tall plate sits comfortably inside the readable area, so
        // the walk-down rule leaves it alone and the page stays on the artwork. An image
        // crossing must focus it anyway.
        val firstSentenceAfterImage = SentenceBox(400f, 600f)
        assertEquals(
            0f,
            sentenceScrollDelta(firstSentenceAfterImage, area.viewport, area.focusTop),
            0f
        )
        val delta = sentenceScrollDelta(
            firstSentenceAfterImage,
            area.viewport,
            area.focusTop,
            force = true
        )
        assertEquals(firstSentenceAfterImage.top - area.focusTop, delta, 0f)
        assertEquals(area.focusTop, firstSentenceAfterImage.top - delta, 0f)
    }
}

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

    @Test
    fun postImageCorrectionDoesNotAcceptWalkDownPosition() {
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
        // After a plate is crossed, a half-finished scroll can leave the sentence inside the
        // readable area but well below the focus line. The walk-down rule must not accept that
        // position during the correction pass; the forced align has to stay in force.
        val halfAligned = SentenceBox(280f, 480f)
        assertEquals(0f, sentenceScrollDelta(halfAligned, area.viewport, area.focusTop), 0f)
        val forced = sentenceScrollDelta(halfAligned, area.viewport, area.focusTop, force = true)
        assertEquals(halfAligned.top - area.focusTop, forced, 0f)
        assertEquals(area.focusTop, halfAligned.top - forced, 0f)
    }

    @Test
    fun scrollOffsetUsesImageHeightFromTheCapturedItemTop() {
        // A chapter plate of 780px sits above the first prose line inside one LazyColumn row.
        // The absolute scroll-to-item offset has to contain that whole distance, and it must come
        // from the item top captured with the sentence rather than a later reading of the row.
        val offset = sentenceScrollOffset(
            sentenceTop = 900f,
            itemTop = 120f,
            focusTop = 132f,
            targetTop = 132f
        )
        assertEquals(780, offset)
    }

    @Test
    fun scrollOffsetAccountsForANonFocusTarget() {
        val offset = sentenceScrollOffset(
            sentenceTop = 900f,
            itemTop = 120f,
            focusTop = 132f,
            targetTop = 200f
        )
        assertEquals(712, offset)
    }
}

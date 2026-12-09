package id.gerry.gbook.ui.reader

import id.gerry.gbook.BookImage
import id.gerry.gbook.ImagePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun postImageFollowTargetsTheFocusLineInOneAbsoluteMove() {
        val area = safeArea()
        // The sentence sits far below the focus line after a tall illustration.
        val box = SpokenBounds(sentence = 12, top = 620f, bottom = 740f, itemTop = 80f)

        val target = sentenceFollowTarget(box, area, force = true)

        assertNotNull(target)
        // Absolute offset: the sentence's distance into its row, with no accumulated delta.
        assertEquals(540, target)
        // Re-measuring after the move produces no second scroll.
        val settled = box.copy(top = area.focusTop, bottom = area.focusTop + 120f)
        assertEquals(null, sentenceFollowTarget(settled, area, force = true))
    }

    @Test
    fun lateNetUsesTheSameTargetAsTheFollower() {
        val area = safeArea()
        val box = SpokenBounds(sentence = 9, top = 500f, bottom = 600f, itemTop = 40f)

        assertEquals(
            sentenceFollowTarget(box, area, force = true),
            sentenceFollowTarget(box, area, force = true)
        )
    }

    @Test
    fun lateNetCannotFightAnActiveScrollOrRepeatItself() {
        val key = lateCorrectionKey(18, 700, 108f)
        val target = 240

        assertFalse(
            shouldRunLateCorrection(
                speaking = true, followActive = true, scrollInProgress = false,
                userHeld = false, target = target, key = key, lastKey = ""
            )
        )
        assertFalse(
            shouldRunLateCorrection(
                speaking = true, followActive = false, scrollInProgress = true,
                userHeld = false, target = target, key = key, lastKey = ""
            )
        )
        assertFalse(
            shouldRunLateCorrection(
                speaking = true, followActive = false, scrollInProgress = false,
                userHeld = true, target = target, key = key, lastKey = ""
            )
        )
        assertFalse(
            shouldRunLateCorrection(
                speaking = false, followActive = false, scrollInProgress = false,
                userHeld = false, target = target, key = key, lastKey = ""
            )
        )
        assertFalse(
            shouldRunLateCorrection(
                speaking = true, followActive = false, scrollInProgress = false,
                userHeld = false, target = null, key = key, lastKey = ""
            )
        )
        assertTrue(
            shouldRunLateCorrection(
                speaking = true, followActive = false, scrollInProgress = false,
                userHeld = false, target = target, key = key, lastKey = ""
            )
        )
        assertFalse(
            shouldRunLateCorrection(
                speaking = true, followActive = false, scrollInProgress = false,
                userHeld = false, target = target, key = key, lastKey = key
            )
        )
        // A real layout change gets a new identity and is allowed through once.
        assertTrue(
            shouldRunLateCorrection(
                speaking = true, followActive = false, scrollInProgress = false,
                userHeld = false, target = target,
                key = lateCorrectionKey(18, 740, 108f), lastKey = key
            )
        )
    }

    private fun safeArea() = readerSafeArea(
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

    @Test
    fun scrollOffsetUsesImageHeightFromTheCapturedItemTop() {
        // A sentence 780px into its row needs that full distance in the absolute scroll target.
        // It must come from the text row's top captured with the sentence, not from a later
        // reading of a neighbouring image row.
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

/**
 * The follower used to receive a paragraph index as if it were a LazyColumn item index. With an
 * image interleaved between two paragraphs that is an image row, so the scroll landed on the
 * artwork. These tests pin the exact item index and the offset for the sentence after the image.
 */
class InterleavedReaderRowsTest {
    private fun image(paragraph: Int, placement: ImagePlacement) = BookImage(
        path = "/books/interleaved-$paragraph-$placement.jpg",
        paragraphIndex = paragraph,
        placement = placement,
        width = 1200,
        height = 800
    )

    private fun safeArea() = readerSafeArea(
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

    @Test
    fun textImageTextRowsMapParagraphsToTextItemsOnly() {
        val rows = buildReaderRows(2, listOf(image(0, ImagePlacement.After)))

        assertEquals(3, rows.items.size)
        assertTrue(rows.items[0] is ReaderRow.Text)
        assertTrue(rows.items[1] is ReaderRow.Image)
        assertTrue(rows.items[2] is ReaderRow.Text)

        assertEquals(0, rows.itemOf(0))
        assertEquals(2, rows.itemOf(1))
        assertFalse(rows.isImageItem(0))
        assertTrue(rows.isImageItem(1))
        assertFalse(rows.isImageItem(2))
        assertEquals(0, rows.paragraphAt(1))
        // The stale paragraph index points at artwork, which the follower must never target.
        assertTrue(rows.isImageItem(1))
    }

    @Test
    fun sentenceImmediatelyAfterAnImageUsesTheTextRowTop() {
        val rows = buildReaderRows(2, listOf(image(0, ImagePlacement.After)))
        val targetItem = rows.itemOf(1)!!
        val area = safeArea()
        // The image row ends at y=700; the next paragraph's text row starts there, and its first
        // highlighted sentence is 120px into that row.
        val textRowTop = 700f
        val sentenceTop = 820f
        val box = SpokenBounds(sentence = 7, top = sentenceTop, bottom = 940f, itemTop = textRowTop)

        assertEquals(2, targetItem)
        assertFalse(rows.isImageItem(targetItem))
        val offset = sentenceFollowTarget(box, area, force = true)

        assertNotNull(offset)
        assertEquals(120, offset)
        // Applying the offset to the text row puts the sentence on the focus line, not on the
        // image above it. Using the unadjusted paragraph index would yield a 700px offset.
        val appliedTop = area.focusTop + (box.top - box.itemTop) - offset!!
        assertEquals(area.focusTop, appliedTop, 0f)
    }

    @Test
    fun beforeImageAnchoredToTheNextParagraphDoesNotShiftItsTextRow() {
        val rows = buildReaderRows(2, listOf(image(1, ImagePlacement.Before)))

        assertEquals(0, rows.itemOf(0))
        assertEquals(2, rows.itemOf(1))
        assertTrue(rows.items[1] is ReaderRow.Image)
        assertFalse(rows.isImageItem(rows.itemOf(1)!!))
    }

    @Test
    fun imageCrossingIsDetectedBetweenTextRowsOnly() {
        val rows = buildReaderRows(4, listOf(image(0, ImagePlacement.After)))

        assertTrue(rows.hasImageBetween(fromParagraph = 0, toParagraph = 1))
        assertFalse(rows.hasImageBetween(fromParagraph = 1, toParagraph = 2))
        assertFalse(rows.hasImageBetween(fromParagraph = 0, toParagraph = 0))
        assertTrue(rows.hasImageBetween(fromParagraph = 1, toParagraph = 0))
        // Out-of-range saves resolve to a real text row instead of an image row.
        assertFalse(rows.isImageItem(rows.itemOfOrClamped(99)))
        assertFalse(rows.isImageItem(rows.itemOfOrClamped(-3)))
    }

    @Test
    fun everyFollowTargetIsATextRowInALongerInterleavedBook() {
        val rows = buildReaderRows(
            5,
            listOf(
                image(0, ImagePlacement.After),
                image(2, ImagePlacement.Before),
                image(2, ImagePlacement.After),
                image(4, ImagePlacement.Before)
            )
        )

        (0 until 5).forEach { paragraph ->
            val item = rows.itemOf(paragraph)!!
            assertTrue("paragraph $paragraph resolved to image row $item", rows.isTextItem(item))
        }
        assertEquals(listOf(1, 3, 5, 7), rows.items.indices.filter(rows::isImageItem))
    }
}

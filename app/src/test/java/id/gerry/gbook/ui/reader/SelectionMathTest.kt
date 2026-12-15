package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.3.5 selection audit.
 *
 * The reader used to have four slightly different ideas of a quote: the highlighted display span,
 * the live word count, the clipboard string and the share string. These tests make the normalized
 * (paragraph, character) range the only source of truth and prove that all four agree across the
 * cases the real-device screenshot exposed.
 */
class SelectionMathTest {

    // ---- single source of truth ----------------------------------------------------

    @Test
    fun defaultSentenceSelectionHasExactParityBetweenHighlightCountAndQuote() {
        val paragraph = "There is also an increasing recognition that, whereas Western feminists have struggled."
        val sentenceEnd = paragraph.indexOf('.') + 1
        val selection = TextSelection(
            anchor = TextPoint(0, 0),
            focus = TextPoint(0, sentenceEnd)
        )
        val sentences = listOf(listOf(0 until sentenceEnd))

        val quote = selectedText(selection, listOf(paragraph))
        val visible = visibleHighlightText(selection, listOf(paragraph), sentences)

        assertEquals("There is also an increasing recognition that, whereas Western feminists have struggled.", quote)
        assertEquals(quote, visible)
        assertEquals(12, countWords(quote))
        assertEquals(quote, selectionSlices(selection, listOf(paragraph)).single().let {
            paragraph.substring(it.range)
        })
    }

    @Test
    fun expandedMultiSentenceSelectionStillMatchesTheVisibleHighlight() {
        val paragraph = "First sentence. Second sentence follows. Third sentence ends here."
        val secondStart = paragraph.indexOf("Second")
        val thirdStart = paragraph.indexOf("Third")
        val sentences = listOf(
            0 until (paragraph.indexOf('.') + 1),
            secondStart until (paragraph.indexOf("follows.") + "follows.".length),
            thirdStart until paragraph.length
        )
        val selection = TextSelection(
            anchor = TextPoint(0, sentences[0].first),
            focus = TextPoint(0, sentences[2].last + 1)
        )

        val quote = selectedText(selection, listOf(paragraph))
        val visible = visibleHighlightText(selection, listOf(paragraph), listOf(sentences))

        assertEquals("First sentence. Second sentence follows. Third sentence ends here.", quote)
        assertEquals(quote, visible)
        assertEquals(countWords(quote), countWords(visible))
        assertFalse("visual line breaks must not leak into the quote", quote.contains('\n'))
    }

    @Test
    fun multiParagraphSelectionPreservesOneBlankLineBetweenRealParagraphs() {
        val paragraphs = listOf(
            "Opening words stay here.",
            "The middle paragraph carries on.",
            "The last paragraph closes the passage."
        )
        val selection = TextSelection(TextPoint(0, 0), TextPoint(2, paragraphs[2].length))

        val quote = selectedText(selection, paragraphs)
        val visible = visibleHighlightText(
            selection,
            paragraphs,
            paragraphs.map { listOf(it.indices) }
        )

        assertEquals(
            "Opening words stay here.\n\nThe middle paragraph carries on.\n\nThe last paragraph closes the passage.",
            quote
        )
        assertEquals(quote, visible)
        assertEquals(15, countWords(quote))
    }

    @Test
    fun highlightSlicesAndQuoteUseTheSameNormalizedRangeAfterHandleReversal() {
        val paragraphs = listOf("Alpha one. Beta two.", "Gamma three. Delta four.")
        val forward = TextSelection(TextPoint(0, 0), TextPoint(1, paragraphs[1].length))
        val reversed = TextSelection(forward.focus, forward.anchor)

        assertEquals(forward.start(), reversed.start())
        assertEquals(forward.end(), reversed.end())
        assertEquals(selectedText(forward, paragraphs), selectedText(reversed, paragraphs))
        assertEquals(
            selectionSlices(forward, paragraphs),
            selectionSlices(reversed, paragraphs)
        )
    }

    // ---- range normalization and handle crossing ----------------------------------

    @Test
    fun reversedAnchorsNormalizeToReadingOrder() {
        val selection = TextSelection(TextPoint(2, 9), TextPoint(0, 3))
        assertEquals(TextPoint(0, 3), selection.start())
        assertEquals(TextPoint(2, 9), selection.end())
    }

    @Test
    fun crossingTheStartHandleSwapsAnchorsWithoutCollapsing() {
        val length = { _: Int -> 40 }
        val original = TextSelection(TextPoint(0, 5), TextPoint(0, 20))
        val crossed = original.moved(true, TextPoint(0, 28), length)

        assertEquals(TextPoint(0, 20), crossed.start())
        assertEquals(TextPoint(0, 28), crossed.end())
        assertFalse(crossed.isEmpty())
    }

    @Test
    fun crossingTheEndHandleBackwardsSwapsAnchorsWithoutCollapsing() {
        val length = { _: Int -> 40 }
        val original = TextSelection(TextPoint(0, 20), TextPoint(0, 5))
        val crossed = original.moved(false, TextPoint(0, 1), length)

        assertEquals(TextPoint(0, 1), crossed.start())
        assertEquals(TextPoint(0, 20), crossed.end())
        assertFalse(crossed.isEmpty())
    }

    @Test
    fun exactCrossingKeepsOneCharacterInsteadOfEmptyingTheSelection() {
        val length = { _: Int -> 30 }
        val original = TextSelection(TextPoint(0, 10), TextPoint(0, 14))

        val anchorAtFocus = original.moved(true, TextPoint(0, 14), length)
        assertFalse(anchorAtFocus.isEmpty())
        assertTrue(anchorAtFocus.end().offset - anchorAtFocus.start().offset >= 1)

        val focusAtAnchor = original.moved(false, TextPoint(0, 10), length)
        assertFalse(focusAtAnchor.isEmpty())
        assertTrue(focusAtAnchor.end().offset - focusAtAnchor.start().offset >= 1)
    }

    @Test
    fun crossingAcrossAParagraphBoundaryStaysInsideBothParagraphs() {
        val lengths = { para: Int -> if (para == 0) 12 else 18 }
        val original = TextSelection(TextPoint(0, 4), TextPoint(1, 9))
        val crossed = original.moved(true, TextPoint(1, 15), lengths)

        assertEquals(1, crossed.start().para)
        assertEquals(1, crossed.end().para)
        assertFalse(crossed.isEmpty())
        assertNotNullRange(crossed, lengths)
    }

    @Test
    fun paragraphRangeClampsOutOfBoundsOffsetsInsteadOfThrowing() {
        val selection = TextSelection(TextPoint(0, 4), TextPoint(0, 500))
        assertEquals(4 until 12, clampedParagraphRange(selection, 0, 12))
        assertNull(clampedParagraphRange(selection, 1, 12))

        val backwards = TextSelection(TextPoint(0, 9), TextPoint(0, 9))
        assertNull(clampedParagraphRange(backwards, 0, 12))
    }

    // ---- handle clamping and bottom bar clearance ---------------------------------

    @Test
    fun leftEdgeHandleIsFullyInsideTheViewport() {
        val placement = placeHandle(
            anchorX = 0f,
            anchorY = 500f,
            viewportLeft = 0f,
            viewportTop = 80f,
            viewportRight = 480f,
            viewportBottom = 700f,
            touchSizePx = 56f,
            headRadiusPx = 11f
        )

        assertEquals(0f, placement.left, 0.001f)
        assertTrue(placement.centerX - placement.headRadius >= 0f)
        assertEquals(0f, placement.tipX, 0.001f)
        assertTrue(placement.top >= 80f)
        assertTrue(placement.top + placement.size <= 700f)
    }

    @Test
    fun rightEdgeHandleIsFullyInsideTheViewport() {
        val placement = placeHandle(
            anchorX = 480f,
            anchorY = 500f,
            viewportLeft = 0f,
            viewportTop = 80f,
            viewportRight = 480f,
            viewportBottom = 700f,
            touchSizePx = 56f,
            headRadiusPx = 11f
        )

        assertEquals(424f, placement.left, 0.001f)
        assertTrue(placement.centerX + placement.headRadius <= placement.size)
        assertEquals(placement.size, placement.tipX, 0.001f)
    }

    @Test
    fun bottomEdgeHandleIsClampedAboveTheActionBar() {
        val placement = placeHandle(
            anchorX = 120f,
            anchorY = 760f,
            viewportLeft = 0f,
            viewportTop = 80f,
            viewportRight = 480f,
            viewportBottom = 700f,
            touchSizePx = 56f,
            headRadiusPx = 11f
        )

        assertEquals(644f, placement.top, 0.001f)
        assertTrue(placement.top + placement.size <= 700f)
    }

    @Test
    fun touchTargetNeverDropsBelowAccessibilityMinimum() {
        val placement = placeHandle(20f, 300f, 0f, 80f, 320f, 600f, 56f, 11f)
        assertTrue("touch target must be at least 48px in this test density", placement.size >= 48f)
    }

    @Test
    fun narrowViewportStillProducesAValidPlacement() {
        val placement = placeHandle(10f, 100f, 0f, 0f, 30f, 40f, 56f, 11f)
        assertTrue(placement.left >= 0f)
        assertTrue(placement.top >= 0f)
        assertTrue(placement.left + placement.size <= 30f)
        assertTrue(placement.top + placement.size <= 40f)
    }

    @Test
    fun revealDeltaScrollsUpWhenTheEndHandleSitsUnderThePill() {
        val delta = selectionRevealDelta(
            start = HandleBand(200f, 250f),
            end = HandleBand(620f, 670f),
            safeTop = 100f,
            safeBottom = 640f,
            gapPx = 16f
        )
        assertEquals(670f - (640f - 16f), delta, 0.001f)
        assertTrue(delta > 0f)
    }

    @Test
    fun revealDeltaScrollsDownWhenTheStartHandleIsUnderTheTopBar() {
        val delta = selectionRevealDelta(
            start = HandleBand(60f, 110f),
            end = HandleBand(300f, 350f),
            safeTop = 100f,
            safeBottom = 640f,
            gapPx = 16f
        )
        assertTrue(delta < 0f)
    }

    @Test
    fun revealDeltaIsZeroWhileBothHandlesAreClear() {
        val delta = selectionRevealDelta(
            start = HandleBand(180f, 230f),
            end = HandleBand(500f, 550f),
            safeTop = 100f,
            safeBottom = 640f,
            gapPx = 16f
        )
        assertEquals(0f, delta, 0.001f)
    }

    @Test
    fun revealDeltaPrefersTheLowerHandleWhenTheSelectionIsTallerThanTheViewport() {
        val delta = selectionRevealDelta(
            start = HandleBand(40f, 90f),
            end = HandleBand(620f, 680f),
            safeTop = 100f,
            safeBottom = 640f,
            gapPx = 16f
        )
        assertTrue(delta > 0f)
    }

    // ---- clean quote assembly ------------------------------------------------------

    @Test
    fun sourceLineBreaksAndRepeatedSpacesBecomeSingleSpaces() {
        val source = "Mrs.\nMacauley   argued\u00A0the case."
        val selection = TextSelection(TextPoint(0, 0), TextPoint(0, source.length))
        assertEquals("Mrs. Macauley argued the case.", selectedText(selection, listOf(source)))
    }

    @Test
    fun sceneBreakParagraphsAreSkippedWithoutLeavingExtraBlankLines() {
        val paragraphs = listOf(
            "Before the break.",
            "• • •",
            "After the break."
        )
        val selection = TextSelection(TextPoint(0, 0), TextPoint(2, paragraphs[2].length))
        assertEquals(
            "Before the break.\n\nAfter the break.",
            selectedText(selection, paragraphs, setOf(1))
        )
    }

    @Test
    fun illustrationRowsNeverContributeTextBecauseOnlyParagraphsAreSliced() {
        val paragraphs = listOf("Text before plate.", "Text after plate.")
        val selection = TextSelection(TextPoint(0, 0), TextPoint(1, paragraphs[1].length))
        val quote = selectedText(selection, paragraphs)
        assertEquals("Text before plate.\n\nText after plate.", quote)
        assertFalse(quote.contains("Illustration"))
    }

    @Test
    fun singleWordSelectionKeepsTheWordAndTheCount() {
        val selection = TextSelection(TextPoint(0, 6), TextPoint(0, 11))
        assertEquals("world", selectedText(selection, listOf("Hello world again")))
        assertEquals(1, countWords(selectedText(selection, listOf("Hello world again"))))
    }

    @Test
    fun trailingAndLeadingWhitespaceIsTrimmed() {
        val selection = TextSelection(TextPoint(0, 0), TextPoint(0, 20))
        assertEquals("trimmed words", selectedText(selection, listOf("   trimmed   words  ")))
    }

    @Test
    fun chapterBoundarySelectionStopsAtTheLastRealParagraph() {
        val paragraphs = listOf("First.", "Second.")
        val selection = TextSelection(TextPoint(0, 0), TextPoint(99, 99))
        assertEquals("First.\n\nSecond.", selectedText(selection, paragraphs))
    }

    @Test
    fun emptyAndDegenerateSelectionsProduceAnEmptyQuote() {
        val paragraphs = listOf("Words here.", "")
        val empty = TextSelection(TextPoint(0, 3), TextPoint(0, 3))
        assertEquals("", selectedText(empty, paragraphs))
        assertEquals(0, countWords(""))

        val blankParagraph = TextSelection(TextPoint(1, 0), TextPoint(1, 0))
        assertEquals("", selectedText(blankParagraph, paragraphs))
    }

    @Test
    fun wordCountMatchesTheQuoteForEveryParagraphShape() {
        val paragraphs = listOf(
            "One two three.",
            "  four\t five  ",
            "six\nseven"
        )
        val selection = TextSelection(TextPoint(0, 0), TextPoint(2, paragraphs[2].length))
        val quote = selectedText(selection, paragraphs)
        assertEquals("One two three.\n\nfour five\n\nsix seven", quote)
        assertEquals(7, countWords(quote))
    }

    // ---- smooth edge auto-scroll ---------------------------------------------------

    @Test
    fun edgeScrollIsZeroAwayFromTheEdges() {
        assertEquals(
            0f,
            selectionEdgeScrollStep(400f, 100f, 700f, 96f, 18f),
            0.001f
        )
    }

    @Test
    fun edgeScrollIsNegativeAtTheTopAndPositiveAtTheBottom() {
        assertTrue(selectionEdgeScrollStep(20f, 100f, 700f, 96f, 18f) < 0f)
        assertTrue(selectionEdgeScrollStep(780f, 100f, 700f, 96f, 18f) > 0f)
    }

    @Test
    fun edgeScrollGrowsProportionallyTowardsTheBoundary() {
        val near = selectionEdgeScrollStep(180f, 100f, 700f, 96f, 18f)
        val far = selectionEdgeScrollStep(110f, 100f, 700f, 96f, 18f)
        assertTrue(far < near)
        assertTrue(far >= -18f)
    }

    // ---- helpers -------------------------------------------------------------------

    private fun assertNotNullRange(selection: TextSelection, lengths: (Int) -> Int) {
        val slice = clampedParagraphRange(
            selection,
            selection.start().para,
            lengths(selection.start().para)
        )
        assertTrue(slice != null && !slice.isEmpty())
    }
}

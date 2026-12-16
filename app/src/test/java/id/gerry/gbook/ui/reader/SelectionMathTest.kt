package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * v1.4.5 tap-to-select sentences.
 *
 * There are no character cursors and no drag handles: a quote is one contiguous range of global
 * sentence indexes. These tests cover the complete tap state machine and the single quote
 * assembler used by the word count, Copy and the v1.4.0 editorial share cards.
 */
class SelectionMathTest {

    private fun indexOf(vararg paragraphs: String): SentenceIndex = buildSentenceIndex(paragraphs.toList())

    // ---- enter and leave quote mode ------------------------------------------------

    @Test
    fun longPressSelectsExactlyOneWholeSentence() {
        val selection = SentenceSelection(4, 4)
        assertEquals(4, selection.start)
        assertEquals(4, selection.end)
        assertEquals(1, selection.sentenceCount)
        assertEquals(true, selection.isSingle)
    }

    @Test
    fun tapOnOnlySelectedSentenceExitsQuoteMode() {
        assertNull(SentenceSelectionMath.tap(SentenceSelection(2, 2), 2))
    }

    @Test
    fun invalidRangeIsRejected() {
        var rejected = false
        try {
            SentenceSelection(4, 2)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertEquals(true, rejected)
    }

    @Test
    fun negativeTapCannotMoveTheRangeOutOfBounds() {
        val current = SentenceSelection(3, 5)
        assertEquals(current, SentenceSelectionMath.tap(current, -1))
    }

    // ---- expand ---------------------------------------------------------------------

    @Test
    fun tappingAfterEndExtendsEnd() {
        assertEquals(
            SentenceSelection(2, 7),
            SentenceSelectionMath.tap(SentenceSelection(2, 4), 7)
        )
    }

    @Test
    fun tappingBeforeStartExtendsStart() {
        assertEquals(
            SentenceSelection(0, 4),
            SentenceSelectionMath.tap(SentenceSelection(2, 4), 0)
        )
    }

    @Test
    fun tappingBeyondASingleSelectedSentenceExtendsTheRange() {
        assertEquals(
            SentenceSelection(2, 9),
            SentenceSelectionMath.tap(SentenceSelection(2, 2), 9)
        )
        assertEquals(
            SentenceSelection(0, 2),
            SentenceSelectionMath.tap(SentenceSelection(2, 2), 0)
        )
    }

    // ---- shrink ---------------------------------------------------------------------

    @Test
    fun tappingStartShrinksStartByOne() {
        assertEquals(
            SentenceSelection(3, 6),
            SentenceSelectionMath.tap(SentenceSelection(2, 6), 2)
        )
    }

    @Test
    fun tappingEndShrinksEndByOne() {
        assertEquals(
            SentenceSelection(2, 5),
            SentenceSelectionMath.tap(SentenceSelection(2, 6), 6)
        )
    }

    @Test
    fun twoSentenceRangeShrinksToOneOnEitherEnd() {
        assertEquals(
            SentenceSelection(4, 4),
            SentenceSelectionMath.tap(SentenceSelection(3, 4), 3)
        )
        assertEquals(
            SentenceSelection(3, 3),
            SentenceSelectionMath.tap(SentenceSelection(3, 4), 4)
        )
    }

    @Test
    fun tappingInsideMovesTheCloserBoundary() {
        // Range 2..8, tap 3: distance 1 from start vs 5 from end -> start moves.
        assertEquals(
            SentenceSelection(3, 8),
            SentenceSelectionMath.tap(SentenceSelection(2, 8), 3)
        )
        // Range 2..8, tap 7: distance 5 from start vs 1 from end -> end moves.
        assertEquals(
            SentenceSelection(2, 7),
            SentenceSelectionMath.tap(SentenceSelection(2, 8), 7)
        )
        // Exact middle is a tie; the start boundary wins consistently.
        assertEquals(
            SentenceSelection(5, 8),
            SentenceSelectionMath.tap(SentenceSelection(2, 8), 5)
        )
    }

    // ---- per-paragraph highlight ----------------------------------------------------

    @Test
    fun paragraphRangeIntersectsOnlyTheSelectedSentences() {
        val selection = SentenceSelection(1, 5)
        assertEquals(1..2, SentenceSelectionMath.paragraphRange(selection, 0..2))
        assertEquals(3..5, SentenceSelectionMath.paragraphRange(selection, 3..7))
        assertNull(SentenceSelectionMath.paragraphRange(selection, 6..9))
        assertNull(SentenceSelectionMath.paragraphRange(selection, IntRange.EMPTY))
    }

    // ---- one quote source of truth --------------------------------------------------

    @Test
    fun sentencesInTheSameParagraphAreJoinedWithOneSpace() {
        val index = indexOf("First one. Second two. Third three.")
        assertEquals(3, index.size)
        assertEquals(
            "First one. Second two. Third three.",
            sentenceQuote(SentenceSelection(0, 2), index)
        )
    }

    @Test
    fun sentencesFromDifferentParagraphsKeepTheBlankLine() {
        val index = indexOf("First one. Second two.", "Third three. Fourth four.")
        assertEquals(
            "First one. Second two.\n\nThird three. Fourth four.",
            sentenceQuote(SentenceSelection(0, 3), index)
        )
    }

    @Test
    fun partialMultiParagraphSelectionStartsAndEndsInsideParagraphs() {
        val index = indexOf("First one. Second two.", "Third three. Fourth four.")
        assertEquals(
            "Second two.\n\nThird three.",
            sentenceQuote(SentenceSelection(1, 2), index)
        )
    }

    @Test
    fun blankSentencesAreSkippedWithoutLeavingDoubleSeparators() {
        val index = SentenceIndex(
            listOf(
                Sentence(0, "First one.", 0, 10),
                Sentence(0, "   ", 11, 14),
                Sentence(1, "Second two.", 15, 26)
            )
        )
        assertEquals(
            "First one.\n\nSecond two.",
            sentenceQuote(SentenceSelection(0, 2), index)
        )
    }

    @Test
    fun staleSelectionNeverAddressesAnotherBooksSentences() {
        val index = indexOf("Only sentence.")
        assertEquals("", sentenceQuote(SentenceSelection(4, 4), index))
    }

    @Test
    fun wordCountMatchesTheExactQuoteText() {
        assertEquals(0, countWords(""))
        assertEquals(1, countWords("one"))
        assertEquals(3, countWords("one  two\n\nthree"))
        assertEquals(4, countWords("First one. Second two."))
    }
}

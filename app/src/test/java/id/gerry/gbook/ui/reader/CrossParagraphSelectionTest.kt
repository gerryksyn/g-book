package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Multi-paragraph quotes in the sentence-selection model.
 *
 * The old character-handle implementation lost the highlight when the starting paragraph was
 * recycled offscreen. Here a quote is a global sentence range, so a row only needs its own
 * sentence indexes to paint exactly the right lines — no geometry from any other row.
 */
class CrossParagraphSelectionTest {

    private val paragraphs = listOf(
        "First one. Second two.",
        "Third three. Fourth four.",
        "Fifth five. Sixth six."
    )
    private val index = buildSentenceIndex(paragraphs)

    @Test
    fun globalIndexesAreOrderedAcrossParagraphs() {
        assertEquals(6, index.size)
        assertEquals(0, index.firstSentenceOf(0))
        assertEquals(2, index.firstSentenceOf(1))
        assertEquals(4, index.firstSentenceOf(2))
    }

    @Test
    fun expandingThroughParagraphsKeepsOneContiguousRange() {
        var selection = SentenceSelection(0, 0)
        selection = SentenceSelectionMath.tap(selection, 1)!! // same paragraph
        selection = SentenceSelectionMath.tap(selection, 3)!! // next paragraph
        selection = SentenceSelectionMath.tap(selection, 5)!! // third paragraph
        assertEquals(SentenceSelection(0, 5), selection)
        assertEquals(
            paragraphs.joinToString("\n\n"),
            sentenceQuote(selection, index)
        )
        assertEquals(12, countWords(sentenceQuote(selection, index)))
    }

    @Test
    fun trimmingFromTheEndDoesNotTouchTheStartingParagraph() {
        var selection = SentenceSelection(0, 5)
        selection = SentenceSelectionMath.tap(selection, 5)!!
        assertEquals(SentenceSelection(0, 4), selection)
        assertEquals(
            "First one. Second two.\n\nThird three. Fourth four.\n\nFifth five.",
            sentenceQuote(selection, index)
        )
    }

    @Test
    fun offscreenParagraphStillFindsItsSliceOfTheQuote() {
        val selection = SentenceSelection(0, 5)
        assertEquals(0..1, SentenceSelectionMath.paragraphRange(selection, index.sentenceRangeOf(0)))
        assertEquals(2..3, SentenceSelectionMath.paragraphRange(selection, index.sentenceRangeOf(1)))
        assertEquals(4..5, SentenceSelectionMath.paragraphRange(selection, index.sentenceRangeOf(2)))
    }

    @Test
    fun untouchedParagraphHasNoHighlight() {
        assertNull(
            SentenceSelectionMath.paragraphRange(
                SentenceSelection(0, 1),
                index.sentenceRangeOf(2)
            )
        )
    }

    @Test
    fun highlightCoversWholeSentenceLinesInTheDisplayText() {
        val para = paragraphs[1]
        val ranges = TextSentences.ranges(para)
        val lines = SentenceLineLayout.of(para, ranges)
        val global = index.firstSentenceOf(1)
        val selected = SentenceSelectionMath.paragraphRange(
            SentenceSelection(global + 1, global + 1),
            index.sentenceRangeOf(1)
        )!!
        val paragraphSentences = ranges.mapIndexed { i, range -> (global + i) to range }
        val display = resolveSelectionDisplayRange(selected, paragraphSentences, lines)!!
        assertEquals("Fourth four.", lines.text.substring(display))
    }
}

package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Paragraph boundaries are computed before sentence boundaries, so an abbreviation split here
 * would reach the reader as two paragraphs even with a perfect sentence tokenizer. These tests
 * keep both stages on the same shared boundary rules.
 */
class ParsedTextTest {

    @Test
    fun anAbbreviationDoesNotStartANewParagraph() {
        val text = "Mrs.\nMacauley was waiting. She held a letter."

        assertEquals(listOf(text), splitParagraphs(text))
        assertEquals(listOf("Mrs.\u00A0Macauley left."), splitParagraphs("Mrs.\u00A0Macauley left."))
        assertEquals(listOf("Prof.&nbsp;Bakri arrived."), splitParagraphs("Prof.&nbsp;Bakri arrived."))
        assertEquals(listOf("Dr.<br>Siti masuk."), splitParagraphs("Dr.<br>Siti masuk."))
    }

    @Test
    fun aRealSentenceBreakAtANewlineStillStartsAParagraph() {
        assertEquals(
            listOf("Mrs. Hale arrived.", "She carried a letter.", "Then she left."),
            splitParagraphs("Mrs. Hale arrived.\nShe carried a letter.\nThen she left.")
        )
    }

    @Test
    fun blankLinesAlwaysSplitParagraphs() {
        assertEquals(
            listOf("First paragraph.", "Second paragraph."),
            splitParagraphs("First paragraph.\n\nSecond paragraph.")
        )
    }

    @Test
    fun paragraphRangesAddressTheOriginalText() {
        val text = "Chapter One\n\nMrs.\nMacauley left. She stayed."

        val ranges = paragraphRanges(text)

        assertEquals(2, ranges.size)
        assertEquals("Chapter One", text.substring(ranges[0]))
        assertEquals("Mrs.\nMacauley left. She stayed.", text.substring(ranges[1]))
    }

    @Test
    fun oldParagraphIndexesRemapOntoMergedParagraphs() {
        val text = "Mrs.\nMacauley was waiting. She carried it. Then she left."
        val oldRanges = legacyParagraphRanges(text)
        val newRanges = paragraphRanges(text)

        assertEquals(4, oldRanges.size)
        assertEquals(1, newRanges.size)
        assertEquals(0, oldRanges.indexOfFirst { text.substring(it).startsWith("Mrs.") })
        for (oldIndex in oldRanges.indices) {
            assertEquals(0, mapParagraphIndex(oldIndex, oldRanges, newRanges))
        }
    }

    @Test
    fun unchangedParagraphIndexesStayUnchanged() {
        val text = "Anna arrived.\nShe carried a letter.\nThen she left."
        val oldRanges = legacyParagraphRanges(text)
        val newRanges = paragraphRanges(text)

        assertEquals(oldRanges, newRanges)
        oldRanges.indices.forEach { index ->
            assertEquals(index, mapParagraphIndex(index, oldRanges, newRanges))
        }
    }
}

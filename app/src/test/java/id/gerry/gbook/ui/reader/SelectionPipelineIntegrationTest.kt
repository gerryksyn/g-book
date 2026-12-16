package id.gerry.gbook.ui.reader

import id.gerry.gbook.ParagraphStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * End-to-end JVM regression for the sentence-selection pipeline.
 *
 * It uses the same tokenizer, line layout, tap math and quote assembler as the reader, with no
 * mocks: a quote must agree with the visible purple lines, the word count and the copied text.
 * All text here is invented test data; no book or review text is stored in the repository.
 */
class SelectionPipelineIntegrationTest {

    private val chapter = listOf(
        "The first paragraph opens here. It carries another sentence. And a final one closes it.",
        "The second paragraph begins. Its second sentence follows.",
        "",
        "A closing paragraph ends the chapter."
    )

    private val index = buildSentenceIndex(chapter)

    @Test
    fun tokenizerKeepsSentenceOrderAcrossEmptyParagraphs() {
        assertEquals(6, index.size)
        assertEquals(0, index.firstSentenceOf(0))
        assertEquals(3, index.firstSentenceOf(1))
        assertEquals(-1, index.firstSentenceOf(2))
        assertEquals(5, index.firstSentenceOf(3))
        assertEquals(5, index.firstSentenceAtOrAfter(2))
    }

    @Test
    fun quoteFromFirstSentenceThroughLastKeepsParagraphStructure() {
        val quote = sentenceQuote(SentenceSelection(0, 5), index)
        assertEquals(true, quote.contains("closes it.\n\nThe second paragraph begins."))
        assertEquals(true, quote.contains("follows.\n\nA closing paragraph ends the chapter."))
        assertEquals(29, countWords(quote))
    }

    @Test
    fun eachHighlightedLineMatchesOneSelectedSentence() {
        val para = chapter[0]
        val ranges = TextSentences.ranges(para)
        val lines = SentenceLineLayout.of(para, ranges)
        val globalHead = index.firstSentenceOf(0)
        val paragraphSentences = ranges.mapIndexed { i, range -> (globalHead + i) to range }

        val first = resolveSelectionDisplayRange(
            SentenceSelectionMath.paragraphRange(
                SentenceSelection(globalHead, globalHead),
                index.sentenceRangeOf(0)
            ),
            paragraphSentences,
            lines
        )!!
        assertEquals("The first paragraph opens here.", lines.text.substring(first))

        val third = resolveSelectionDisplayRange(
            SentenceSelectionMath.paragraphRange(
                SentenceSelection(globalHead + 2, globalHead + 2),
                index.sentenceRangeOf(0)
            ),
            paragraphSentences,
            lines
        )!!
        assertEquals("And a final one closes it.", lines.text.substring(third))
    }

    @Test
    fun fullRangeHighlightSpansEveryLineOfTheParagraph() {
        val para = chapter[0]
        val ranges = TextSentences.ranges(para)
        val lines = SentenceLineLayout.of(para, ranges)
        val globalHead = index.firstSentenceOf(0)
        val paragraphSentences = ranges.mapIndexed { i, range -> (globalHead + i) to range }
        val display = resolveSelectionDisplayRange(
            SentenceSelectionMath.paragraphRange(
                SentenceSelection(globalHead, globalHead + 2),
                index.sentenceRangeOf(0)
            ),
            paragraphSentences,
            lines
        )!!
        assertEquals(lines.text, lines.text.substring(display))
    }

    @Test
    fun tapsStaySafeOnEmptyAndOutOfRangeParagraphs() {
        assertNull(SentenceSelectionMath.paragraphRange(SentenceSelection(0, 5), IntRange.EMPTY))
        assertEquals(-1, index.firstSentenceOf(99))
        assertEquals(-1, index.firstSentenceAtOrAfter(99))
        assertEquals(true, index.sentenceRangeOf(99).isEmpty())
    }

    @Test
    fun singleCharacterHeadingsRemainAddressable() {
        // v1.4.3 preserved I/V/X on the page and in the sentence index. A tap on those lines must
        // never produce an invalid range or an out-of-bounds quote.
        val headings = buildSentenceIndex(listOf("I", "V", "X"))
        assertEquals(3, headings.size)
        assertEquals("I", headings.sentences[0].text)
        assertEquals("V", headings.sentences[1].text)
        assertEquals("X", headings.sentences[2].text)
        assertEquals("I\n\nV\n\nX", sentenceQuote(SentenceSelection(0, 2), headings))
    }

    @Test
    fun sceneBreakSentencesAreExcludedFromQuoteIndexes() {
        val withBreak = buildSentenceIndex(
            listOf("One. Two.", "---", "Three."),
            listOf(ParagraphStyle.BODY, ParagraphStyle.SCENE_BREAK, ParagraphStyle.BODY)
        )
        assertEquals(3, withBreak.size)
        assertEquals(0, withBreak.firstSentenceOf(0))
        assertEquals(-1, withBreak.firstSentenceOf(1))
        assertEquals(2, withBreak.firstSentenceOf(2))
        assertEquals("One. Two.\n\nThree.", sentenceQuote(SentenceSelection(0, 2), withBreak))
    }
}

package id.gerry.gbook

import id.gerry.gbook.ui.reader.SentenceIndex
import id.gerry.gbook.ui.reader.buildSentenceIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reading page and the TTS engine both depend on [SentenceIndex]'s lookups.
 *
 * The index was rewritten from linear scans to hash-map lookups (see the 9th pass) because the
 * reading page called `firstSentenceOf` once per visible paragraph on every recomposition, and
 * each call had walked every sentence in the book.
 *
 * These tests pin the behaviour so the optimisation cannot silently change what the reader hears
 * or where playback starts.
 */
class SentenceIndexTest {

    private fun indexOf(vararg paragraphs: String): SentenceIndex =
        buildSentenceIndex(paragraphs.toList())

    @Test
    fun findsTheFirstSentenceOfEachParagraph() {
        val index = indexOf("First one. Second one.", "Third.", "Fourth here.")

        assertEquals(0, index.firstSentenceOf(0))
        assertEquals(2, index.firstSentenceOf(1))
        assertEquals(3, index.firstSentenceOf(2))
    }

    @Test
    fun reportsMinusOneForAParagraphWithNoSentences() {
        val index = indexOf("First.", "   ", "Third.")

        // A blank paragraph contributes no sentences.
        assertEquals(-1, index.firstSentenceOf(1))
        assertEquals(-1, index.lastSentenceOf(1))
    }

    @Test
    fun findsTheLastSentenceOfEachParagraph() {
        val index = indexOf("One. Two. Three.", "Four.")

        // Paragraph 0 holds sentences 0, 1 and 2; paragraph 1 holds sentence 3.
        assertEquals(0, index.firstSentenceOf(0))
        assertEquals(2, index.lastSentenceOf(0))
        assertEquals(3, index.firstSentenceOf(1))
        assertEquals(3, index.lastSentenceOf(1))
    }

    @Test
    fun findsTheFirstSentenceAtOrAfterAParagraph() {
        val index = indexOf("One. Two.", "Three.", "Four.")

        assertEquals(0, index.firstSentenceAtOrAfter(0))
        assertEquals(2, index.firstSentenceAtOrAfter(1))
        assertEquals(3, index.firstSentenceAtOrAfter(2))
    }

    @Test
    fun firstSentenceAtOrAfterSkipsEmptyParagraphs() {
        // Paragraph 1 is blank, so the next real sentence is paragraph 2's.
        val index = indexOf("One.", "  ", "Three.")

        assertEquals(1, index.firstSentenceAtOrAfter(1))
    }

    @Test
    fun firstSentenceAtOrAfterReturnsMinusOnePastTheEnd() {
        val index = indexOf("One.", "Two.")

        assertEquals(-1, index.firstSentenceAtOrAfter(5))
    }

    @Test
    fun sentenceRangeOfReturnsExactlyThatParagraphsSentences() {
        val index = indexOf("One. Two. Three.", "Four.", "Five. Six.")

        assertEquals(0..2, index.sentenceRangeOf(0))
        assertEquals(3..3, index.sentenceRangeOf(1))
        assertEquals(4..5, index.sentenceRangeOf(2))
    }

    @Test
    fun sentenceRangeOfIsEmptyForAParagraphWithNoSentences() {
        val index = indexOf("One.", "  ", "Three.")

        assertTrue(index.sentenceRangeOf(1).isEmpty())
    }

    @Test
    fun sentenceRangeOfIsEmptyForAnUnknownParagraph() {
        val index = indexOf("One.")

        assertTrue(index.sentenceRangeOf(99).isEmpty())
    }

    @Test
    fun rangeSentencesAllBelongToTheRequestedParagraph() {
        val index = indexOf("One. Two.", "Three. Four. Five.", "Six.")
        val paragraph = 1

        val texts = index.sentenceRangeOf(paragraph).map { index.sentences[it].text }

        assertEquals(listOf("Three.", "Four.", "Five."), texts)
    }

    @Test
    fun handlesAnEmptyBook() {
        val index = SentenceIndex(emptyList())

        assertEquals(0, index.size)
        assertEquals(-1, index.firstSentenceOf(0))
        assertEquals(-1, index.firstSentenceAtOrAfter(0))
        assertTrue(index.sentenceRangeOf(0).isEmpty())
    }
}

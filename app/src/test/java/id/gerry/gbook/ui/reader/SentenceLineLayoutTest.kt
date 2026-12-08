package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reading page draws one sentence per line. These tests pin the two properties that matter:
 * every sentence starts a line, and the display text can still be addressed with the original
 * paragraph offsets that TTS, selection and sharing all use.
 */
class SentenceLineLayoutTest {

    /** Sentence ranges exactly as the reader builds them: straight from the tokenizer. */
    private fun ranges(paragraph: String): List<IntRange> = TextSentences.ranges(paragraph)

    @Test
    fun `every sentence starts on its own line`() {
        val paragraph = "She stared at me. I waited. Then she spoke."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        assertEquals("She stared at me.\nI waited.\nThen she spoke.", lines.text)
    }

    @Test
    fun `each sentence range begins at the start of a line`() {
        val paragraph = "Professor Diomedes, he had agreed to it. So it was up to you. What do you think?"
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        for (range in ranges(paragraph)) {
            val display = lines.displayRange(range.first, range.last + 1)
            assertNotNull(display)
            val start = display!!.first
            assertTrue(
                "sentence at $start does not begin a line",
                start == 0 || lines.text[start - 1] == '\n'
            )
        }
    }

    @Test
    fun `offsets round trip through the display text`() {
        val paragraph = "First sentence here. Second one! Third? Yes."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        for (offset in paragraph.indices) {
            if (paragraph[offset].isWhitespace()) continue
            val display = lines.displayOffset(offset)
            assertEquals(paragraph[offset], lines.text[display])
            assertEquals(offset, lines.originalOffset(display))
        }
    }

    @Test
    fun `display length and mapping agree`() {
        val paragraph = "One. Two. Three."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        // Each single space between sentences becomes a single line break, so the string keeps
        // its length while gaining the structure the page needs.
        assertEquals("One.\nTwo.\nThree.", lines.text)
        assertEquals(paragraph.length, lines.length)
        assertEquals(paragraph.length, lines.originalOffset(lines.length))
    }

    @Test
    fun `a single sentence paragraph is left exactly as authored`() {
        val paragraph = "It was a small movement."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        assertEquals(paragraph, lines.text)
    }

    @Test
    fun `a paragraph with no sentences is left exactly as authored`() {
        val paragraph = "Chapter One"
        val lines = SentenceLineLayout.of(paragraph, emptyList())

        assertEquals(paragraph, lines.text)
        assertEquals(0, lines.displayOffset(0))
        assertEquals(paragraph.length, lines.originalOffset(paragraph.length))
    }

    @Test
    fun `text before the first sentence is never dropped`() {
        val paragraph = "A fragment without punctuation. The real sentence starts here."
        val sentence = paragraph.indexOf("The real sentence")
        val lines = SentenceLineLayout.of(paragraph, listOf(sentence until paragraph.length))

        assertTrue(lines.text.contains("A fragment without punctuation."))
        assertEquals(paragraph.length, lines.originalOffset(lines.length))
    }

    @Test
    fun `an empty range has no display range`() {
        val paragraph = "One. Two."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        assertNull(lines.displayRange(4, 4))
    }

    @Test
    fun `an empty paragraph stays empty`() {
        val lines = SentenceLineLayout.of("", emptyList())

        assertEquals("", lines.text)
        assertEquals(0, lines.length)
    }

    @Test
    fun `a hard wrapped line inside a sentence does not break the page`() {
        // What a plain TXT or a hard-wrapped EPUB actually contains. The tokenizer keeps this as
        // one sentence; the page must not turn the source newline into a visible break, or the
        // reader shows "Mrs." alone on a line again.
        val paragraph = "Mrs.\r\nMacauley was waiting. She held a letter."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        assertEquals("Mrs. Macauley was waiting.\nShe held a letter.", lines.text)
    }

    @Test
    fun `every whitespace flavour inside a sentence becomes one space`() {
        val paragraph = "Dr.\u00A0Siti\tmasuk. Then she sat."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        assertEquals("Dr. Siti masuk.\nThen she sat.", lines.text)
    }

    @Test
    fun `offsets still address the original text after collapsing`() {
        val paragraph = "Mrs.\r\nMacauley was waiting. She held a letter."
        val lines = SentenceLineLayout.of(paragraph, ranges(paragraph))

        for (offset in paragraph.indices) {
            if (paragraph[offset].isWhitespace()) continue
            val display = lines.displayOffset(offset)
            assertEquals(paragraph[offset], lines.text[display])
            assertEquals(offset, lines.originalOffset(display))
        }
        assertEquals(paragraph.length, lines.originalOffset(lines.length))
    }

    @Test
    fun `a sentence highlight covers one continuous display range`() {
        val paragraph = "Mrs.\r\nMacauley was waiting. She held a letter."
        val sentences = ranges(paragraph)
        val lines = SentenceLineLayout.of(paragraph, sentences)

        val first = lines.displayRange(sentences[0].first, sentences[0].last + 1)
        assertNotNull(first)
        assertEquals("Mrs. Macauley was waiting.", lines.text.substring(first!!))
        assertTrue("highlight should not contain a line break", !lines.text.substring(first).contains('\n'))
    }
}

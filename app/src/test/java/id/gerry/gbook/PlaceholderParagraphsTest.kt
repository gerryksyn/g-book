package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The placeholder rule, and the index remap that lets an already-imported book be cleaned.
 *
 * The remap matters as much as the filter: the stored reading position, the chapter boundaries
 * and the illustration anchors are all paragraph indexes, so removing a line has to move them
 * onto the paragraph that took its place or the reader reopens in the wrong place.
 */
class PlaceholderParagraphsTest {

    @Test
    fun `converter fallbacks are placeholders`() {
        listOf(
            "Unknown",
            "  unknown  ",
            "UNKNOWN",
            "Unknown.",
            "[Unknown]",
            "“Unknown”",
            "Unknown image",
            "Illustration",
            "divider.png",
            "Images/divider.png"
        ).forEach { value ->
            assertTrue("\"$value\" should be a placeholder", PlaceholderParagraphs.isPlaceholder(value))
        }
    }

    @Test
    fun `real prose is never a placeholder`() {
        listOf(
            "",
            "   ",
            "The unknown soldier",
            "Unknown to me, she left before dawn.",
            "Chapter One",
            "A map of the estate",
            "The illustration on the facing page shows the estate."
        ).forEach { value ->
            assertFalse("\"$value\" must survive", PlaceholderParagraphs.isPlaceholder(value))
        }
    }

    @Test
    fun `cleaning removes placeholder lines and keeps the prose around them`() {
        val cleaned = PlaceholderParagraphs.clean("One.\n\nUnknown\n\nTwo.\n\nUnknown\n\nThree.")

        assertEquals(2, cleaned.removed)
        assertEquals("One.\n\nTwo.\n\nThree.", cleaned.text)
        assertEquals(5, cleaned.paragraphs)
    }

    @Test
    fun `every stored index lands on the paragraph that replaced it`() {
        val cleaned = PlaceholderParagraphs.clean("One.\n\nUnknown\n\nTwo.\n\nUnknown\n\nThree.")

        assertEquals(0, cleaned.index(0)) // "One."
        assertEquals(1, cleaned.index(1)) // the dropped line, now "Two."
        assertEquals(1, cleaned.index(2)) // "Two."
        assertEquals(2, cleaned.index(3)) // the dropped line, now "Three."
        assertEquals(2, cleaned.index(4)) // "Three."
        // An index past the end (an illustration anchored at the end of the book) stays at the end.
        assertEquals(2, cleaned.index(9))
    }

    @Test
    fun `a clean book is returned untouched so a repeated run is a no-op`() {
        val text = "One.\n\nTwo.\n\nThree."
        val cleaned = PlaceholderParagraphs.clean(text)

        assertEquals(0, cleaned.removed)
        assertEquals(text, cleaned.text)
        assertEquals(0, cleaned.index(0))
        assertEquals(2, cleaned.index(2))
    }

    @Test
    fun `a book of nothing but placeholders is left alone`() {
        val text = "Unknown\n\nUnknown"
        val cleaned = PlaceholderParagraphs.clean(text)

        assertEquals(0, cleaned.removed)
        assertEquals(text, cleaned.text)
    }

    @Test
    fun `a description that is only a fallback is dropped`() {
        assertEquals("", PlaceholderParagraphs.sanitizeAlt("Unknown"))
        assertEquals("", PlaceholderParagraphs.sanitizeAlt(null))
        assertEquals("A map of the estate", PlaceholderParagraphs.sanitizeAlt(" A map of the estate "))
    }
}

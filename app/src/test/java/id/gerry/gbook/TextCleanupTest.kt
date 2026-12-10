package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one-time library repair for books imported before the Jsoup extractor.
 *
 * The text file is rewritten, so the index map is as important as the text itself: it is what
 * keeps the saved reading position, the chapter boundaries and the illustration anchors on the
 * words they pointed at before the cleanup.
 */
class TextCleanupTest {

    private val objectCharacter = EpubText.OBJECT_REPLACEMENT

    @Test
    fun `a doubled heading and a stray object character are removed, and indexes follow`() {
        val text = listOf(
            "Imprint",
            "Imprint",
            "This ebook is free.",
            "Chapter One",
            "The house was quiet.",
            // A paragraph that was nothing but image placeholders. One character on its own is
            // never a paragraph to begin with, so the case that shifts indexes is a run of them.
            "$objectCharacter$objectCharacter",
            "The path was unknown to her."
        ).joinToString("\n\n")

        val result = TextCleanup.clean(text, setOf(0, 3))

        assertTrue(result.changed)
        assertEquals(2, result.removed)
        assertEquals(
            listOf(
                "Imprint",
                "This ebook is free.",
                "Chapter One",
                "The house was quiet.",
                "The path was unknown to her."
            ).joinToString("\n\n"),
            result.text
        )
        assertEquals(7, result.paragraphs)
        // The reading position, the chapter start and the last paragraph all still land on the
        // words they used to land on.
        assertEquals(0, result.index(0))
        assertEquals(1, result.index(2))
        assertEquals(2, result.index(3))
        assertEquals(4, result.index(6))
        // A dropped paragraph points at the paragraph that replaced it in that spot.
        assertEquals(1, result.index(1))
        assertEquals(4, result.index(5))
    }

    @Test
    fun `an object character inside a sentence is cut out without moving the paragraph`() {
        val text = "The house${objectCharacter}was quiet.\n\nShe listened."

        val result = TextCleanup.clean(text, setOf(0))

        assertTrue(result.changed)
        assertEquals(0, result.removed)
        assertEquals("The house was quiet.\n\nShe listened.", result.text)
        assertEquals(0, result.index(0))
        assertEquals(1, result.index(1))
    }

    @Test
    fun `a repeated line of dialogue is left alone`() {
        val text = listOf(
            "Chapter One",
            "\"No,\" she said.",
            "\"No,\" she said.",
            "She left."
        ).joinToString("\n\n")

        val result = TextCleanup.clean(text, setOf(0))

        assertFalse(result.changed)
        assertEquals(text, result.text)
    }

    @Test
    fun `a repeated heading far from a section start is left alone`() {
        val text = listOf(
            "Chapter One",
            "First paragraph.",
            "Second paragraph.",
            "Third paragraph.",
            "Imprint",
            "Imprint"
        ).joinToString("\n\n")

        val result = TextCleanup.clean(text, setOf(0))

        assertFalse(result.changed)
        assertEquals(text, result.text)
    }

    @Test
    fun `a clean book comes back untouched`() {
        val text = "Chapter One\n\nThe house was quiet."

        val result = TextCleanup.clean(text, setOf(0))

        assertFalse(result.changed)
        assertEquals(text, result.text)
        assertEquals(0, result.removed)
    }
}

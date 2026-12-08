package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EPUB illustration anchoring.
 *
 * The marker pass runs before the shared HTML-to-text pipeline, so these tests work on the text
 * that pipeline produces: paragraphs separated by blank lines with a private-use marker where an
 * `<img>` used to be. That keeps the test independent of Android's `Html` parser while still
 * pinning the part that decides where an image is drawn.
 */
class EpubImagesTest {

    private val open = '\uE000'
    private val close = '\uE001'

    private fun marker(index: Int) = "$open$index$close"

    @Test
    fun `an image between paragraphs anchors to the paragraph after it`() {
        val text = "Before.\n\n${marker(0)}\n\nAfter."

        val document = EpubImages.split(text)

        assertEquals(listOf("Before.", "After."), document.paragraphs)
        assertEquals(1, document.images.single().anchor)
        assertEquals(0, document.images.single().refIndex)
    }

    @Test
    fun `an image inside a paragraph splits the text at its position`() {
        val text = "The map ${marker(0)} was wrong."

        val document = EpubImages.split(text)

        assertEquals(listOf("The map", "was wrong."), document.paragraphs)
        assertEquals(1, document.images.single().anchor)
    }

    @Test
    fun `an image at the end of a document anchors past the last paragraph`() {
        val text = "Only paragraph.\n\n${marker(0)}"

        val document = EpubImages.split(text)

        assertEquals(listOf("Only paragraph."), document.paragraphs)
        assertEquals(1, document.images.single().anchor)
    }

    @Test
    fun `consecutive images keep their order on one anchor`() {
        val text = "${marker(0)}\n\n${marker(1)}\n\nText."

        val document = EpubImages.split(text)

        assertEquals(listOf("Text."), document.paragraphs)
        assertEquals(listOf(0, 1), document.images.map { it.refIndex })
        assertEquals(listOf(0, 0), document.images.map { it.anchor })
    }

    @Test
    fun `image tags are recorded with their source and description`() {
        val marked = EpubImages.mark(
            "<p>Before.</p><p><img src=\"images/plate.png\" alt=\"A diagram\"/></p><p>After.</p>"
        )

        assertEquals(1, marked.refs.size)
        assertEquals("images/plate.png", marked.refs.single().src)
        assertEquals("A diagram", marked.refs.single().alt)
        assertTrue(marked.html.contains(marker(0)))
        assertFalse(marked.html.contains("<img"))
    }

    @Test
    fun `an svg image element is recognised by its xlink href`() {
        val marked = EpubImages.mark("<svg><image xlink:href=\"figures/one.jpg\" width=\"10\"/></svg>")

        assertEquals("figures/one.jpg", marked.refs.single().src)
        assertTrue(marked.html.contains(marker(0)))
    }

    @Test
    fun `a data uri is dropped instead of becoming a marker`() {
        val marked = EpubImages.mark("<p><img src=\"data:image/png;base64,AAAA\"/></p>")

        assertTrue(marked.refs.isEmpty())
        assertFalse(marked.html.contains(marker(0)))
    }

    @Test
    fun `markers can be removed when a prefix has to be measured`() {
        val stripped = EpubImages.stripMarkers("a ${marker(3)} b")

        assertFalse(stripped.contains(open))
        assertFalse(stripped.contains(close))
        assertEquals("a   b", stripped)
    }
}

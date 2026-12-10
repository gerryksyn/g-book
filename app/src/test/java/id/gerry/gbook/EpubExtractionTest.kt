package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spurious "Unknown" lines around chapter headings.
 *
 * A converter writes a fallback description when a decorative image has none: `alt="Unknown"` on
 * a divider, or `<title>Unknown</title>` on the SVG wrapper around it. Either way the word used to
 * reach the page as an ordinary paragraph, sitting right beside the chapter heading, highlighted
 * as the reader scrolled and spoken by TTS.
 *
 * The pipeline is exercised here in the order the importer runs it: mark the images, run the
 * markup pass, turn the result into text, then split it. The platform HTML parser is not
 * available on the JVM, so [toText] stands in for the one thing it contributes to this pipeline:
 * tags disappear, their text stays.
 */
class EpubExtractionTest {

    /** The part of `Html.fromHtml` this pipeline depends on: drop tags, keep the text. */
    private fun toText(html: String): String = html
        .replace(Regex("<[^>]*>"), "")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    private fun extract(sourceHtml: String): EpubDocumentText {
        val marked = EpubImages.mark(sourceHtml)
        return EpubImages.split(toText(prepareHtml(marked.html)))
    }

    @Test
    fun `a divider with alt Unknown leaves no paragraph behind`() {
        val source = """
            <html><body>
            <h1>Chapter One</h1>
            <div class="divider"><img src="Images/divider.png" alt="Unknown"/></div>
            <p>The house was quiet.</p>
            </body></html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(listOf("Chapter One", "The house was quiet."), document.paragraphs)
        assertTrue(document.paragraphs.none { it.contains("Unknown", ignoreCase = true) })
        // The decoration still anchors to the prose that follows it.
        assertEquals(1, document.images.single().anchor)
    }

    @Test
    fun `an svg wrapper title is not read as a paragraph`() {
        val source = """
            <html><body>
            <h2>Chapter Two</h2>
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 20">
              <title>Unknown</title>
              <desc>Unknown</desc>
              <image xlink:href="Images/missing-divider.png" width="100" height="20"/>
            </svg>
            <p>It began in autumn.</p>
            </body></html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(listOf("Chapter Two", "It began in autumn."), document.paragraphs)
        assertTrue(document.paragraphs.none { it.contains("Unknown", ignoreCase = true) })
    }

    @Test
    fun `an unresolvable decorative image emits nothing at all`() {
        val source = """
            <html><body>
            <p>Before the break.</p>
            <p><img src="Images/does-not-exist.png"/></p>
            <p>After the break.</p>
            </body></html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(listOf("Before the break.", "After the break."), document.paragraphs)
    }

    @Test
    fun `a fallback description is never stored as an image description`() {
        val marked = EpubImages.mark(
            "<p><img src=\"Images/divider.png\" alt=\"Unknown\"/></p>" +
                "<p><img src=\"Images/map.png\" alt=\"A map of the estate\"/></p>"
        )

        assertEquals(2, marked.refs.size)
        assertEquals("", marked.refs[0].alt)
        assertEquals("A map of the estate", marked.refs[1].alt)
    }

    @Test
    fun `real prose that merely uses the word unknown is kept`() {
        val source = """
            <html><body>
            <h1>Chapter Three</h1>
            <p>The path was unknown to her, and she walked it anyway.</p>
            </body></html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(
            listOf("Chapter Three", "The path was unknown to her, and she walked it anyway."),
            document.paragraphs
        )
    }

    @Test
    fun `a literal placeholder paragraph between real paragraphs is dropped`() {
        // The shape left behind when an older extraction path already wrote the word into the
        // text, which is what the library cleanup has to remove.
        val document = EpubImages.split("Chapter One\n\nUnknown\n\nReal text.")

        assertEquals(listOf("Chapter One", "Real text."), document.paragraphs)
    }

    @Test
    fun `an image above a placeholder still anchors to the surviving paragraph`() {
        val text = "\uE0000\uE001\n\nUnknown\n\nReal text."

        val document = EpubImages.split(text)

        assertEquals(listOf("Real text."), document.paragraphs)
        assertEquals(0, document.images.single().anchor)
        assertFalse(document.paragraphs.any { it.contains("Unknown") })
    }
}

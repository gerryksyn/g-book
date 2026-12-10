package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Extraction of a real EPUB content document, end to end.
 *
 * The pipeline is exercised in the order the importer runs it: record the image anchors, let
 * Jsoup clean the DOM, then split the text into paragraphs. Unlike the previous suite this needs
 * no stand-in for the platform HTML parser, because the parser is Jsoup and it runs on the JVM.
 *
 * The fixtures are shaped like Standard Ebooks output, which is where both defects in this area
 * came from: a divider whose fallback description is `alt="Unknown"`, a titlepage SVG carrying
 * `<title>Unknown</title>`, and front matter that prints its section title twice.
 */
class EpubExtractionTest {

    private fun extract(sourceHtml: String): EpubDocumentText {
        val marked = EpubImages.mark(sourceHtml)
        return EpubImages.split(normalizeText(EpubText.toText(marked.html)))
    }

    private fun assertNoObjectReplacement(document: EpubDocumentText) {
        assertTrue(
            "object replacement characters must never reach a paragraph",
            document.paragraphs.none { it.contains(EpubText.OBJECT_REPLACEMENT) }
        )
        assertTrue(
            "the [OBJ] placeholder must never reach a paragraph",
            document.paragraphs.none { it.contains("[OBJ]") }
        )
    }

    @Test
    fun `a divider with alt Unknown leaves no paragraph behind`() {
        val source = """
            <?xml version="1.0" encoding="utf-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
            <head><title>Chapter One</title><style>p { margin: 0 }</style></head>
            <body>
              <section id="chapter-1" epub:type="chapter">
                <h1>Chapter One</h1>
                <div class="divider"><img src="images/divider.svg" alt="Unknown"/></div>
                <p>The house was quiet.</p>
              </section>
            </body>
            </html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(listOf("Chapter One", "The house was quiet."), document.paragraphs)
        assertTrue(document.paragraphs.none { it.contains("Unknown", ignoreCase = true) })
        assertNoObjectReplacement(document)
        // The decoration still anchors to the prose that follows it.
        assertEquals(1, document.images.single().anchor)
    }

    @Test
    fun `a titlepage svg keeps its anchor and contributes no text`() {
        val source = """
            <?xml version="1.0" encoding="utf-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:xlink="http://www.w3.org/1999/xlink">
            <head><title>Titlepage</title></head>
            <body>
              <section id="titlepage" epub:type="titlepage">
                <h1>The Long Afternoon</h1>
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" class="titlepage-illustration">
                  <title>Unknown</title>
                  <desc>Unknown</desc>
                  <image xlink:href="images/titlepage.svg" width="100" height="100"/>
                </svg>
                <p class="center">Standard Ebooks</p>
              </section>
            </body>
            </html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(listOf("The Long Afternoon", "Standard Ebooks"), document.paragraphs)
        assertNoObjectReplacement(document)
        assertTrue(document.paragraphs.none { it.contains("Unknown", ignoreCase = true) })
        // The plate is drawn above the imprint line, exactly where the SVG sat.
        assertEquals(1, document.images.single().anchor)
        assertEquals(0, document.images.single().refIndex)
    }

    @Test
    fun `an svg title alone is not read as a paragraph`() {
        val source = """
            <html><body>
            <h2>Chapter Two</h2>
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 20">
              <title>Unknown</title>
              <desc>Unknown</desc>
            </svg>
            <p>It began in autumn.</p>
            </body></html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(listOf("Chapter Two", "It began in autumn."), document.paragraphs)
        assertNoObjectReplacement(document)
    }

    @Test
    fun `a section title printed twice survives once`() {
        val source = """
            <?xml version="1.0" encoding="utf-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
            <head><title>Imprint</title></head>
            <body>
              <section id="imprint" epub:type="frontmatter">
                <h2 epub:type="title">Imprint</h2>
                <h2>Imprint</h2>
                <p>This ebook is the product of many hours of work by volunteers.</p>
                <p>It is not in the public domain.</p>
              </section>
            </body>
            </html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(
            listOf(
                "Imprint",
                "This ebook is the product of many hours of work by volunteers.",
                "It is not in the public domain."
            ),
            document.paragraphs
        )
        assertEquals(1, document.paragraphs.count { it == "Imprint" })
    }

    @Test
    fun `a repeated line of dialogue is never treated as a duplicate heading`() {
        val source = """
            <html><body>
            <p>"No," she said.</p>
            <p>"No," she said.</p>
            <p>She left without another word.</p>
            </body></html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(
            listOf("\"No,\" she said.", "\"No,\" she said.", "She left without another word."),
            document.paragraphs
        )
    }

    @Test
    fun `an unresolvable decorative image emits nothing at all`() {
        val source = """
            <html><body>
            <p>Before the break.</p>
            <p><img src="images/does-not-exist.png"/></p>
            <p>After the break.</p>
            </body></html>
        """.trimIndent()

        val document = extract(source)

        assertEquals(listOf("Before the break.", "After the break."), document.paragraphs)
        assertNoObjectReplacement(document)
    }

    @Test
    fun `a fallback description is never stored as an image description`() {
        val marked = EpubImages.mark(
            "<p><img src=\"images/divider.png\" alt=\"Unknown\"/></p>" +
                "<p><img src=\"images/map.png\" alt=\"A map of the estate\"/></p>"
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

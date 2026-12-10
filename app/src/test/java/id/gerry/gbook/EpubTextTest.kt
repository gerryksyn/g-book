package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The DOM rules behind [EpubText], tested without going through the importer.
 *
 * Each test names one rule the extractor depends on, so a change in Jsoup's parsing or in the
 * block list fails here rather than in a book on a phone.
 */
class EpubTextTest {

    @Test
    fun `block elements become separate paragraphs and inline markup does not`() {
        val html = """
            <html><body>
              <h1>Chapter One</h1>
              <p>The house was <em>very</em> quiet.</p>
              <p>She listened.</p>
            </body></html>
        """.trimIndent()

        assertEquals(
            "Chapter One\n\nThe house was very quiet.\n\nShe listened.",
            EpubText.toText(html)
        )
    }

    @Test
    fun `head scripts styles navigation and document titles never reach the text`() {
        val html = """
            <html>
            <head>
              <title>Chapter One</title>
              <style>p { margin: 0 }</style>
              <script>var x = 1;</script>
            </head>
            <body>
              <nav epub:type="toc"><ol><li><a href="#one">Chapter One</a></li></ol></nav>
              <p>Real text.</p>
            </body>
            </html>
        """.trimIndent()

        val text = EpubText.toText(html)

        assertEquals("Real text.", text)
        assertFalse(text.contains("margin"))
        assertFalse(text.contains("var x"))
    }

    @Test
    fun `entities and hard wrapping collapse into the sentence they belong to`() {
        val html = """
            <html><body>
              <p>Mrs.&nbsp;Hale arrived
                 with a letter.</p>
            </body></html>
        """.trimIndent()

        assertEquals("Mrs. Hale arrived with a letter.", EpubText.toText(html))
    }

    @Test
    fun `an object replacement character in the source is removed`() {
        val html = "<html><body><p>Before \uFFFC after.</p></body></html>"

        val text = EpubText.toText(html)

        assertFalse(text.contains(EpubText.OBJECT_REPLACEMENT))
        assertEquals("Before after.", text)
    }

    @Test
    fun `a heading is short and unpunctuated`() {
        assertTrue(EpubText.isHeadingLike("Imprint"))
        assertTrue(EpubText.isHeadingLike("Chapter 4: The Old House"))
        assertFalse(EpubText.isHeadingLike("\"No,\" she said."))
        assertFalse(EpubText.isHeadingLike("She left without another word."))
        assertFalse(EpubText.isHeadingLike("1"))
    }

    @Test
    fun `a duplicate heading is only dropped at the start of a section`() {
        val paragraphs = listOf("Imprint", "Imprint", "Prose.", "Imprint", "Imprint")

        assertEquals(listOf(1), EpubText.duplicateHeadingIndexes(paragraphs, setOf(0)))
        assertEquals(emptyList<Int>(), EpubText.duplicateHeadingIndexes(paragraphs, emptySet()))
    }

    @Test
    fun `a repeated line of dialogue is not a duplicate heading`() {
        val paragraphs = listOf("Chapter One", "\"No,\" she said.", "\"No,\" she said.")

        assertEquals(emptyList<Int>(), EpubText.duplicateHeadingIndexes(paragraphs, setOf(0)))
    }
}

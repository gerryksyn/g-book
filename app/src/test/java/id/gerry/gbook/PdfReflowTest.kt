package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PDF paragraph reconstruction.
 *
 * These cases are the exact failures a flat text dump produces on a real book: a hyphenated word
 * split across lines, every wrapped line becoming its own paragraph, a running header and a page
 * number landing in the body, and a paragraph that runs over a page break being cut in two.
 */
class PdfReflowTest {

    private val pageSize = PdfPageSize(500f, 800f)

    /** Builds lines the way the extractor reports them: top-down y, points, capture order. */
    private class Page(val index: Int = 0) {
        private val lines = mutableListOf<PdfTextLine>()
        private var order = index * 10_000

        fun line(text: String, y: Float, size: Float = 11f, width: Float = 400f, x: Float = 50f): Page {
            lines += PdfTextLine(text, index, size, x, y, width, size, order++)
            return this
        }

        fun build(): List<PdfTextLine> = lines
    }

    private fun reflow(vararg lines: PdfTextLine): PdfReflowResult =
        PdfReflow.reflow(lines.toList(), listOf(pageSize))

    @Test
    fun `a word hyphenated across two lines is rejoined`() {
        val result = reflow(
            *Page().line("The inter-", 100f, width = 460f)
                .line("national market closed.", 112f, width = 300f)
                .build().toTypedArray()
        )

        assertEquals(listOf("The international market closed."), result.paragraphs)
    }

    @Test
    fun `a compound hyphen is kept when the next part is capitalised`() {
        val result = reflow(
            *Page().line("The Anglo-", 100f, width = 460f)
                .line("Saxon chronicle survives.", 112f, width = 300f)
                .build().toTypedArray()
        )

        assertEquals(listOf("The Anglo-Saxon chronicle survives."), result.paragraphs)
    }

    @Test
    fun `hard wrapped lines become one paragraph`() {
        val result = reflow(
            *Page().line("The quick brown fox jumps over", 100f, width = 460f)
                .line("the lazy dog and keeps running", 112f, width = 460f)
                .line("until it reaches the fence.", 124f, width = 250f)
                .build().toTypedArray()
        )

        assertEquals(
            listOf("The quick brown fox jumps over the lazy dog and keeps running until it reaches the fence."),
            result.paragraphs
        )
    }

    @Test
    fun `a first line indent starts a new paragraph`() {
        val result = reflow(
            *Page().line("He closed the door behind him and waited.", 100f, width = 400f)
                .line("The room was empty.", 112f, width = 200f, x = 66f)
                .build().toTypedArray()
        )

        assertEquals(
            listOf("He closed the door behind him and waited.", "The room was empty."),
            result.paragraphs
        )
    }

    @Test
    fun `a sentence ending near the margin does not split a justified paragraph`() {
        val result = reflow(
            *Page().line("The map showed the river bending twice before it reached", 100f, width = 460f)
                .line("the sea, and someone had marked the second bend in red ink.", 112f, width = 460f)
                .line("He had seen that cross before, on a letter that arrived", 124f, width = 460f)
                .line("years ago and was put away unopened and unread.", 136f, width = 300f)
                .build().toTypedArray()
        )

        assertEquals(1, result.paragraphs.size)
        assertTrue(result.paragraphs.single().contains("red ink. He had seen"))
    }

    @Test
    fun `a paragraph continues across a page break`() {
        val first = Page(0).line("He walked to the door and", 760f, width = 460f).build()
        val second = Page(1).line("opened it slowly.", 100f, width = 300f).build()

        val result = PdfReflow.reflow(first + second, listOf(pageSize, pageSize))

        assertEquals(listOf("He walked to the door and opened it slowly."), result.paragraphs)
    }

    @Test
    fun `a repeated running header and the page number are removed`() {
        val lines = mutableListOf<PdfTextLine>()
        repeat(6) { page ->
            lines += Page(page)
                .line("THE OLD HOUSE", 20f, width = 160f)
                .line("Body text number $page continues here.", 100f, width = 300f)
                .line("${page + 1}", 780f, width = 10f)
                .build()
        }

        val result = PdfReflow.reflow(lines, List(6) { pageSize })

        assertEquals(6, result.paragraphs.size)
        assertFalse(result.paragraphs.any { it.contains("OLD HOUSE") })
        assertFalse(result.paragraphs.any { it.trim().toIntOrNull() != null })
        assertTrue(result.paragraphs.first().startsWith("Body text number 0"))
    }

    @Test
    fun `a larger line is recognised as a heading`() {
        val result = reflow(
            *Page().line("Chapter One", 100f, size = 18f, width = 150f)
                .line("It began on a Tuesday in the old house by the river.", 130f, width = 460f)
                .line("Nobody expected the letter to arrive that week.", 142f, width = 460f)
                .build().toTypedArray()
        )

        assertEquals("Chapter One", result.paragraphs.first())
        assertEquals(1, result.headings.size)
        assertEquals(0, result.headings.single().paragraphIndex)
    }

    @Test
    fun `a visible gap starts a new paragraph`() {
        val result = reflow(
            *Page().line("The first paragraph runs to the end of its line", 100f, width = 460f)
                .line("and finishes here.", 112f, width = 300f)
                .line("The second paragraph starts after a blank gap", 148f, width = 460f)
                .line("and continues normally.", 160f, width = 300f)
                .build().toTypedArray()
        )

        assertEquals(2, result.paragraphs.size)
        assertTrue(result.paragraphs[0].startsWith("The first paragraph"))
        assertTrue(result.paragraphs[1].startsWith("The second paragraph"))
    }

    @Test
    fun `a bulleted list stays one item per line`() {
        val result = reflow(
            *Page().line("The steps are:", 100f, width = 200f)
                .line("\u2022 Unpack the box.", 112f, width = 200f)
                .line("\u2022 Read the manual.", 124f, width = 200f)
                .build().toTypedArray()
        )

        assertEquals(
            listOf("The steps are:", "\u2022 Unpack the box.", "\u2022 Read the manual."),
            result.paragraphs
        )
    }

    @Test
    fun `an empty document produces no paragraphs`() {
        val result = PdfReflow.reflow(emptyList(), listOf(pageSize))

        assertTrue(result.paragraphs.isEmpty())
        assertTrue(result.headings.isEmpty())
        assertTrue(result.starts.isEmpty())
    }
}

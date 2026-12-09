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

    /**
     * Reflows pages in order.
     *
     * Takes one list per page rather than a flat `first + second`, because `first + second` on two
     * lists silently produces the string "firstsecond" when the elements are newline joined, and a
     * test that quietly concatenates its own fixture proves nothing.
     */
    private fun reflowPages(vararg pages: List<PdfTextLine>): PdfReflowResult {
        val lines = pages.flatMap { it }
        return PdfReflow.reflow(lines, List(pages.size) { pageSize })
    }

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

        val result = reflowPages(first, second)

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

    // ---- page breaks -----------------------------------------------------------------

    @Test
    fun `a table of contents entry is never merged with the first line of the story`() {
        // The real failure: a contents page whose last entry is EPILOGUE followed by its title,
        // and the story starting overleaf. The entry is short and carries no terminal
        // punctuation, so the old rule read it as a wrapped line and joined it to the prose.
        val contents = Page(0)
            .line("EPILOGUE", 300f, width = 90f)
            .line("Dear Sixth Hokage", 420f, width = 190f)
            .build()
        val story = Page(1)
            .line("Five hundred meters above the ground, a shadow", 120f, width = 460f)
            .line("crossed the moon and the village fell silent.", 132f, width = 420f)
            .build()

        val result = reflowPages(contents, story)

        assertFalse(result.paragraphs.any { it.contains("Hokage Five hundred") })
        assertTrue(result.paragraphs.any { it.startsWith("Dear Sixth Hokage") })
        assertTrue(result.paragraphs.any { it.startsWith("Five hundred meters above the ground") })
    }

    @Test
    fun `a short terminal line on a sparse last page does not continue`() {
        // The tail of a chapter: a little text low on a page that is otherwise empty, ending on a
        // line that stops cleanly short of the margin.
        val ending = Page(0)
            .line("He closed the door and said nothing more.", 560f, width = 300f)
            .line("The corridor was dark and the house was quiet.", 572f, width = 320f)
            .line("Outside, the wind moved through the garden.", 584f, width = 330f)
            .line("Then the lights went out.", 596f, width = 200f)
            .build()
        val next = Page(1)
            .line("Morning arrived without ceremony.", 120f, width = 400f)
            .build()

        val result = reflowPages(ending, next)

        assertTrue(result.paragraphs.any { it.endsWith("Then the lights went out.") })
        assertTrue(result.paragraphs.any { it == "Morning arrived without ceremony." })
    }

    @Test
    fun `a short terminal line after a full sentence starts the next page fresh`() {
        val first = Page(0)
            .line("The road climbed steeply past the last houses.", 600f, width = 460f)
            .line("Nobody spoke for a long time.", 700f, width = 210f)
            .build()
        val second = Page(1)
            .line("At the summit the wind changed.", 120f, width = 380f)
            .build()

        val result = reflowPages(first, second)

        assertTrue(result.paragraphs.any { it == "Nobody spoke for a long time." })
        assertTrue(result.paragraphs.any { it == "At the summit the wind changed." })
    }

    @Test
    fun `an all caps heading on the last line of a page is not merged forward`() {
        val first = Page(0)
            .line("The next morning brought news from the capital.", 600f, width = 460f)
            .line("PART THREE", 740f, width = 110f)
            .build()
        val second = Page(1)
            .line("Winter came early that year and stayed.", 120f, width = 430f)
            .build()

        val result = reflowPages(first, second)

        assertFalse(result.paragraphs.any { it.contains("PART THREE Winter") })
        assertTrue(result.paragraphs.any { it.contains("PART THREE") })
    }

    @Test
    fun `a running paragraph still joins across a full page`() {
        // The counterpart guard: ordinary prose that fills its page must keep merging, otherwise
        // every page break would cut a paragraph in two.
        // Justified prose: every line but the last runs the full column, so the page is dense and
        // there is no indent cue on any line. Only the terminal line falls short, and this last
        // line carries no terminal punctuation, which is the classic mid-paragraph page break.
        val first = Page(0)
            .line("The ferry left the harbour before the fog had lifted, and the", 120f, width = 458f)
            .line("engines settled into a rhythm that would last all afternoon", 144f, width = 460f)
            .line("as the coast slipped away behind them without a sound", 168f, width = 457f)
            .line("and the passengers found their places along the rail", 192f, width = 459f)
            .line("while the gulls followed the wake for the first mile", 216f, width = 461f)
            .line("and then turned back toward the town they had left", 240f, width = 458f)
            .line("with the light already going grey over the water", 264f, width = 460f)
            .line("and the deck beginning to dampen underfoot", 288f, width = 456f)
            .line("as the swell came in from the open sea", 312f, width = 459f)
            .line("and the crew began to coil the ropes", 336f, width = 460f)
            .line("in the quiet way they always did", 360f, width = 457f)
            .line("before the weather turned", 384f, width = 458f)
            .line("and the crossing began in earnest", 408f, width = 460f)
            .line("with nobody speaking above a murmur", 432f, width = 461f)
            .line("for the whole of the first hour", 456f, width = 458f)
            .line("until the island appeared", 480f, width = 460f)
            .line("through the thinning fog", 504f, width = 457f)
            .line("at last", 528f, width = 380f)
            .build()
        val second = Page(1)
            .line("and the ferry sounded its horn.", 120f, width = 200f)
            .build()

        val result = reflowPages(first, second)

        assertEquals(1, result.paragraphs.size)
        assertTrue(result.paragraphs.single().contains("at last and the ferry sounded its horn."))
    }
}

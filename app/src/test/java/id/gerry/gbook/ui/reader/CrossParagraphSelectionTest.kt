package id.gerry.gbook.ui.reader

import id.gerry.gbook.InlineEmphasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The real-device drag bug: the handle and word count crossed into the next paragraph while the
 * purple highlight stayed behind. These tests run the exact TextSentences -> SentenceLineLayout
 * -> SelectionMath pipeline the reader uses, with the starting paragraph absent from geometry.
 */
class CrossParagraphSelectionTest {

    private val chapter = listOf(
        "The opening paragraph sets the scene. It has a second sentence here.",
        "Both a classic and a remarkable book, this text has been read for centuries. " +
            "The second sentence collects private notes and observations about daily life.",
        "The third paragraph carries another thought. And one more sentence closes it.",
        "A short final paragraph ends the passage."
    )
    private val sentences = chapter.map { TextSentences.ranges(it) }
    private val layouts = chapter.indices.map { SentenceLineLayout.of(chapter[it], sentences[it]) }

    private fun resolve(selection: TextSelection, paragraph: Int): ResolvedParagraphSelection? {
        val range = clampedParagraphRange(selection, paragraph, chapter[paragraph].length)
            ?: return null
        return resolveParagraphSelection(paragraph, range, layouts[paragraph])
    }

    private fun resolvedSlices(selection: TextSelection, visible: Set<Int>) =
        visibleSelectionSlices(selection, chapter, visible).mapNotNull { slice ->
            resolveParagraphSelection(slice.paragraph, slice.range, layouts[slice.paragraph])
        }

    private fun displayProse(slices: List<ResolvedParagraphSelection>) =
        assembleQuote(slices.mapNotNull { slice -> slice.displayRange?.let { layouts[slice.paragraph].text.substring(it) } })

    @Test
    fun continuousDragThroughTwoFourParagraphsKeepsEverySliceHighlighted() {
        for (lastPara in 1..3) {
            val focusWord = chapter[lastPara].indexOf("second").let {
                if (it >= 0) it else chapter[lastPara].length / 2
            } + 4
            val selection = TextSelection(TextPoint(0, 10), TextPoint(lastPara, focusWord))
            val visible = (0..lastPara).toSet()
            val slices = resolvedSlices(selection, visible)

            assertEquals("lastPara=$lastPara", lastPara + 1, slices.size)
            slices.forEachIndexed { index, slice ->
                val range = slice.displayRange
                assertNotNull("paragraph ${slice.paragraph} lost its highlight", range)
                assertFalse("paragraph ${slice.paragraph} highlight was empty", range!!.isEmpty())
                assertEquals(index, slice.paragraph)
            }
            assertEquals(displayProse(slices), selectedText(selection, chapter))
            assertEquals(countWords(displayProse(slices)), countWords(selectedText(selection, chapter)))
        }
    }

    @Test
    fun offscreenStartParagraphDoesNotStopHighlightOnLaterParagraphs() {
        val selection = TextSelection(
            TextPoint(0, chapter[0].length - 5),
            TextPoint(2, chapter[2].indexOf("another thought") + 15)
        )
        // The LazyColumn recycled paragraph 0; only 1 and 2 are visible.
        val visible = setOf(1, 2)
        val slices = resolvedSlices(selection, visible)

        assertEquals(2, slices.size)
        assertTrue(slices.all { it.displayRange != null && !it.displayRange!!.isEmpty() })
        assertTrue(displayProse(slices).contains("The second sentence collects private notes"))
        assertTrue(displayProse(slices).contains("another thought"))
    }

    @Test
    fun inlineItalicSpansDoNotEraseTheSelectionSpanStyle() {
        val paragraph = 1
        val selection = TextSelection(
            TextPoint(paragraph, chapter[paragraph].indexOf("a classic")),
            TextPoint(paragraph, 115)
        )
        val slice = resolve(selection, paragraph)!!
        val display = layouts[paragraph].text.substring(slice.displayRange!!)
        val inline: List<Pair<IntRange, InlineEmphasis>> = listOf(
            Pair(0 until 30, InlineEmphasis.ITALIC),
            Pair(76 until 100, InlineEmphasis.BOLD)
        )
        val displayInline = inline.mapNotNull { entry ->
            layouts[paragraph].displayRange(entry.first.first, entry.first.last + 1)
                ?.let { it to entry.second }
        }
        val annotated = buildParagraphProbe(layouts[paragraph].text, displayInline, slice.displayRange)

        assertTrue(display.startsWith("a classic"))
        assertTrue(annotated.contains("selection"))
        assertEquals(2, displayInline.size)
    }

    private fun buildParagraphProbe(
        text: String,
        inline: List<Pair<IntRange, InlineEmphasis>>,
        selection: IntRange?
    ): String {
        // Mirrors buildParagraphText layer order: inline first, selection last, both clamped.
        val spans = mutableListOf<String>()
        inline.forEach { (range, emphasis) ->
            val from = range.first.coerceIn(0, text.length)
            val to = (range.last + 1).coerceIn(from, text.length)
            if (to > from) spans += "$emphasis"
        }
        if (selection != null) {
            val from = selection.first.coerceIn(0, text.length)
            val to = (selection.last + 1).coerceIn(from, text.length)
            if (to > from) spans += "selection"
        }
        return spans.joinToString(",")
    }

    @Test
    fun reverseDragAndHandleCrossOverKeepAContinuousHighlight() {
        val forward = TextSelection(TextPoint(0, 20), TextPoint(2, 30))
        val reverse = TextSelection(TextPoint(2, 30), TextPoint(0, 20))
        for (selection in listOf(forward, reverse)) {
            val slices = resolvedSlices(selection, setOf(0, 1, 2))
            assertEquals(3, slices.size)
            assertTrue(slices.all { it.displayRange != null && !it.displayRange!!.isEmpty() })
        }

        var selection = TextSelection(TextPoint(1, 40), TextPoint(1, 50))
        for (point in listOf(TextPoint(1, 45), TextPoint(1, 39), TextPoint(0, 60), TextPoint(1, 41))) {
            selection = selection.moved(handleIsStart = false, point = point) { para ->
                chapter.getOrNull(para)?.length ?: 0
            }
            assertFalse("selection collapsed during cross-over", selection.isEmpty())
            val slices = resolvedSlices(selection, setOf(0, 1))
            assertTrue(slices.isNotEmpty())
            assertTrue(slices.all { it.displayRange != null && !it.displayRange!!.isEmpty() })
        }
    }

    @Test
    fun collapsedWhitespaceStillProducesAVisibleHighlightSlice() {
        val text = "Alpha     beta gamma."
        val ranges = TextSentences.ranges(text)
        val lines = SentenceLineLayout.of(text, ranges)
        val selection = TextSelection(TextPoint(0, 5), TextPoint(0, 9))
        val resolved = resolveParagraphSelection(0, 5 until 9, lines)

        assertNotNull(resolved.displayRange)
        assertFalse(resolved.displayRange!!.isEmpty())
    }
}

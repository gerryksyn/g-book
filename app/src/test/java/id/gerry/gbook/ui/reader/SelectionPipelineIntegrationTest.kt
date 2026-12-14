package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end JVM regression for the v1.3.6 real-device bug.
 *
 * These tests do not mock the mappings. They run the same TextSentences, SentenceLineLayout and
 * SelectionMath code the reader uses, then assert that the resolved display span, the handle
 * display offsets, the word count and the copied quote all agree for a realistic chapter.
 */
class SelectionPipelineIntegrationTest {

    private val chapter = listOf(
        "Susan Faludi argued cogently, and in chilling detail, that feminists have been experiencing what she terms a ‘backlash’, with women who had undoubtedly benefited from the movement – as well as men, who had also benefited, though they rarely acknowledged the fact.",
        "The second paragraph opens here. It carries another sentence. And a final one closes it.",
        "After the inline break\nthe long sentence continues across the page. Next sentence follows."
    )

    private val sentenceRanges: List<List<IntRange>> = chapter.map { TextSentences.ranges(it) }
    private val layouts: List<SentenceLineLayout> = chapter.indices.map { para ->
        SentenceLineLayout.of(chapter[para], sentenceRanges[para])
    }

    private fun selectionOf(para: Int, range: IntRange): TextSelection = TextSelection(
        anchor = TextPoint(para, range.first),
        focus = TextPoint(para, range.last + 1)
    )

    private fun resolve(selection: TextSelection): List<ResolvedParagraphSelection> {
        val resolved = ArrayList<ResolvedParagraphSelection>()
        for (para in selectionSlices(selection, chapter)) {
            resolved += resolveParagraphSelection(
                paragraph = para.paragraph,
                range = para.range,
                lines = layouts[para.paragraph]
            )
        }
        return resolved
    }

    private fun displayProse(slices: List<ResolvedParagraphSelection>): String =
        assembleQuote(slices.map { slice ->
            val range = slice.displayRange ?: return@map ""
            layouts[slice.paragraph].text.substring(range)
        })

    // ---- exact TTS sentence defaults ----------------------------------------------

    @Test
    fun firstTtsSentenceSnapsToFirstAndLastWordInRawAndDisplayText() {
        val range = sentenceRanges[0].first()
        val snapped = snapSentenceToWords(chapter[0], range.first, range.last + 1)
        assertNotNull(snapped)
        val selection = selectionOf(0, snapped!!)
        val resolved = resolve(selection).single()
        val lines = layouts[0]

        assertEquals("Susan", chapter[0].substring(snapped.first, snapped.first + 5))
        assertEquals("fact.", chapter[0].substring(snapped.last - 4, snapped.last + 1))
        assertEquals("Susan", lines.text.substring(resolved.displayStart, resolved.displayStart + 5))
        assertEquals(
            "fact.",
            lines.text.substring(resolved.displayEndExclusive - 5, resolved.displayEndExclusive)
        )
        assertEquals(resolved.displayStart, lines.displayOffset(selection.start().offset))
        assertEquals(resolved.displayEndExclusive, lines.displayOffset(selection.end().offset))
        assertEquals(42, countWords(selectedText(selection, chapter)))
    }

    @Test
    fun middleTtsSentenceUsesItsOwnWordEdgesNotTheWholeParagraph() {
        val range = sentenceRanges[1][1]
        val snapped = snapSentenceToWords(chapter[1], range.first, range.last + 1)!!
        val selection = selectionOf(1, snapped)
        val resolved = resolve(selection).single()

        assertEquals("It carries another sentence.", selectedText(selection, chapter))
        assertEquals(
            "It carries another sentence.",
            layouts[1].text.substring(resolved.displayRange!!)
        )
        assertEquals(selection.start().offset, resolved.startPoint.offset)
        assertEquals(selection.end().offset, resolved.endPoint.offset)
    }

    @Test
    fun longMultiLineSentenceHighlightIsContinuousFromFirstWordToFinalPunctuation() {
        val range = sentenceRanges[0].first()
        val selection = selectionOf(0, range)
        val resolved = resolve(selection).single()
        val display = layouts[0].text.substring(resolved.displayRange!!)

        assertFalse("a single sentence must not gain visual sentence breaks", display.contains('\n'))
        assertTrue(display.startsWith("Susan Faludi argued"))
        assertTrue(display.endsWith("acknowledged the fact."))
        assertEquals(displayProse(resolve(selection)), selectedText(selection, chapter))
    }

    @Test
    fun sentenceAfterAnInlineNewlineStartsAtItsFirstWord() {
        val range = sentenceRanges[2].first()
        val snapped = snapSentenceToWords(chapter[2], range.first, range.last + 1)!!
        val selection = selectionOf(2, snapped)
        val resolved = resolve(selection).single()
        val display = layouts[2].text.substring(resolved.displayRange!!)

        assertTrue(display.startsWith("After the inline break"))
        assertTrue(display.endsWith("across the page."))
        assertEquals("After", chapter[2].substring(snapped.first, snapped.first + 5))
    }

    @Test
    fun sentenceAfterAnIllustrationKeepsExactRawAndDisplayWordEdges() {
        // Illustration rows are separate LazyColumn items and never alter paragraph offsets.
        val range = sentenceRanges[1].first()
        val snapped = snapSentenceToWords(chapter[1], range.first, range.last + 1)!!
        val selection = selectionOf(1, snapped)
        val resolved = resolve(selection).single()

        assertTrue(selectedText(selection, chapter).startsWith("The second paragraph opens here."))
        assertTrue(
            layouts[1].text.substring(resolved.displayRange!!)
                .startsWith("The second paragraph opens here.")
        )
    }

    // ---- continuous drag across sentences and paragraphs --------------------------

    @Test
    fun dragAcrossMultipleSentencesUsesOneContinuousHighlightAndExactHandleOffsets() {
        val first = sentenceRanges[1][0]
        val last = sentenceRanges[1][2]
        val selection = TextSelection(
            anchor = TextPoint(1, first.first),
            focus = TextPoint(1, last.last + 1)
        )
        val resolved = resolve(selection).single()
        val lines = layouts[1]

        assertEquals(selection.start().offset, resolved.startPoint.offset)
        assertEquals(selection.end().offset, resolved.endPoint.offset)
        assertEquals(lines.displayOffset(selection.start().offset), resolved.displayStart)
        assertEquals(lines.displayOffset(selection.end().offset), resolved.displayEndExclusive)
        assertEquals(
            "The second paragraph opens here.\nIt carries another sentence.\nAnd a final one closes it.",
            lines.text.substring(resolved.displayRange!!)
        )
        assertEquals(displayProse(resolve(selection)), selectedText(selection, chapter))
        assertEquals(15, countWords(selectedText(selection, chapter)))
    }

    @Test
    fun dragAcrossMultipleParagraphsKeepsEverySliceContinuous() {
        val selection = TextSelection(
            anchor = TextPoint(0, chapter[0].indexOf("feminists")),
            focus = TextPoint(2, chapter[2].indexOf("Next sentence") + 13)
        )
        val resolved = resolve(selection)
        assertEquals(3, resolved.size)

        for (slice in resolved) {
            val range = slice.displayRange
            assertNotNull("paragraph ${slice.paragraph} lost its highlight", range)
            assertTrue("paragraph ${slice.paragraph} highlight was empty", !range!!.isEmpty())
            assertEquals(slice.displayStart, range.first)
            assertEquals(slice.displayEndExclusive - 1, range.last)
        }
        // The start handle's display offset is the exact one used for the first slice.
        assertEquals(resolved.first().displayStart, layouts[0].displayOffset(selection.start().offset))
        // The end handle's display offset is the exact one used for the last slice.
        assertEquals(resolved.last().displayEndExclusive, layouts[2].displayOffset(selection.end().offset))
        assertEquals(displayProse(resolved), selectedText(selection, chapter))
        assertEquals(countWords(displayProse(resolved)), countWords(selectedText(selection, chapter)))
    }

    @Test
    fun highlightProseAndCopiedQuoteHaveIdenticalWordCountsDuringExpansion() {
        val sentence = sentenceRanges[0].first()
        val steps = listOf(12, 40, 90, 140, sentence.last + 1)
        for (end in steps) {
            val selection = TextSelection(TextPoint(0, 0), TextPoint(0, end))
            val quote = selectedText(selection, chapter)
            val visible = displayProse(resolve(selection))
            assertEquals("end=$end", visible, quote)
            assertEquals("end=$end", countWords(visible), countWords(quote))
        }
    }

    // ---- bidirectional coordinate mapping ----------------------------------------

    @Test
    fun everyDisplayOffsetRoundTripsThroughRawOffsets() {
        for (para in chapter.indices) {
            val lines = layouts[para]
            for (display in 0 until lines.length) {
                val raw = lines.originalOffset(display)
                assertEquals("para=$para display=$display", display, lines.displayOffset(raw))
            }
        }
    }

    @Test
    fun insertedSentenceBreakMapsBackToThePreviousSentenceEnd() {
        val lines = SentenceLineLayout.of("One. Two. Three.", TextSentences.ranges("One. Two. Three."))
        val newline = lines.text.indexOf('\n')
        assertTrue(newline > 0)
        val raw = lines.originalOffset(newline)
        assertEquals(newline, lines.displayOffset(raw))
    }

    @Test
    fun resolvedSnapshotIsTheOnlyDisplayMappingUsedByHighlightAndHandles() {
        val selection = selectionOf(1, sentenceRanges[1][1])
        val resolved = resolve(selection).single()
        val lines = layouts[1]
        val range = resolved.displayRange!!

        assertEquals(range.first, resolved.displayOffset(SelectionEdge.START))
        assertEquals(range.last + 1, resolved.displayOffset(SelectionEdge.END))
        assertEquals(resolved.displayOffset(SelectionEdge.START), lines.displayOffset(resolved.startPoint.offset))
        assertEquals(resolved.displayOffset(SelectionEdge.END), lines.displayOffset(resolved.endPoint.offset))
    }

    // ---- left edge clamping --------------------------------------------------------

    @Test
    fun leftEdgeHandleStaysInsidePaddingForEveryScreenWidth() {
        for (width in listOf(240f, 320f, 360f, 411f, 480f, 1080f)) {
            val padding = 8f
            val placement = placeHandle(
                anchorX = 0f,
                anchorY = 300f,
                viewportLeft = 0f,
                viewportTop = 80f,
                viewportRight = width,
                viewportBottom = 700f,
                touchSizePx = 56f,
                headRadiusPx = 11f,
                edgePaddingPx = padding
            )
            assertTrue("width=$width left=${placement.left}", placement.left >= padding)
            assertTrue(
                "width=$width head=${placement.left + placement.centerX - placement.headRadius}",
                placement.left + placement.centerX - placement.headRadius >= padding
            )
            assertTrue("width=$width right=${placement.left + placement.size}", placement.left + placement.size <= width - padding)
            assertEquals(0f, placement.tipX, 0.001f)
        }
    }

    @Test
    fun rightEdgeHandleStaysInsidePaddingForEveryScreenWidth() {
        for (width in listOf(240f, 320f, 360f, 411f, 480f, 1080f)) {
            val padding = 8f
            val placement = placeHandle(
                anchorX = width,
                anchorY = 300f,
                viewportLeft = 0f,
                viewportTop = 80f,
                viewportRight = width,
                viewportBottom = 700f,
                touchSizePx = 56f,
                headRadiusPx = 11f,
                edgePaddingPx = padding
            )
            assertTrue("width=$width left=${placement.left}", placement.left >= padding)
            assertTrue(
                "width=$width head=${placement.left + placement.centerX + placement.headRadius}",
                placement.left + placement.centerX + placement.headRadius <= width - padding
            )
            assertTrue(
                "width=$width right=${placement.left + placement.size}",
                placement.left + placement.size <= width - padding
            )
        }
    }
}

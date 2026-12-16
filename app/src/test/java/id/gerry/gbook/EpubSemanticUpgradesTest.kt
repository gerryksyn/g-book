package id.gerry.gbook

import id.gerry.gbook.ui.reader.SentenceLineLayout
import id.gerry.gbook.ui.reader.TextSentences
import id.gerry.gbook.ui.reader.buildSentenceIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The four EPUB semantics added in v1.2.8.
 *
 * Every test here addresses the same plain text the reader, TTS, chapter bounds and illustration
 * anchors use. The semantics are a parallel layer, so the assertions check both the characters
 * and the offsets that point into them.
 */
class EpubSemanticUpgradesTest {

    @Test
    fun `hr becomes a scene break paragraph that speech skips completely`() {
        val html = "<html><body><p>Before.</p><hr/><p>After.</p></body></html>"
        val annotated = EpubText.annotated(html)
        val paragraphs = splitParagraphs(annotated.text)
        val semantics = annotated.semanticsFor(paragraphRanges(annotated.text))

        assertEquals(listOf("Before.", EpubText.SCENE_BREAK_TEXT, "After."), paragraphs)
        assertEquals(ParagraphStyle.SCENE_BREAK, semantics.styleAt(1))

        val index = buildSentenceIndex(paragraphs, semantics.styles)
        assertEquals(listOf(0, 2), index.sentences.map { it.paraIndex }.distinct())
        // The voice steps from the break straight to the next spoken paragraph.
        assertEquals("After.", index.sentences[index.firstSentenceAtOrAfter(1)].text)
        assertEquals("", TextSentences.forSpeech(EpubText.SCENE_BREAK_TEXT))
        assertFalse(annotated.text.contains("\n\n\n"))
    }

    @Test
    fun `publisher ornament wrappers become scene breaks too`() {
        val html = """
            <html><body>
              <p class="asterism">* * *</p>
              <p>Between.</p>
              <div class="scene-break">&#10086;</div>
              <p>Last.</p>
            </body></html>
        """.trimIndent()

        val annotated = EpubText.annotated(html)
        val semantics = annotated.semanticsFor(paragraphRanges(annotated.text))

        assertEquals(
            listOf(EpubText.SCENE_BREAK_TEXT, "Between.", EpubText.SCENE_BREAK_TEXT, "Last."),
            splitParagraphs(annotated.text)
        )
        assertEquals(
            listOf(ParagraphStyle.SCENE_BREAK, ParagraphStyle.BODY, ParagraphStyle.SCENE_BREAK, ParagraphStyle.BODY),
            (0 until 4).map { semantics.styleAt(it) }
        )
    }

    @Test
    fun `list items keep their markers off the plain text and their spans on the exact characters`() {
        val html = """
            <html><body>
              <p>Intro.</p>
              <ul><li>First <em>item</em> wraps</li><li>Second</li></ul>
              <ol start="4"><li>Fourth</li><li value="9">Ninth</li></ol>
            </body></html>
        """.trimIndent()
        val annotated = EpubText.annotated(html)
        val semantics = annotated.semanticsFor(paragraphRanges(annotated.text))
        val paragraphs = splitParagraphs(annotated.text)

        assertEquals(listOf("Intro.", "First item wraps", "Second", "Fourth", "Ninth"), paragraphs)
        assertEquals(listOf("", "•", "•", "4.", "9."), (0 until 5).map { semantics.markerAt(it) })
        assertEquals(ParagraphStyle.LIST_ITEM, semantics.styleAt(1))
        assertEquals(ParagraphStyle.BODY, semantics.styleAt(0))

        val first = paragraphs[1]
        val span = semantics.spansAt(1).single()
        assertEquals("item", first.substring(span.start, span.endExclusive))

        // The marker is display-only. It shifts the page, never a TTS or selection offset.
        val layout = SentenceLineLayout.of(first, TextSentences.ranges(first), semantics.markerAt(1))
        val display = layout.displayRange(span.start, span.endExclusive)!!
        assertEquals("item", layout.text.substring(display))
        assertEquals(first.length, layout.originalOffset(layout.length))
        assertTrue(layout.text.startsWith("•  First"))

        val spoken = buildSentenceIndex(paragraphs, semantics.styles).sentences
        assertTrue(spoken.none { it.text.contains("•") || it.text.contains("4.") })
        assertEquals("First item wraps", spoken.first { it.paraIndex == 1 }.text)
    }

    @Test
    fun `footnote markers and asides leave the prose while ordinals stay readable`() {
        val html = """
            <html><body>
              <p>The country<a epub:type="noteref" href="#n1"><sup>1</sup></a> is large.
                 It is in the 19<sup>th</sup> century and on May 1<sup>st</sup>.</p>
              <p>See<sup>2</sup> here and <a role="doc-noteref" href="#n2">2</a> more.</p>
              <aside epub:type="footnote" id="n1">The footnote body must never be read.</aside>
              <aside role="doc-footnote" id="n2">Another hidden note.</aside>
              <aside epub:type="endnote">A hidden endnote.</aside>
            </body></html>
        """.trimIndent()

        val text = EpubText.toText(html)

        assertEquals(
            "The country is large. It is in the 19th century and on May 1st.\n\n" +
                "See here and more.",
            text
        )
        assertFalse(text.contains("footnote body"))
        assertFalse(text.contains("hidden endnote"))
        assertFalse(text.contains("country1"))
    }

    @Test
    fun `intentional line breaks survive with emphasis and TTS sentence offsets aligned`() {
        val html = """
            <html><body><p><em>Line one ends.</em><br>Line <strong>two</strong> follows.</p></body></html>
        """.trimIndent()

        val annotated = EpubText.annotated(html)
        val paragraph = splitParagraphs(annotated.text).single()
        val semantics = annotated.semanticParagraphs().single()

        assertEquals("Line one ends.$INTENTIONAL_BREAK\nLine two follows.", paragraph)
        assertEquals(2, semantics.spans.size)
        assertEquals("Line one ends.", paragraph.substring(
            semantics.spans[0].start, semantics.spans[0].endExclusive
        ))
        assertEquals("two", paragraph.substring(
            semantics.spans[1].start, semantics.spans[1].endExclusive
        ))

        val ranges = TextSentences.ranges(paragraph)
        assertEquals(2, ranges.size)
        assertEquals("Line one ends.", paragraph.substring(ranges[0]))
        assertEquals("Line two follows.", paragraph.substring(ranges[1]))

        val layout = SentenceLineLayout.of(paragraph, ranges)
        assertEquals("Line one ends.\nLine two follows.", layout.text)
        ranges.forEach { range ->
            val display = layout.displayRange(range.first, range.last + 1)!!
            assertEquals(paragraph.substring(range), layout.text.substring(display))
        }
        assertEquals("Line one ends. Line two follows.", TextSentences.forSpeech(paragraph))
    }

    @Test
    fun `a line break inside one sentence keeps its line instead of collapsing to prose`() {
        val paragraph = "Roses are red,\nviolets are blue."
        val layout = SentenceLineLayout.of(paragraph, TextSentences.ranges(paragraph))

        assertEquals(paragraph, layout.text)
        assertEquals(paragraph.length, layout.originalOffset(layout.length))
    }

    @Test
    fun `redundant br runs never create a blank paragraph in ordinary prose`() {
        val html = "<html><body><p>Plain <br> prose <br><br> continues.</p></body></html>"
        val paragraphs = splitParagraphs(EpubText.toText(html))

        assertEquals(1, paragraphs.size)
        assertFalse(paragraphs.single().contains("\n\n"))
    }

    @Test
    fun `new semantic roles and markers round trip through the compact book fields`() {
        val original = BookSemantics(
            styles = listOf(
                ParagraphStyle.BODY, ParagraphStyle.SCENE_BREAK,
                ParagraphStyle.LIST_ITEM, ParagraphStyle.LIST_ITEM, ParagraphStyle.BLOCKQUOTE
            ),
            spans = listOf(emptyList(), emptyList(), listOf(InlineSpan(0, 4, InlineEmphasis.BOLD)), emptyList(), emptyList()),
            markers = listOf("", "", "•", "12.", "")
        )
        val book = Book(
            id = "b", title = "T", author = "A", format = "EPUB",
            textPath = "t", coverPath = null
        ).withSemantics(original)

        val decoded = book.semantics()

        assertEquals(original, decoded)
        assertEquals("B1S1L2Q1", book.paragraphStyles)
        assertEquals("||•|12.|", book.listMarkers)
    }
}

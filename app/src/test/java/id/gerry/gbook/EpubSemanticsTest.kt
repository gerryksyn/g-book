package id.gerry.gbook

import id.gerry.gbook.ui.reader.SentenceLineLayout
import id.gerry.gbook.ui.reader.TextSentences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubSemanticsTest {

    private val bookHtml = """
        <html><body>
          <h2>Chapter One</h2>
          <p>The <em>quiet</em> fox jumped.</p>
          <blockquote><p>First quoted line.</p><p>Second quoted line.</p></blockquote>
          <p class="extract">A publisher extract.</p>
          <div class="epigraph"><strong>Heavy words</strong> here.</div>
          <p>A <b>bold</b> and <i>italic</i> tail.</p>
        </body></html>
    """.trimIndent()

    @Test
    fun blockquotesAndPublisherClassesAreTaggedWithoutChangingTheText() {
        val annotated = EpubText.annotated(bookHtml)
        val expected = listOf(
            "Chapter One",
            "The quiet fox jumped.",
            "First quoted line.",
            "Second quoted line.",
            "A publisher extract.",
            "Heavy words here.",
            "A bold and italic tail."
        )
        assertEquals(expected.joinToString("\n\n"), annotated.text)
        assertEquals(expected, splitParagraphs(annotated.text))

        val paragraphs = annotated.semanticParagraphs()
        assertEquals(ParagraphStyle.HEADING, paragraphs[0].style)
        assertEquals(ParagraphStyle.BODY, paragraphs[1].style)
        assertEquals(ParagraphStyle.BLOCKQUOTE, paragraphs[2].style)
        assertEquals(ParagraphStyle.BLOCKQUOTE, paragraphs[3].style)
        assertEquals(ParagraphStyle.BLOCKQUOTE, paragraphs[4].style)
        assertEquals(ParagraphStyle.BLOCKQUOTE, paragraphs[5].style)
        assertEquals(ParagraphStyle.BODY, paragraphs[6].style)
    }

    @Test
    fun blockquoteAndQuoteClassesCountAsQuotations() {
        val html = """
            <html><body>
            <p class="blockquote">One.</p>
            <div class="quote">Two.</div>
            <div class="epigraph">Three.</div>
            <p>Ordinary prose.</p>
            </body></html>
        """.trimIndent()
        val styles = EpubText.annotated(html).semanticParagraphs().map { it.style }
        assertEquals(
            listOf(
                ParagraphStyle.BLOCKQUOTE,
                ParagraphStyle.BLOCKQUOTE,
                ParagraphStyle.BLOCKQUOTE,
                ParagraphStyle.BODY
            ),
            styles
        )
    }

    @Test
    fun emphasisSpansPointAtTheExactOriginalCharacters() {
        val paragraphs = EpubText.annotated(bookHtml).semanticParagraphs()
        val quiet = paragraphs[1].spans.single()
        assertEquals(InlineEmphasis.ITALIC, quiet.emphasis)
        assertEquals("quiet", paragraphs[1].text.substring(quiet.start, quiet.endExclusive))

        val heavy = paragraphs[5].spans.single()
        assertEquals(InlineEmphasis.BOLD, heavy.emphasis)
        assertEquals("Heavy words", paragraphs[5].text.substring(heavy.start, heavy.endExclusive))

        val tail = paragraphs[6].spans
        assertEquals(2, tail.size)
        assertEquals(InlineEmphasis.BOLD, tail[0].emphasis)
        assertEquals("bold", paragraphs[6].text.substring(tail[0].start, tail[0].endExclusive))
        assertEquals(InlineEmphasis.ITALIC, tail[1].emphasis)
        assertEquals("italic", paragraphs[6].text.substring(tail[1].start, tail[1].endExclusive))
    }

    @Test
    fun spansSurviveTheOneSentencePerLineDisplayMapping() {
        val paragraphs = EpubText.annotated(bookHtml).semanticParagraphs()
        val original = paragraphs[6].text
        val sentenceRanges = TextSentences.ranges(original)
        val layout = SentenceLineLayout.of(original, sentenceRanges)
        val span = paragraphs[6].spans.first()

        val display = layout.displayRange(span.start, span.endExclusive)
        assertTrue(display != null)
        assertEquals("bold", layout.text.substring(display!!.first, display.last + 1))
        // TTS still addresses the untouched original characters, not the display string.
        assertEquals("bold", original.substring(span.start, span.endExclusive))
        assertEquals(original.length, layout.originalOffset(layout.length))
    }

    @Test
    fun normalisationNeverMovesAPlainTextOffset() {
        val text = "A\u00A0nbsp  run\n\n\n\nand a \uFFFC object."
        assertEquals(normalizeText(text), normalizeMapped(text).text)
        val mapped = normalizeMapped(text, objectReplacement = true)
        val wordStart = mapped.text.indexOf("object")
        assertTrue(wordStart > 0)
        val sourceIndex = text.indexOf("object")
        assertEquals(mapped.offsetAt(sourceIndex), wordStart)
    }

    @Test
    fun semanticsEncodeAndDecodeWithoutLosingRanges() {
        val original = EpubText.annotated(bookHtml).semanticParagraphs()
        val semantics = BookSemantics(
            styles = original.map { it.style },
            spans = original.map { it.spans }
        )
        val decoded = BookSemantics.decode(semantics.encodedStyles(), semantics.encodedSpans())

        assertEquals(semantics.styles, decoded.styles)
        assertEquals(semantics.spans, decoded.spans)
        // One heading, one body paragraph, the four quoted lines, then the closing body paragraph.
        assertEquals("H1B1Q4B1", semantics.encodedStyles())
    }
}

package id.gerry.gbook

import id.gerry.gbook.ui.reader.TextSentences
import id.gerry.gbook.ui.reader.buildReaderSections
import id.gerry.gbook.ui.reader.buildSectionContents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A label that sits inside the caption's own emphasis run, with the image in a paragraph of its
 * own, is a common publisher shape. Extraction already produces one paragraph for it. The page
 * used to split it again: the sentence tokenizer read the period after the number as a full stop,
 * and the one-sentence-per-line view put the label on a line above its description. These tests
 * pin the whole path from synthetic XHTML through storage text to the display string.
 *
 * The markup is deliberately generic. No real book, file or publisher is encoded here.
 */
class CaptionDisplayRegressionTest {

    private fun source(emphasis: String = "strong") = """
        <html><body>
          <p class="noindent">A paragraph of ordinary prose before the plate.</p>
          <p class="image"><a id="fig9"/><img alt="Image" src="plate.jpg" width="100%"/></p>
          <p class="caption"><$emphasis>9. Poster dramatizing the prisoners, 1910.</$emphasis></p>
          <p class="noindent">A paragraph of ordinary prose after the plate.</p>
        </body></html>
    """.trimIndent()

    private val expectedCaption = "9. Poster dramatizing the prisoners, 1910."

    private fun displayOf(
        paragraphs: List<String>,
        semantics: BookSemantics,
        index: Int
    ): String {
        val sections = listOf(id.gerry.gbook.ui.reader.ReaderSection(0, index, index + 1))
        return buildSectionContents(paragraphs, semantics, sections).single().text
    }

    @Test
    fun theWholePipelineStoresOneCaptionWithItsImageAboveIt() {
        val result = extractEpubDocument(source())
        assertEquals(
            listOf(
                "A paragraph of ordinary prose before the plate.",
                expectedCaption,
                "A paragraph of ordinary prose after the plate."
            ),
            result.document.paragraphs
        )
        assertEquals(1, result.document.images.single().anchor)
        val caption = result.annotation.semanticParagraphs().single { it.style == ParagraphStyle.CAPTION }
        assertEquals(expectedCaption, caption.text)
    }

    @Test
    fun theEmphasisSpanSurvivesTheMergeOnTheExactCharacters() {
        val result = extractEpubDocument(source())
        val caption = result.annotation.semanticParagraphs().single { it.style == ParagraphStyle.CAPTION }
        assertTrue(
            "the whole caption should keep the publisher's emphasis",
            caption.spans.any { span ->
                span.start == 0 && span.endExclusive == expectedCaption.length
            }
        )
    }

    @Test
    fun theReadingPageDoesNotPutTheFigureNumberOnItsOwnLine() {
        val result = extractEpubDocument(source())
        val caption = result.document.paragraphs[1]
        val sentences = TextSentences.ranges(caption)
        assertEquals(1, sentences.size)
        assertEquals(expectedCaption, caption.substring(sentences.single()))
        val semantics = result.annotation.semanticsMatching(result.document.paragraphs.joinToString("\n\n"))
        val display = displayOf(result.document.paragraphs, semantics, 1)
        assertEquals(expectedCaption, display)
        assertTrue("no line break may remain inside the caption", '\n' !in display)
    }

    @Test
    fun theSameHoldForItalicCaptionsAndLaterPlates() {
        val html = """
            <html><body>
              <p class="image"><img src="first.jpg"/></p>
              <p class="caption"><em>Plate IV. A detailed plate.</em></p>
              <p class="image"><img src="second.jpg"/></p>
              <p class="caption"><em>10. A later plate.</em></p>
            </body></html>
        """.trimIndent()
        val result = extractEpubDocument(html)
        assertEquals(
            listOf("Plate IV. A detailed plate.", "10. A later plate."),
            result.document.paragraphs
        )
        assertEquals(0, result.document.images[0].anchor)
        assertEquals(1, result.document.images[1].anchor)
        val semantics = result.annotation.semanticsMatching(result.document.paragraphs.joinToString("\n\n"))
        result.document.paragraphs.forEachIndexed { index, paragraph ->
            val sentences = TextSentences.ranges(paragraph)
            assertEquals(1, sentences.size)
            assertEquals(paragraph, displayOf(result.document.paragraphs, semantics, index))
        }
    }
}

package id.gerry.gbook

import id.gerry.gbook.ui.reader.buildSentenceIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Oxford shape: a standalone figure number and its caption arrive as separate unclassed
 * paragraphs. Merging happens in the DOM before offsets exist, so emphasis, TTS and every later
 * illustration anchor stay aligned.
 */
class CaptionHardeningTest {

    private fun oxfordHtml(spacer: Boolean): String = """
        <html><body>
          <h2>Chapter Nine</h2>
          <p><img src="first.jpg"/></p>
          <p><i>9.</i></p>
          ${if (spacer) "<p>&nbsp;</p>" else ""}
          <p>Portrait of <em>the author</em>, 1910.</p>
          <p>More text here.</p>
          <p><img src="second.jpg"/></p>
          <p class="caption">Second plate.</p>
        </body></html>
    """.trimIndent()

    private fun assertOxfordMerged(result: EpubDocumentSemantics) {
        assertEquals(
            listOf(
                "Chapter Nine",
                "9. Portrait of the author, 1910.",
                "More text here.",
                "Second plate."
            ),
            result.document.paragraphs
        )
        assertEquals(listOf(0, 1), result.document.images.map { it.refIndex })
        // The first plate sits directly above the merged caption. The second sits directly above
        // its own caption at the exact paragraph that follows it.
        assertEquals(listOf(1, 3), result.document.images.map { it.anchor })

        val semantics = result.annotation.semanticParagraphs()
        assertEquals(ParagraphStyle.CAPTION, semantics[1].style)
        assertEquals(ParagraphStyle.CAPTION, semantics[3].style)

        val caption = semantics[1]
        val numberSpan = caption.spans.first { it.start == 0 }
        assertEquals(InlineEmphasis.ITALIC, numberSpan.emphasis)
        assertEquals("9.", caption.text.substring(numberSpan.start, numberSpan.endExclusive))
        val authorSpan = caption.spans.first { it.start == caption.text.indexOf("the author") }
        assertEquals(InlineEmphasis.ITALIC, authorSpan.emphasis)
        assertEquals(
            "the author",
            caption.text.substring(authorSpan.start, authorSpan.endExclusive)
        )

        val captionText = splitParagraphs(result.annotation.text)[1]
        val index = buildSentenceIndex(
            splitParagraphs(result.annotation.text),
            semantics.map { it.style }
        )
        assertTrue(index.sentences.any { it.text.startsWith("9.") })
        val spoken = index.sentences.first { "the author" in it.text }
        assertTrue(spoken.text.contains("Portrait of the author, 1910."))
        val expectedStart = if (spoken.text.startsWith("9.")) 0 else captionText.indexOf("Portrait")
        assertEquals(expectedStart, spoken.start)
    }

    @Test
    fun unclassedTwoParagraphCaptionMergesWithoutASpacer() {
        assertOxfordMerged(extractEpubDocument(oxfordHtml(spacer = false)))
    }

    @Test
    fun anEmptyNbspSpacerDoesNotBreakThePair() {
        assertOxfordMerged(extractEpubDocument(oxfordHtml(spacer = true)))
    }

    @Test
    fun singleLineUnclassedCaptionsAcrossCommonLabelsAreStyled() {
        val captions = listOf(
            "<p><i>9.</i> Portrait of the author, 1910.</p>" to "9. Portrait of the author, 1910.",
            "<p>Fig. 2.1: A diagram of the press.</p>" to "Fig. 2.1: A diagram of the press.",
            "<p>Figure 2.1. A pressed flower.</p>" to "Figure 2.1. A pressed flower.",
            "<p>Plate IV. A full page plate.</p>" to "Plate IV. A full page plate.",
            "<p>Map 3: The route taken.</p>" to "Map 3: The route taken.",
            "<p>Photo 7. A street scene.</p>" to "Photo 7. A street scene.",
            "<p>Illus. 2. A pen drawing.</p>" to "Illus. 2. A pen drawing.",
            "<p>Diagram 5. The machine.</p>" to "Diagram 5. The machine.",
            "<p>Chart 3: The numbers.</p>" to "Chart 3: The numbers.",
            "<p>Image VIII. A woodcut.</p>" to "Image VIII. A woodcut.",
            "<p>Table 4. The tally.</p>" to "Table 4. The tally."
        )
        captions.forEach { (markup, expected) ->
            val html = "<html><body><p><img src=\"plate.jpg\"/></p>$markup</body></html>"
            val result = extractEpubDocument(html)

            assertEquals(listOf(expected), result.document.paragraphs)
            assertEquals(0, result.document.images.single().anchor)
            assertEquals(
                ParagraphStyle.CAPTION,
                result.annotation.semanticParagraphs().single().style
            )
        }
    }

    @Test
    fun unclassedFigureContainerMergesItsNumberAndDescription() {
        val result = extractEpubDocument(
            """
            <html><body>
              <figure><img src="plate.jpg"/>
                <p class="calibre5">9.</p>
                <p class="calibre6">Portrait of <strong>the author</strong>, 1910.</p>
              </figure>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("9. Portrait of the author, 1910."), result.document.paragraphs)
        assertEquals(0, result.document.images.single().anchor)
        val caption = result.annotation.semanticParagraphs().single()
        assertEquals(ParagraphStyle.CAPTION, caption.style)
        val strong = caption.spans.single { it.start == caption.text.indexOf("the author") }
        assertEquals(InlineEmphasis.BOLD, strong.emphasis)
    }

    @Test
    fun explicitCaptionSemanticsUseTheFullVocabulary() {
        val html = """
            <html><body>
              <p><img src="a.jpg"/></p><p epub:type="caption">One.</p>
              <p><img src="b.jpg"/></p><p role="doc-caption">Two.</p>
              <p><img src="c.jpg"/></p><p class="fcap">Three.</p>
              <p><img src="d.jpg"/></p><p class="plate-caption">Four.</p>
            </body></html>
        """.trimIndent()

        val styles = EpubText.annotated(html).semanticParagraphs().map { it.style }

        assertEquals(
            listOf(
                ParagraphStyle.CAPTION, ParagraphStyle.CAPTION,
                ParagraphStyle.CAPTION, ParagraphStyle.CAPTION
            ),
            styles
        )
    }

    @Test
    fun headingsListsLongProseAndUnprefixedProseAreNeverReclassified() {
        val negative = listOf(
            "<h2>Chapter Ten</h2>" to ParagraphStyle.HEADING,
            "<ol><li>First step.</li></ol>" to ParagraphStyle.LIST_ITEM,
            "<blockquote>A quoted line.</blockquote>" to ParagraphStyle.BLOCKQUOTE,
            "<hr/>" to ParagraphStyle.SCENE_BREAK,
            "<p>Ordinary prose after a plate.</p>" to ParagraphStyle.BODY
        )
        negative.forEach { (markup, expected) ->
            val html = "<html><body><p><img src=\"plate.jpg\"/></p>$markup</body></html>"
            val styles = EpubText.annotated(html).semanticParagraphs().map { it.style }
            assertTrue(styles.contains(expected))
            assertFalse(styles.contains(ParagraphStyle.CAPTION))
        }

        val long = "A very long paragraph. ".repeat(20)
        val result = extractEpubDocument(
            "<html><body><p><img src=\"plate.jpg\"/></p><p>9.</p><p>$long</p></body></html>"
        )
        assertEquals(listOf("9.", long.trim()), result.document.paragraphs)
        assertTrue(result.annotation.semanticParagraphs().none { it.style == ParagraphStyle.CAPTION })
    }
}

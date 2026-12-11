package id.gerry.gbook

import id.gerry.gbook.ui.reader.buildSentenceIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.3.1: a standalone figure label and its description arrive as separate CAPTION blocks in a
 * range of real EPUB markup shapes. All of them must collapse into one CAPTION paragraph before
 * offsets exist, so emphasis, TTS and every later illustration anchor stay exact.
 */
class UniversalCaptionMergeTest {

    @Test
    fun twoExplicitLayerOneCaptionParagraphsMergeWithExactItalicRanges() {
        val result = extractEpubDocument(
            """
            <html><body>
              <h2>Chapter Nine</h2>
              <p><img src="first.jpg"/></p>
              <p class="fignum"><i>9.</i></p>
              <p class="caption">Poster of <em>suffragettes</em>, 1910.</p>
              <p>More text here.</p>
              <p><img src="second.jpg"/></p>
              <p class="caption">Second plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(
            listOf(
                "Chapter Nine",
                "9. Poster of suffragettes, 1910.",
                "More text here.",
                "Second plate."
            ),
            result.document.paragraphs
        )
        assertEquals(listOf(1, 3), result.document.images.map { it.anchor })

        val caption = result.annotation.semanticParagraphs()[1]
        assertEquals(ParagraphStyle.CAPTION, caption.style)
        val number = caption.spans.first { it.start == 0 }
        assertEquals(InlineEmphasis.ITALIC, number.emphasis)
        assertEquals("9.", caption.text.substring(number.start, number.endExclusive))
        val word = caption.spans.first { it.start == caption.text.indexOf("suffragettes") }
        assertEquals(InlineEmphasis.ITALIC, word.emphasis)
        assertEquals("suffragettes", caption.text.substring(word.start, word.endExclusive))

        val index = buildSentenceIndex(
            splitParagraphs(result.annotation.text),
            result.annotation.semanticParagraphs().map { it.style }
        )
        assertTrue(index.sentences.any { "Poster of suffragettes" in it.text })
    }

    @Test
    fun nestedWrapperAndTableWrappedNumbersMergeWithoutShiftingALaterAnchor() {
        val nested = extractEpubDocument(
            """
            <html><body>
              <div class="figure"><img src="a.jpg"/>
                <div class="fignum"><p><i>9.</i></p></div>
                <div class="cap"><p>Poster of <em>suffragettes</em>, 1910.</p></div>
              </div>
              <p>More text.</p>
              <figure><img src="b.jpg"/><figcaption>Second plate.</figcaption></figure>
            </body></html>
            """.trimIndent()
        )
        assertEquals(
            listOf("9. Poster of suffragettes, 1910.", "More text.", "Second plate."),
            nested.document.paragraphs
        )
        assertEquals(listOf(0, 2), nested.document.images.map { it.anchor })
        val caption = nested.annotation.semanticParagraphs()[0]
        assertEquals(InlineEmphasis.ITALIC, caption.spans.first { it.start == 0 }.emphasis)
        assertEquals(
            InlineEmphasis.ITALIC,
            caption.spans.first { it.start == caption.text.indexOf("suffragettes") }.emphasis
        )

        val table = extractEpubDocument(
            """
            <html><body>
              <table class="figure"><tr>
                <td class="fignum"><i>Plate IV.</i></td>
                <td class="caption">A full page <strong>plate</strong>.</td>
              </tr></table>
              <p><img src="later.jpg"/></p><p class="caption">Later plate.</p>
            </body></html>
            """.trimIndent()
        )
        assertTrue(table.document.paragraphs.any { it == "Plate IV. A full page plate." })
        assertTrue(table.document.paragraphs.contains("Later plate."))
    }

    @Test
    fun leadingInlineBreakCollapsesButTheCreditBreakSurvives() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p><img src="plate.jpg"/></p>
              <p class="caption"><i>9.</i><br/>Poster dramatizing the <em>suffragette</em> prisoners.<br/>Credit: Archive.</p>
            </body></html>
            """.trimIndent()
        )

        val paragraphs = result.document.paragraphs
        assertEquals(1, paragraphs.size)
        // The leading break became a space; the credit break stays as an intentional line break.
        assertTrue(paragraphs[0].startsWith("9. Poster dramatizing the suffragette prisoners."))
        assertTrue(paragraphs[0].contains("Credit: Archive."))

        val caption = result.annotation.semanticParagraphs()[0]
        assertEquals(ParagraphStyle.CAPTION, caption.style)
        assertEquals(InlineEmphasis.ITALIC, caption.spans.first { it.start == 0 }.emphasis)
        val em = caption.spans.first { it.start == caption.text.indexOf("suffragette") }
        assertEquals(InlineEmphasis.ITALIC, em.emphasis)
        assertEquals("suffragette", caption.text.substring(em.start, em.endExclusive))
    }

    @Test
    fun consecutiveCaptionsSeparatedByAnIllustrationNeverMerge() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p class="fignum">9.</p>
              <p><img src="between.jpg"/></p>
              <p class="caption">Poster dramatizing the prisoners.</p>
            </body></html>
            """.trimIndent()
        )

        assertTrue(result.document.paragraphs.any { it.trim() == "9." })
        assertTrue(result.document.paragraphs.any { it == "Poster dramatizing the prisoners." })
        assertFalse(result.document.paragraphs.any { it.startsWith("9. Poster") })
    }

    @Test
    fun headingsListsAndLongProseAreNeverReclassified() {
        val negative = listOf(
            "<h2 class=\"fignum\">9.</h2>" to ParagraphStyle.HEADING,
            "<ol><li class=\"caption\">9.</li></ol>" to ParagraphStyle.LIST_ITEM,
            "<blockquote class=\"caption\">9.</blockquote>" to ParagraphStyle.BLOCKQUOTE
        )
        negative.forEach { (markup, expected) ->
            val html = "<html><body><p><img src=\"plate.jpg\"/></p>$markup</body></html>"
            val styles = EpubText.annotated(html).semanticParagraphs().map { it.style }
            assertTrue("expected $expected for $markup", styles.contains(expected))
            assertFalse("must not be CAPTION: $markup", styles.contains(ParagraphStyle.CAPTION))
        }

        val long = "A very long narrative paragraph. ".repeat(20).trim()
        val result = extractEpubDocument(
            "<html><body><p><img src=\"plate.jpg\"/></p><p class=\"caption\">9.</p><p>$long</p></body></html>"
        )
        assertTrue(result.document.paragraphs.contains("9."))
        assertTrue(result.document.paragraphs.contains(long))
        assertFalse(result.document.paragraphs.any { it.startsWith("9. A very long") })
    }
}

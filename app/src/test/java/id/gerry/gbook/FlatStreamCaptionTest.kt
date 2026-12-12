package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Publisher-diverse coverage for the v1.3.2 flat-stream caption normaliser.
 *
 * Every shape here is intentionally wrapped in markup that used to defeat DOM rewriting: deep
 * `div` trees, definition lists, layout tables, `aside`/`section`, hidden page anchors, invisible
 * Unicode and inline breaks. The normaliser only sees a sequence of images and blocks, so none of
 * those wrappers may change the merged text, the emphasis spans or a later illustration's anchor.
 */
class FlatStreamCaptionTest {

    // ---- wrappers ---------------------------------------------------------------

    @Test
    fun deeplyNestedDivWrappersStillMergeWithBothEmphasisRanges() {
        val result = extractEpubDocument(
            """
            <html><body>
              <figure><img src="a.jpg"/>
                <div class="level1"><div class="level2"><div class="level3">
                  <p class="fignum"><i>9.</i></p>
                </div></div></div>
                <div><p class="caption">Poster of <strong>the author</strong>, 1910.</p></div>
              </figure>
              <p><img src="b.jpg"/></p>
              <p class="caption">Second plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(
            listOf("9. Poster of the author, 1910.", "Second plate."),
            result.document.paragraphs
        )
        assertEquals(listOf(0, 1), result.document.images.map { it.anchor })

        val caption = result.annotation.semanticParagraphs()[0]
        assertEquals(ParagraphStyle.CAPTION, caption.style)
        assertEquals("9.", caption.text.substring(0, 2))
        assertEquals(InlineEmphasis.ITALIC, caption.spans.first { it.start == 0 }.emphasis)
        val bold = caption.spans.first { it.start == caption.text.indexOf("the author") }
        assertEquals(InlineEmphasis.BOLD, bold.emphasis)
        assertEquals("the author", caption.text.substring(bold.start, bold.endExclusive))
    }

    @Test
    fun definitionListDtAndDtMergeAcrossTheWrapper() {
        val result = extractEpubDocument(
            """
            <html><body>
              <figure><img src="a.jpg"/>
                <dl><dt>Plate IV.</dt><dd>A full page <em>plate</em>.</dd></dl>
              </figure>
              <p><img src="b.jpg"/></p>
              <p class="caption">Later plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(
            listOf("Plate IV. A full page plate.", "Later plate."),
            result.document.paragraphs
        )
        assertEquals(listOf(0, 1), result.document.images.map { it.anchor })
        val caption = result.annotation.semanticParagraphs()[0]
        assertEquals(ParagraphStyle.CAPTION, caption.style)
        val italic = caption.spans.single()
        assertEquals("plate", caption.text.substring(italic.start, italic.endExclusive))
    }

    @Test
    fun tableCellsAndAsideSectionWrappersMerge() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p><img src="a.jpg"/></p>
              <aside><section><table><tr>
                <td><i>Fig. 2.1:</i></td>
                <td>A diagram of <strong>the press</strong>.</td>
              </tr></table></section></aside>
              <p><img src="later.jpg"/></p>
              <p class="caption">Later plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(
            listOf("Fig. 2.1: A diagram of the press.", "Later plate."),
            result.document.paragraphs
        )
        assertEquals(listOf(0, 1), result.document.images.map { it.anchor })
        val caption = result.annotation.semanticParagraphs()[0]
        assertEquals(ParagraphStyle.CAPTION, caption.style)
        assertEquals(
            InlineEmphasis.ITALIC,
            caption.spans.first { it.start == 0 }.emphasis
        )
    }

    @Test
    fun hiddenPageAnchorsCannotSitBetweenLabelAndDescription() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p><img src="a.jpg"/></p>
              <p class="fignum">9.</p>
              <a id="page_72"/>
              <span epub:type="pagebreak"/>
              <p class="caption">Poster of the play.</p>
              <p><img src="b.jpg"/></p>
              <p class="caption">Second plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(
            listOf("9. Poster of the play.", "Second plate."),
            result.document.paragraphs
        )
        assertEquals(listOf(0, 1), result.document.images.map { it.anchor })
    }

    // ---- invisible characters and breaks ---------------------------------------

    @Test
    fun invisibleUnicodeInsideTheLabelIsNormalised() {
        val labels = listOf(
            "9\u00A0.",      // no-break space
            "9\u200B.",      // zero-width space
            "9\uFEFF.",      // byte order mark
            "9\u00AD.",      // soft hyphen
            "9\u202F."       // narrow no-break space
        )
        labels.forEach { label ->
            val html = """
                <html><body><p><img src="a.jpg"/></p>
                  <p class="fignum">$label</p>
                  <p class="caption">Poster of the play.</p>
                </body></html>
            """.trimIndent()
            val result = extractEpubDocument(html)
            assertEquals(
                listOf("9. Poster of the play."),
                result.document.paragraphs
            )
            assertEquals(0, result.document.images.single().anchor)
        }
    }

    @Test
    fun onlyTheFirstBreakAfterALabelIsCollapsedAndACreditLineSurvives() {
        val result = extractEpubDocument(
            """
            <html><body><p><img src="a.jpg"/></p>
              <p class="caption">9.<br/>Poster dramatizing the play.<br/>Credit: Archive.</p>
            </body></html>
            """.trimIndent()
        )

        val caption = result.document.paragraphs.single()
        assertTrue(caption.startsWith("9. Poster dramatizing the play."))
        assertTrue(caption.contains("Credit: Archive."))
        assertTrue(caption.contains("\n"))
        assertEquals(
            ParagraphStyle.CAPTION,
            result.annotation.semanticParagraphs().single().style
        )
    }

    // ---- label vocabulary -------------------------------------------------------

    @Test
    fun diversePublisherLabelsMergeInBothSingleAndSplitLineShapes() {
        val splitLine = listOf(
            Triple("<p class=\"fignum\"><i>9.</i></p>", "A view of the press.", "9. A view of the press."),
            Triple("<p class=\"fignum\">(2)</p>", "A second view.", "(2) A second view."),
            Triple("<p class=\"fignum\">Plate IV.</p>", "A full page plate.", "Plate IV. A full page plate."),
            Triple("<p class=\"fignum\">Gambar 1:</p>", "Ilustrasi pertama.", "Gambar 1: Ilustrasi pertama.")
        )
        splitLine.forEach { (labelMarkup, body, expected) ->
            val html = """
                <html><body><p><img src="a.jpg"/></p>
                  $labelMarkup
                  <p class="caption">$body</p>
                </body></html>
            """.trimIndent()
            val result = extractEpubDocument(html)
            assertEquals(listOf(expected), result.document.paragraphs)
            assertEquals(0, result.document.images.single().anchor)
        }

        val singleLine = listOf(
            "<p class=\"caption\"><i>Fig. 2.1:</i> A diagram of the press.</p>" to
                "Fig. 2.1: A diagram of the press.",
            "<p class=\"caption\">Map 3 - The route taken.</p>" to "Map 3 - The route taken."
        )
        singleLine.forEach { (markup, expected) ->
            val html = "<html><body><p><img src=\"a.jpg\"/></p>$markup</body></html>"
            val result = extractEpubDocument(html)
            assertEquals(listOf(expected), result.document.paragraphs)
            assertEquals(0, result.document.images.single().anchor)
        }
    }

    // ---- strict guards ----------------------------------------------------------

    @Test
    fun numberedProseWithNoImageAboveStaysBody() {
        val html = """
            <html><body>
              <p>1. The first proposition of the philosopher.</p>
              <p>9. A numbered aphorism in a novel.</p>
              <p>1.1 A subsection of a legal text.</p>
            </body></html>
        """.trimIndent()
        val result = extractEpubDocument(html)
        assertEquals(3, result.document.paragraphs.size)
        assertTrue(result.annotation.semanticParagraphs().all { it.style == ParagraphStyle.BODY })
    }

    @Test
    fun captionlessIllustrationFollowedByProseStaysBody() {
        val result = extractEpubDocument(
            """
            <html><body><p><img src="a.jpg"/></p>
              <p>Ordinary prose after a plate.</p>
            </body></html>
            """.trimIndent()
        )
        assertEquals(listOf("Ordinary prose after a plate."), result.document.paragraphs)
        assertEquals(ParagraphStyle.BODY, result.annotation.semanticParagraphs().single().style)
    }

    @Test
    fun twoCaptionsSeparatedByAnImageNeverMerge() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p><img src="a.jpg"/></p><p class="caption">First plate.</p>
              <p><img src="b.jpg"/></p><p class="caption">Second plate.</p>
            </body></html>
            """.trimIndent()
        )
        assertEquals(listOf("First plate.", "Second plate."), result.document.paragraphs)
        assertEquals(listOf(0, 1), result.document.images.map { it.anchor })
    }

    @Test
    fun protectedRolesKeepTheirStyleEvenWithACaptionClass() {
        val html = """
            <html><body>
              <p><img src="a.jpg"/></p>
              <h2 class="caption">9. A heading, not a caption.</h2>
              <ol><li class="caption">9. A list item, not a caption.</li></ol>
              <blockquote class="caption">9. A quote, not a caption.</blockquote>
              <hr class="caption"/>
            </body></html>
        """.trimIndent()
        val styles = EpubText.annotated(html).semanticParagraphs().map { it.style }
        assertTrue(styles.contains(ParagraphStyle.HEADING))
        assertTrue(styles.contains(ParagraphStyle.LIST_ITEM))
        assertTrue(styles.contains(ParagraphStyle.BLOCKQUOTE))
        assertTrue(styles.contains(ParagraphStyle.SCENE_BREAK))
        assertFalse(styles.contains(ParagraphStyle.CAPTION))
    }

    @Test
    fun longNarrativeIsNeverAbsorbedIntoACaption() {
        val long = "A long sentence about the plate. ".repeat(20).trim()
        val result = extractEpubDocument(
            """
            <html><body><p><img src="a.jpg"/></p>
              <p class="fignum">9.</p><p>$long</p>
            </body></html>
            """.trimIndent()
        )
        assertEquals(listOf("9.", long), result.document.paragraphs)
        // The label itself carries caption semantics; the long narrative must not be absorbed.
        val styles = result.annotation.semanticParagraphs().map { it.style }
        assertEquals(ParagraphStyle.BODY, styles.last())
    }
}

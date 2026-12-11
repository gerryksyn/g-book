package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end illustration extraction from the shapes real EPUBs use.
 *
 * A caption without its plate is the failure this suite exists to prevent, so every test checks
 * both that the image was found and that its anchor is the caption paragraph immediately below it.
 */
class IllustrationExtractionTest {

    @Test
    fun aFigureWrappedImageAnchorsAboveItsFigcaption() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p>Before.</p>
              <figure>
                <img src="../Images/fig09.jpg" alt="Poster"/>
                <figcaption>9. Poster dramatizing <em>the play</em>.</figcaption>
              </figure>
              <p>After.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(
            listOf("Before.", "9. Poster dramatizing the play.", "After."),
            result.document.paragraphs
        )
        assertEquals(1, result.document.images.single().anchor)
        assertEquals("../Images/fig09.jpg", result.refs.single().src)
        assertTrue(result.refs.single().figure)

        val caption = result.annotation.semanticParagraphs()[1]
        assertEquals(ParagraphStyle.CAPTION, caption.style)
        val italic = caption.spans.single()
        assertEquals(InlineEmphasis.ITALIC, italic.emphasis)
        assertEquals("the play", caption.text.substring(italic.start, italic.endExclusive))
    }

    @Test
    fun aDivFigureWithAPublisherCaptionClassKeepsItsPlate() {
        val result = extractEpubDocument(
            """
            <html><body>
              <div class="figure"><img src="images/diagram.png"/><p class="caption">A diagram.</p></div>
              <p>Prose follows.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("A diagram.", "Prose follows."), result.document.paragraphs)
        assertEquals(0, result.document.images.single().anchor)
        assertEquals(ParagraphStyle.CAPTION, result.annotation.semanticParagraphs().first().style)
    }

    @Test
    fun anSvgImageWithARawHrefIsAnchoredAboveTheCaption() {
        val result = extractEpubDocument(
            """
            <html><body>
              <svg xmlns="http://www.w3.org/2000/svg"><image href="images/raw.svg"/></svg>
              <p class="fig-caption">SVG plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("SVG plate."), result.document.paragraphs)
        assertEquals("images/raw.svg", result.refs.single().src)
        assertEquals(0, result.document.images.single().anchor)
    }

    @Test
    fun anSvgImageWithAnXlinkHrefIsAnchoredAboveTheCaption() {
        val result = extractEpubDocument(
            """
            <html xmlns:xlink="http://www.w3.org/1999/xlink"><body>
              <svg><image xlink:href="images/xlink.svg"/></svg>
              <p class="caption">Linked plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Linked plate."), result.document.paragraphs)
        assertEquals("images/xlink.svg", result.refs.single().src)
        assertEquals(0, result.document.images.single().anchor)
    }

    @Test
    fun anImageObjectWithNoProseSiblingStillAnchorsAboveItsCaption() {
        val result = extractEpubDocument(
            """
            <html><body>
              <object type="image/svg+xml" data="images/vector.svg"></object>
              <p class="image-caption">Vector plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Vector plate."), result.document.paragraphs)
        assertEquals("images/vector.svg", result.refs.single().src)
        assertEquals(0, result.document.images.single().anchor)
        assertEquals(ParagraphStyle.CAPTION, result.annotation.semanticParagraphs().single().style)
    }

    @Test
    fun anImageOnlyBlockIsNeverDiscardedWhenBlankBlocksAreFiltered() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p>Chapter.</p>
              <div class="image"><img src="images/plate.jpg"/></div>
              <p class="img-caption">The plate.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Chapter.", "The plate."), result.document.paragraphs)
        assertEquals(1, result.document.images.single().anchor)
        assertEquals("images/plate.jpg", result.refs.single().src)
    }

    @Test
    fun aStandaloneImagePairKeepsTheImageAboveTheCaptionText() {
        val result = extractEpubDocument(
            """
            <html><body>
              <p><img src="images/standalone.jpg" alt="Standalone"/></p>
              <p class="figure-caption">Standalone plate.</p>
              <p>Last line.</p>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Standalone plate.", "Last line."), result.document.paragraphs)
        assertEquals(0, result.document.images.single().anchor)
        assertEquals("Standalone plate.", result.document.paragraphs[result.document.images.single().anchor])
    }
}

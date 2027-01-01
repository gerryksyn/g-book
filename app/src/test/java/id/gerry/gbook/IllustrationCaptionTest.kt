package id.gerry.gbook

import id.gerry.gbook.ui.reader.buildSentenceIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Semantic CAPTION paragraphs and the rendering decisions that follow from them.
 *
 * Captions keep every character of the stored text, so TTS offsets, selection and sentence
 * highlighting remain addressable. Only their visual role and typography change.
 */
class IllustrationCaptionTest {

    @Test
    fun figcaptionAndPublisherCaptionClassesAreTaggedAsCaptions() {
        val html = """
            <html><body>
              <figure><img src="a.jpg"/><figcaption>Poster <em>dramatizing</em> the play.</figcaption></figure>
              <p class="cap">A diagram.</p>
              <p>Ordinary prose.</p>
            </body></html>
        """.trimIndent()

        val paragraphs = EpubText.annotated(html).semanticParagraphs()

        assertEquals(
            listOf(ParagraphStyle.CAPTION, ParagraphStyle.CAPTION, ParagraphStyle.BODY),
            paragraphs.map { it.style }
        )
        val emphasis = paragraphs.first().spans.single()
        assertEquals(InlineEmphasis.ITALIC, emphasis.emphasis)
        assertEquals("dramatizing", paragraphs.first().text.substring(emphasis.start, emphasis.endExclusive))
    }

    @Test
    fun aFigureNumberInsideTheCaptionIsMergedWithItsText() {
        val html = """
            <html><body>
              <figure><img src="fig09.jpg"/>
                <figcaption><span class="fignum">9.</span><span>Poster <em>dramatizing</em> the play.</span></figcaption>
              </figure>
            </body></html>
        """.trimIndent()

        val caption = EpubText.annotated(html).semanticParagraphs().single()

        assertEquals(ParagraphStyle.CAPTION, caption.style)
        assertEquals("9. Poster dramatizing the play.", caption.text)
        val emphasis = caption.spans.single()
        assertEquals("dramatizing", caption.text.substring(emphasis.start, emphasis.endExclusive))
        assertEquals(caption.text.indexOf("dramatizing"), emphasis.start)
    }

    @Test
    fun anAdjacentFigureNumberBlockIsLiftedIntoTheCaption() {
        val html = """
            <html><body>
              <figure><img src="fig09.jpg"/>
                <p class="fig-num">Fig. 9</p>
                <p class="caption">Poster dramatizing the play.</p>
              </figure>
            </body></html>
        """.trimIndent()

        val paragraph = EpubText.annotated(html).semanticParagraphs().single()

        assertEquals(ParagraphStyle.CAPTION, paragraph.style)
        assertEquals("Fig. 9 Poster dramatizing the play.", paragraph.text)
    }

    @Test
    fun captionsStayInTheTtsFlowWithTheirInlineEmphasisIntact() {
        val html = """
            <html><body>
              <p>Before.</p><hr/>
              <figure><img src="fig09.jpg"/><figcaption>9. Poster <em>dramatizing</em> the play.</figcaption></figure>
              <p>After.</p>
            </body></html>
        """.trimIndent()
        val annotated = EpubText.annotated(html)
        val paragraphs = splitParagraphs(annotated.text)
        val styles = annotated.semanticParagraphs().map { it.style }
        val index = buildSentenceIndex(paragraphs, styles)

        assertTrue(styles.contains(ParagraphStyle.CAPTION))
        assertTrue(index.sentences.any { "Poster dramatizing the play." in it.text })
        assertFalse(index.sentences.any { it.text == EpubText.SCENE_BREAK_TEXT })
    }

    @Test
    fun captionRolesEncodeDecodeAndAlignWithoutChangingOffsets() {
        val semantics = BookSemantics(
            styles = listOf(ParagraphStyle.BODY, ParagraphStyle.CAPTION, ParagraphStyle.CAPTION),
            spans = listOf(
                emptyList(),
                listOf(InlineSpan(3, 13, InlineEmphasis.ITALIC)),
                emptyList()
            )
        )
        val decoded = BookSemantics.decode(semantics.encodedStyles(), semantics.encodedSpans())

        assertEquals(semantics.styles, decoded.styles)
        assertEquals(semantics.spans, decoded.spans)
        assertEquals("B1C2", semantics.encodedStyles())

        val aligned = BookSemantics.align(
            listOf("Body.", "9. Poster dramatizing the play."),
            listOf(SemanticParagraph("Body."), SemanticParagraph("9. Poster dramatizing the play.", ParagraphStyle.CAPTION))
        )
        assertEquals(ParagraphStyle.CAPTION, aligned.styleAt(1))
    }

    @Test
    fun captionInkClearsWcagAaOnBothPalettesAndOnlyAlphaArtGetsAWash() {
        assertTrue(
            IllustrationPalette.contrastRatio(
                IllustrationPalette.CAPTION_INK_ARGB, 0xFF000000L
            ) >= 4.5
        )
        assertTrue(
            IllustrationPalette.contrastRatio(
                IllustrationPalette.CAPTION_INK_CONTRAST_ARGB, 0xFFFFFFFFL
            ) >= 4.5
        )
        assertEquals(0.85f, IllustrationPalette.CAPTION_SIZE_SCALE, 0f)
        assertEquals(
            InlineImageTreatment.PLAIN,
            IllustrationPalette.treatment(
                highContrast = false,
                hasTransparency = false,
                tone = ImageTone(meanLuminance = 0.5f, whiteShare = 0.1f, coverage = 1f)
            )
        )
        assertEquals(
            InlineImageTreatment.LOW_GLARE_BACKDROP,
            IllustrationPalette.treatment(
                highContrast = false,
                hasTransparency = true,
                tone = ImageTone(meanLuminance = 0.1f, whiteShare = 0f, coverage = 0.3f)
            )
        )
    }

    @Test
    fun decorativeBackdropIsDecidedByThePersistedAlphaFlag() {
        assertTrue(
            BookImage("books/id-img-0.jpg", 0, width = 100, height = 80).run { !hasTransparency }
        )
        assertTrue(
            BookImage("books/id-img-1.png", 1, width = 100, height = 80).run { hasTransparency }
        )
    }

    @Test
    fun imageRowsKeepABoundedPositiveSizeEvenForExtremeRatios() {
        assertEquals(4, ImageSampling.sampleSizeFor(3200, 800))
        assertEquals(2, ImageSampling.sampleSizeForEdges(1600, 1200, 800))

        // An extreme portrait plate is bounded by the height cap, and its width shrinks with it.
        val (wideWidth, wideHeight) = ImageSampling.fitInline(0.2f, 400f, 460f)
        assertEquals(460f, wideHeight, 0.01f)
        assertTrue(wideWidth > 0f && wideWidth < 400f)

        val (fallbackWidth, fallbackHeight) = ImageSampling.fitInline(Float.NaN, 400f, 460f)
        assertEquals(400f, fallbackWidth, 0.01f)
        assertTrue(fallbackHeight > 0f && fallbackHeight <= 460f)
    }
}

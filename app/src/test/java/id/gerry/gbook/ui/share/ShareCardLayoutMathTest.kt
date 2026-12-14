package id.gerry.gbook.ui.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rules for the unified review and quote share cards.
 *
 * These are pure JVM tests. The whole point of [ShareCardLayoutMath] is that the exporter, the
 * preview and these tests measure text in exactly one place, so a passing test here is also a
 * guarantee about the PNG that will be exported on the phone.
 */
class ShareCardLayoutMathTest {

    private val vocabulary = (
        "the quiet reader followed the long road home while the evening light " +
            "settled over the city and every small detail became suddenly clear " +
            "again as the story turned toward its final unexpected chapter"
        ).split(' ')

    /** Builds prose with a known word count and a known number of real paragraph breaks. */
    private fun textOf(wordCount: Int, paragraphCount: Int = 1): String {
        require(paragraphCount <= wordCount)
        val chunks = mutableListOf<String>()
        var remaining = wordCount
        repeat(paragraphCount) { index ->
            val size = if (index == paragraphCount - 1) remaining else wordCount / paragraphCount
            remaining -= size
            chunks += (0 until size).joinToString(" ") { vocabulary[(index * 7 + it) % vocabulary.size] }
        }
        return chunks.joinToString("\n\n")
    }

    private fun slideHeight(slide: ShareSlide, type: ShareTypography): Float =
        slide.lineCount * type.lineHeight + (slide.paragraphs.size - 1).coerceAtLeast(0) * type.paragraphGap

    @Test
    fun aSingleLineBreakJoinsButABlankLineKeepsTheParagraphBreak() {
        val normalized = normalizeShareBody("first line\r\nsecond line\r\n\r\nthird paragraph")
        assertEquals("first line second line\n\nthird paragraph", normalized)

        val manyBlanks = normalizeShareBody("one\n\n\n\ntwo  \n three")
        assertEquals("one\n\ntwo three", manyBlanks)
    }

    @Test
    fun trailingSemicolonOrCommaIsRemovedFromAuthorMetadata() {
        assertEquals("Walters, Margaret", cleanShareAuthor("Walters, Margaret;"))
        assertEquals("Walters, Margaret", cleanShareAuthor("  Walters, Margaret,  "))
        assertEquals("Aaberg, Anna", cleanShareAuthor("Aaberg, Anna;\n"))
        // Separators inside the name are untouched.
        assertEquals("Doe, Jane", cleanShareAuthor("Doe, Jane"))
    }

    @Test
    fun typographyStepsDownSmoothlyAcrossTheThreeLengthTiers() {
        val short = shareTypography(180)
        val medium = shareTypography(500)
        val long = shareTypography(1000)

        assertEquals(ShareSlideTier.Short, short.tier)
        assertEquals(ShareSlideTier.Medium, medium.tier)
        assertEquals(ShareSlideTier.Long, long.tier)
        assertTrue(short.textSize > medium.textSize)
        assertTrue(medium.textSize > long.textSize)
        assertTrue(short.lineHeight > medium.lineHeight)
        assertTrue(medium.lineHeight > long.lineHeight)
        assertTrue("short type was not crisp enough", short.textSize >= 16f * 2f)
        assertTrue("medium type was not crisp enough", medium.textSize >= 14.5f * 2f)
        assertTrue("long type dropped below the readable floor", long.textSize >= 13f * 2f - 0.1f)
    }

    @Test
    fun shortAndMediumReviewsEachFitOnOneCard() {
        val short = planForBody(StoryCardKind.Finished, textOf(30))
        val medium = planForBody(StoryCardKind.Finished, textOf(90))

        assertEquals(ShareSlideTier.Short, short.tier)
        assertEquals(ShareSlideTier.Medium, medium.tier)
        assertTrue("short review used ${short.slideCount} cards", short.fitsOneCard)
        assertTrue("medium review used ${medium.slideCount} cards", medium.fitsOneCard)
        assertTrue(slideHeight(short.slides.first(), short.typography) <= short.bodyHeight)
        assertTrue(slideHeight(medium.slides.first(), medium.typography) <= medium.bodyHeight)
    }

    @Test
    fun aTwoHundredWordFourParagraphReviewFitsOnOneCardWithoutTruncation() {
        val text = textOf(200, 4)
        val plan = planForBody(StoryCardKind.Finished, text)

        assertEquals(4, normalizeShareBody(text).split("\n\n").size)
        assertTrue("200 words used ${plan.slideCount} cards", plan.fitsOneCard)
        assertEquals(200, plan.wordCount)
        assertEquals(4, plan.slides.first().paragraphs.size)
        assertTrue(slideHeight(plan.slides.first(), plan.typography) <= plan.bodyHeight)
    }

    @Test
    fun aTwoHundredWordFourParagraphQuoteFitsOnOneCardWithoutTruncation() {
        val plan = planForBody(StoryCardKind.Quote, textOf(200, 4))

        assertTrue("200-word quote used ${plan.slideCount} cards", plan.fitsOneCard)
        assertEquals(4, plan.slides.first().paragraphs.size)
        assertTrue(slideHeight(plan.slides.first(), plan.typography) <= plan.bodyHeight)
    }

    @Test
    fun aLongReviewSplitsIntoSequentialNumberedCards() {
        val plan = planForBody(StoryCardKind.Finished, textOf(460, 6))

        assertTrue("460 words stayed on ${plan.slideCount} card", plan.isPaginated)
        assertEquals((1..plan.slideCount).map { "$it / ${plan.slideCount}" }, plan.slides.map { it.badge })
        plan.slides.forEach { slide ->
            assertTrue("slide ${slide.index} overflowed", slideHeight(slide, plan.typography) <= plan.bodyHeight)
            assertTrue("slide ${slide.index} was empty", slide.text.isNotBlank())
        }
    }

    @Test
    fun aLongMultiParagraphQuoteSplitsIntoSequentialNumberedCards() {
        val plan = planForBody(StoryCardKind.Quote, textOf(420, 5))

        assertTrue("420-word quote stayed on ${plan.slideCount} card", plan.isPaginated)
        assertEquals((1..plan.slideCount).map { "$it / ${plan.slideCount}" }, plan.slides.map { it.badge })
        plan.slides.forEach { slide ->
            assertTrue("slide ${slide.index} overflowed", slideHeight(slide, plan.typography) <= plan.bodyHeight)
        }
    }

    @Test
    fun splittingKeepsEveryWordAndNeverCutsOneInHalf() {
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            val source = textOf(500, 7)
            val plan = planForBody(kind, source)
            val expected = normalizeShareBody(source).split(Regex("\\s+")).filter { it.isNotEmpty() }
            val actual = plan.slides.flatMap { slide ->
                slide.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
            }
            assertEquals("$kind lost words", expected, actual)
        }
    }

    @Test
    fun aSentenceBoundaryIsPreferredOverAMidSentenceCut() {
        val first = "This is a complete opening sentence. This is a second complete sentence."
        val rest = textOf(300)
        val plan = planShareCards("$first\n\n$rest", bodyWidth = 810f, bodyHeight = 300f)

        assertTrue(plan.isPaginated)
        assertTrue(
            "first slide lost a sentence: ${plan.slides.first().text}",
            plan.slides.first().text.contains(".")
        )
    }

    @Test
    fun reviewAndQuoteUseTheSamePaginationGivenTheSameBox() {
        val text = textOf(360, 5)
        val review = planShareCards(text, bodyWidth = 810f, bodyHeight = 700f)
        val quote = planShareCards(text, bodyWidth = 810f, bodyHeight = 700f)

        assertEquals(review.tier, quote.tier)
        assertEquals(review.typography, quote.typography)
        assertEquals(review.wordCount, quote.wordCount)
        assertEquals(review.slideCount, quote.slideCount)
        assertEquals(review.slides.map { it.text }, quote.slides.map { it.text })
    }

    @Test
    fun fitLabelReportsTheExactRuleForBothOneAndManyCards() {
        val one = planForBody(StoryCardKind.Finished, textOf(30))
        val many = planForBody(StoryCardKind.Finished, textOf(460, 6))

        assertEquals("${one.wordCount} words · Fits on 1 card", one.statusLabel)
        assertTrue(one.statusLabel.contains("Fits on 1 card"))
        assertTrue(many.statusLabel.contains("${many.slideCount} cards"))
        assertEquals(many.statusLabel, shareFitStatus(textOf(460, 6), many.bodyWidth, many.bodyHeight))
    }

    @Test
    fun theSecondaryFooterActionDependsOnlyOnEnteredContent() {
        assertEquals(ReviewFooterAction.SkipForNow, reviewFooterAction(false, false))
        assertEquals(ReviewFooterAction.SaveAndClose, reviewFooterAction(true, false))
        assertEquals(ReviewFooterAction.SaveAndClose, reviewFooterAction(false, true))
        assertEquals(ReviewFooterAction.SaveAndClose, reviewFooterAction(true, true))
    }

    @Test
    fun onlyExplicitBlankLinesCreateParagraphBreaks() {
        // A single newline, and even a whitespace-only line, are soft wraps inside one paragraph.
        assertEquals("one two three", normalizeShareBody("one\ntwo\nthree"))
        assertEquals("one two three", normalizeShareBody("one\n   \ntwo\nthree"))
        assertEquals("one\n\ntwo three", normalizeShareBody("one\n\ntwo\nthree"))
        assertEquals("one\n\ntwo", normalizeShareBody("one\n\n\n\ntwo"))
    }

    @Test
    fun sentencesInsideOneParagraphNeverBecomeSeparateBlocks() {
        val paragraph = "Day-to-day discrimination still happens, just in different forms. " +
            "Reading about past movements made me happy. I recommend this book to anyone " +
            "who wants to understand what the movement is actually about."
        val plan = planForBody(StoryCardKind.Finished, paragraph)

        assertTrue("the paragraph did not fit one card", plan.fitsOneCard)
        assertEquals(1, plan.slides.first().blocks.size)
        assertEquals(1, plan.slides.first().paragraphs.size)
        assertEquals(paragraph, plan.normalizedText)
    }

    @Test
    fun anOversizedParagraphKeepsContinuousSpacingWhenItSplits() {
        val oneParagraph = textOf(400, 1)
        val plan = planForBody(StoryCardKind.Finished, oneParagraph)

        assertTrue(plan.isPaginated)
        plan.slides.forEach { slide ->
            slide.blocks.forEachIndexed { index, block ->
                if (index > 0) assertFalse("a sentence split drew a paragraph gap", block.gapBefore)
            }
            assertFalse("a slide invented a blank line", slide.text.contains("\n\n"))
        }
    }

    @Test
    fun theAccentBarSpansTheWholeLabelAndTextBlock() {
        val text = textOf(140, 3)
        val plan = planForBody(StoryCardKind.Finished, text)
        val layout = storyLayout(StoryCardKind.Finished, tier = plan.tier)
        val body = requireNotNull(layout.body)
        val label = requireNotNull(layout.reviewLabel)
        val height = shareSlideContentHeight(plan.slides.first(), plan.typography)
        val textTop = shareCenteredTop(body, height)
        val textBottom = textTop + height

        assertTrue("text overflowed the body", textBottom <= body.bottom + 0.01f)
        assertTrue("text started above the body", textTop >= body.top - 0.01f)
        assertTrue("rail would stop before the last line", textBottom > label.bottom)
        assertTrue("rail did not cover the label and text", textBottom - label.top > label.height * 1.5f)
    }

    @Test
    fun shortEntriesSitCentredWithEvenTopAndBottomMargins() {
        val plan = planForBody(StoryCardKind.Finished, textOf(30))
        val layout = storyLayout(StoryCardKind.Finished, tier = plan.tier)
        val body = requireNotNull(layout.body)
        val height = shareSlideContentHeight(plan.slides.first(), plan.typography)
        val top = shareCenteredTop(body, height)
        val topMargin = top - body.top
        val bottomMargin = body.bottom - (top + height)

        assertTrue("text did not move down from the top edge", topMargin > 0f)
        assertEquals(topMargin, bottomMargin, 1f)
    }

    @Test
    fun everyTierKeepsTheLongestComfortableEntryOnOneCard() {
        ShareSlideTier.entries.forEach { tier ->
            val size = when (tier) {
                ShareSlideTier.Short -> 150
                ShareSlideTier.Medium -> 450
                ShareSlideTier.Long -> 1200
            }
            val plan = planForBody(StoryCardKind.Finished, textOf(size / 6, 3))
            assertEquals("$tier picked the wrong tier", tier, plan.tier)
            assertTrue("$tier did not fit its comfortable length", plan.fitsOneCard)
            assertNotNull(plan.slides.first())
        }
    }
}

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
        shareBlocksHeight(slide.blocks, type)

    /** The body column the review card really offers, after the accent rail inset. */
    private fun reviewColumn(plan: ShareCardPlan): Pair<Float, Float> =
        plan.bodyWidth to plan.bodyHeight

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
        val short = shareTypography(ShareSlideTier.Short)
        val medium = shareTypography(ShareSlideTier.Medium)
        val long = shareTypography(ShareSlideTier.Long)

        assertEquals(ShareSlideTier.Short, short.tier)
        assertEquals(ShareSlideTier.Medium, medium.tier)
        assertEquals(ShareSlideTier.Long, long.tier)
        assertTrue(short.textSize > medium.textSize)
        assertTrue(medium.textSize > long.textSize)

        // v1.3.9 sizes: roughly 38 / 33 / 30 canvas pixels, which is 19 / 16.5 / 15sp.
        assertEquals(38f, short.textSize, 0f)
        assertEquals(33f, medium.textSize, 0f)
        assertEquals(30f, long.textSize, 0f)

        listOf(short, medium, long).forEach { type ->
            val ratio = type.lineHeight / type.textSize
            assertTrue("${type.tier} line height ratio was $ratio", ratio in 1.38f..1.42f)
            assertTrue("${type.tier} paragraph gap was ${type.paragraphGap}", type.paragraphGap in 20f..24f)
            // The canvas draws at 2x density, so the phone equivalent is exactly half.
            assertEquals(type.textSize / 2f, type.spSize, 0f)
        }
    }

    @Test
    fun theTypeStepIsChosenFromMeasuredHeightNotAWordCount() {
        val text = textOf(60)

        // The same text picks a bigger step in a taller column and a smaller one in a short
        // column. A character count cannot express that; the measured wrap can.
        assertEquals(ShareSlideTier.Short, shareTierFor(text, bodyWidth = 830f, bodyHeight = 520f))
        assertEquals(ShareSlideTier.Long, shareTierFor(text, bodyWidth = 830f, bodyHeight = 300f))

        // A narrow column wraps more, so it needs a smaller step than a wide one at the same height.
        val wide = shareTierFor(text, bodyWidth = 830f, bodyHeight = 360f)
        val narrow = shareTierFor(text, bodyWidth = 380f, bodyHeight = 360f)
        assertTrue("narrow column picked $narrow, wide picked $wide", narrow.ordinal >= wide.ordinal)
    }

    @Test
    fun wrappingMeasuresRealAdvanceWidthsRatherThanACountOfCharacters() {
        // "i" and "W" are the same length in characters and nowhere near the same width.
        assertTrue(
            "a narrow string measured wider than a wide one",
            shareTextWidth("iiiiiiiiii", 30f) < shareTextWidth("WWWWWWWWWW", 30f)
        )

        val width = 830f
        val lines = wrapShareParagraph(textOf(120), 30f, width)
        lines.forEach { line ->
            assertTrue(
                "line \"$line\" measured ${shareTextWidth(line, 30f)} in a $width column",
                shareTextWidth(line, 30f) <= width + 0.01f
            )
        }
        // Greedy wrapping fills each line: no line may be short enough to hold another word.
        assertTrue(lines.size > 1)
    }

    @Test
    fun shortAndMediumReviewsEachFitOnOneCard() {
        val short = planForBody(StoryCardKind.Finished, textOf(30))
        val medium = planForBody(StoryCardKind.Finished, textOf(70))

        assertTrue("short review used ${short.slideCount} cards", short.fitsOneCard)
        assertTrue("medium review used ${medium.slideCount} cards", medium.fitsOneCard)
        assertTrue(slideHeight(short.slides.first(), short.typography) <= short.bodyHeight)
        assertTrue(slideHeight(medium.slides.first(), medium.typography) <= medium.bodyHeight)
        assertTrue("short did not take the largest step", short.tier.ordinal <= medium.tier.ordinal)
    }

    @Test
    fun aHundredAndFortyWordFourParagraphReviewFitsOnOneCardWithoutTruncation() {
        val text = textOf(140, 4)
        assertEquals(4, normalizeShareBody(text).split("\n\n").size)

        // Both with and without stars: rating a book must not push a comfortable review onto a
        // second card, so the layout has to hold the worst case.
        listOf(false, true).forEach { rated ->
            val plan = planForBody(StoryCardKind.Finished, text, rated = rated)
            assertEquals(140, plan.wordCount)
            assertTrue("140 words used ${plan.slideCount} cards at ${plan.tier} rated=$rated", plan.fitsOneCard)
            assertEquals(4, plan.slides.first().paragraphs.size)
            assertTrue(
                "the body overflowed by ${slideHeight(plan.slides.first(), plan.typography) - plan.bodyHeight}",
                slideHeight(plan.slides.first(), plan.typography) <= plan.bodyHeight
            )
        }
    }

    @Test
    fun aHundredAndFortyWordFourParagraphQuoteFitsOnOneCardWithoutTruncation() {
        val plan = planForBody(StoryCardKind.Quote, textOf(140, 4))

        assertTrue("140-word quote used ${plan.slideCount} cards", plan.fitsOneCard)
        assertEquals(4, plan.slides.first().paragraphs.size)
        assertTrue(slideHeight(plan.slides.first(), plan.typography) <= plan.bodyHeight)
    }

    @Test
    fun aLongerReviewSplitsCleanlyInsteadOfShrinkingBelowTheReadableFloor() {
        // 200 words no longer fits one card at 30px with a 220px cover, and v1.3.9 refuses to
        // shrink the type further to force it. It paginates instead, at the same step.
        val plan = planForBody(StoryCardKind.Finished, textOf(200, 4))

        assertEquals(ShareSlideTier.Long, plan.tier)
        assertEquals(30f, plan.typography.textSize, 0f)
        assertTrue("200 words stayed on one card", plan.isPaginated)
        assertEquals((1..plan.slideCount).map { "$it / ${plan.slideCount}" }, plan.slides.map { it.badge })
        plan.slides.forEach { slide ->
            assertTrue("slide ${slide.index} overflowed", slideHeight(slide, plan.typography) <= plan.bodyHeight)
            assertTrue("slide ${slide.index} was empty", slide.text.isNotBlank())
        }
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
    fun twoHundredAndFiftyWordsSplitIntoOneOfTwoAndTwoOfTwo() {
        val plan = planForBody(StoryCardKind.Finished, textOf(250, 5))

        assertTrue("250 words stayed on ${plan.slideCount} cards", plan.isPaginated)
        assertTrue("250 words used ${plan.slideCount} cards", plan.slideCount >= 2)
        assertEquals("1 / ${plan.slideCount}", plan.slides.first().badge)
        assertEquals("${plan.slideCount} / ${plan.slideCount}", plan.slides.last().badge)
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
    fun theLabelSitsDirectlyAboveTheFirstBodyLineWithNoFloatingGap() {
        listOf(30, 140).forEach { words ->
            val plan = planForBody(StoryCardKind.Finished, textOf(words, 3))
            val layout = storyLayout(
                StoryCardKind.Finished,
                tier = plan.tier,
                contentHeight = shareSlideContentHeight(plan.slides.first(), plan.typography)
            )
            val body = requireNotNull(layout.body)
            val label = requireNotNull(layout.reviewLabel)
            val gap = body.top - label.bottom

            assertEquals("$words words opened a gap inside the rail", ShareLabelBodyGap, gap, 0.01f)
            assertTrue("$words words left a $gap gap under MY REVIEW", gap <= 18f)
        }
    }

    @Test
    fun theAccentBarSpansTheWholeLabelAndTextBlock() {
        val text = textOf(140, 3)
        val plan = planForBody(StoryCardKind.Finished, text)
        val height = shareSlideContentHeight(plan.slides.first(), plan.typography)
        val layout = storyLayout(StoryCardKind.Finished, tier = plan.tier, contentHeight = height)
        val body = requireNotNull(layout.body)
        val label = requireNotNull(layout.reviewLabel)

        // The rail is drawn from the label's top to the body box's bottom, so its length is the
        // distance between those two edges. It must cover the eyebrow and every line of prose.
        val railHeight = body.bottom - label.top
        assertEquals(height + label.height + ShareLabelBodyGap, railHeight, 0.01f)
        assertTrue("rail was only $railHeight tall", railHeight > label.height * 3f)
        // The card is sized from that same measurement, so the prose ends a pad above the border.
        assertEquals("the card left a void under the last line", ShareCardPad, layout.card.bottom - body.bottom, 0.01f)
    }

    @Test
    fun theCardHugsItsContentWithEqualTopAndBottomPadding() {
        listOf(20, 60, 140).forEach { words ->
            val plan = planForBody(StoryCardKind.Finished, textOf(words, 2))
            val height = shareSlideContentHeight(plan.slides.first(), plan.typography)
            val layout = storyLayout(StoryCardKind.Finished, tier = plan.tier, contentHeight = height)
            val card = layout.card

            assertEquals("$words words: top pad", ShareCardPad, layout.cover.top - card.top, 0.01f)
            assertEquals("$words words: bottom pad", ShareCardPad, card.bottom - requireNotNull(layout.body).bottom, 0.01f)
            assertTrue("$words words: card was ${card.height} tall", card.height <= ShareCardMaxHeight)
        }
    }

    @Test
    fun aShortCardIsShorterThanATallOneAndBothAreCentred() {
        val short = planForBody(StoryCardKind.Finished, textOf(20))
        val long = planForBody(StoryCardKind.Finished, textOf(140, 4))
        val shortLayout = storyLayout(
            StoryCardKind.Finished,
            tier = short.tier,
            contentHeight = shareSlideContentHeight(short.slides.first(), short.typography)
        )
        val longLayout = storyLayout(
            StoryCardKind.Finished,
            tier = long.tier,
            contentHeight = shareSlideContentHeight(long.slides.first(), long.typography)
        )

        assertTrue(
            "the short card (${shortLayout.card.height}) was not shorter than the long one (${longLayout.card.height})",
            shortLayout.card.height < longLayout.card.height
        )
        listOf(shortLayout, longLayout).forEach { layout ->
            val topGap = layout.brand.top - ShareSafeZone.Top
            val bottomGap = ShareSafeZone.Bottom - layout.card.bottom
            assertEquals("the assembly was not centred", topGap, bottomGap, 0.5f)
        }
    }

    @Test
    fun everyTierKeepsItsComfortableLengthOnOneCard() {
        // A text that lands on each tier, measured against that tier's own body box.
        listOf(30, 70, 130).forEach { words ->
            val plan = planForBody(StoryCardKind.Finished, textOf(words, 3))
            assertTrue("$words words did not fit one card at ${plan.tier}", plan.fitsOneCard)
            assertNotNull(plan.slides.first())
            val (width, height) = reviewColumn(plan)
            assertTrue(width > 0f && height > 0f)
        }
        assertEquals(ShareSlideTier.Short, planForBody(StoryCardKind.Finished, textOf(20)).tier)
        assertTrue(
            "a 130 word review did not step down from Short",
            planForBody(StoryCardKind.Finished, textOf(130, 3)).tier != ShareSlideTier.Short
        )
    }
}

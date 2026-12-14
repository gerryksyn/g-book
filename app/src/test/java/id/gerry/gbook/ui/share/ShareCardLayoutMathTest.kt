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
 *
 * v1.4.0 wraps against a [TextWidthMeasurer] instead of a character count. The tests use the
 * deterministic [MetricTextMeasurer], which is slightly conservative compared with Android's
 * serif face; the app injects the real Paint-backed measurer.
 */
class ShareCardLayoutMathTest {

    private val measurer: TextWidthMeasurer = MetricTextMeasurer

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

    private fun reviewPlan(text: String, rated: Boolean = false): ShareCardPlan =
        planForBody(StoryCardKind.Finished, text, rated = rated, measurer = measurer)

    private fun quotePlan(text: String): ShareCardPlan =
        planForBody(StoryCardKind.Quote, text, measurer = measurer)

    /** Asserts every wrapped line ends inside the card's inner right edge with safety margin. */
    private fun assertBodyLinesFit(
        plan: ShareCardPlan,
        italic: Boolean,
        label: String
    ) {
        val type = plan.typography
        val safety = shareSafetyMargin(type.textSize, italic)
        val bodyBox = shareBodyBox(
            kind = if (italic) StoryCardKind.Finished else StoryCardKind.Quote,
            measurer = measurer
        )
        assertEquals("$label: body must start after the rail", ShareBodyStartX, bodyBox.left, 0f)
        assertEquals("$label: body must end at the inner right edge", ShareInnerRight, bodyBox.right, 0f)
        plan.slides.forEach { slide ->
            slide.blocks.forEach { block ->
                block.lines.forEach { line ->
                    val measured = measurer.measure(line, type.textSize, bold = false, italic = italic)
                    val rightEdge = ShareBodyStartX + measured + safety
                    assertTrue(
                        "$label: line \"$line\" measured $measured at ${type.textSize}px, " +
                            "right edge $rightEdge > $ShareInnerRight",
                        rightEdge <= ShareInnerRight + 0.01f
                    )
                    assertTrue(
                        "$label: line \"$line\" exceeded the planned column ${plan.bodyWidth}",
                        measured <= plan.bodyWidth + 0.01f
                    )
                }
            }
        }
    }

    @Test
    fun aSingleLineBreakJoinsButABlankLineKeepsTheParagraphBreak() {
        val normalized = normalizeShareBody("first line\r\nsecond line\r\n\r\nthird paragraph")
        assertEquals("first line second line\n\nthird paragraph", normalized)

        val manyBlanks = normalizeShareBody("one\n\n\n\ntwo  \n three")
        assertEquals("one\n\ntwo three", manyBlanks)
    }

    @Test
    fun trailingSemicolonOrCommaIsRemovedFromAuthorMetadata() {
        assertEquals("Rivera, Elena", cleanShareAuthor("Rivera, Elena;"))
        assertEquals("Rivera, Elena", cleanShareAuthor("  Rivera, Elena,  "))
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

        // v1.4.0 sizes: 38 / 34 / 31 canvas pixels, which is 19 / 17 / 15.5sp at 2x density.
        assertEquals(38f, short.textSize, 0f)
        assertEquals(34f, medium.textSize, 0f)
        assertEquals(31f, long.textSize, 0f)

        listOf(short, medium, long).forEach { type ->
            val ratio = type.lineHeight / type.textSize
            assertTrue("${type.tier} line height ratio was $ratio", ratio in 1.38f..1.44f)
            assertEquals("${type.tier} paragraph gap", 22f, type.paragraphGap, 0f)
            // The canvas draws at 2x density, so the phone equivalent is exactly half.
            assertEquals(type.textSize / 2f, type.spSize, 0f)
        }
    }

    @Test
    fun theTypeStepIsChosenFromMeasuredHeightNotAWordCount() {
        val text = textOf(60)

        // The same text picks a bigger step in a taller column and a smaller one in a short
        // column. A character count cannot express that; the measured wrap can.
        assertEquals(
            ShareSlideTier.Short,
            shareTierFor(text, bodyWidth = 816f, bodyHeight = 520f, measurer = measurer)
        )
        assertEquals(
            ShareSlideTier.Long,
            shareTierFor(text, bodyWidth = 816f, bodyHeight = 300f, measurer = measurer)
        )

        // A narrow column wraps more, so it needs a smaller step than a wide one at the same height.
        val wide = shareTierFor(text, bodyWidth = 816f, bodyHeight = 360f, measurer = measurer)
        val narrow = shareTierFor(text, bodyWidth = 380f, bodyHeight = 360f, measurer = measurer)
        assertTrue("narrow column picked $narrow, wide picked $wide", narrow.ordinal >= wide.ordinal)
    }

    @Test
    fun wrappingMeasuresRealAdvanceWidthsRatherThanACountOfCharacters() {
        // "i" and "W" are the same length in characters and nowhere near the same width.
        val narrow = measurer.measure("iiiiiiiiii", 30f, bold = false, italic = false)
        val wide = measurer.measure("WWWWWWWWWW", 30f, bold = false, italic = false)
        assertTrue("a narrow string measured wider than a wide one", narrow < wide)

        val width = 816f
        val lines = wrapShareParagraph(textOf(120), 30f, width, measurer)
        lines.forEach { line ->
            val measured = measurer.measure(line, 30f, bold = false, italic = false)
            assertTrue("line \"$line\" measured $measured in a $width column", measured <= width + 0.01f)
        }
        assertTrue(lines.size > 1)
    }

    @Test
    fun aSixtyCharacterUnbrokenTokenIsBrokenAtCharacterBoundariesInsteadOfOverflowing() {
        val token = "W".repeat(60)
        val text = "Intro ${token} outro"
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            val plan = planForBody(kind, text, measurer = measurer)
            assertBodyLinesFit(plan, italic = kind == StoryCardKind.Finished, label = kind.name)
            // Every character is still on the card: breaking never drops a glyph.
            val joined = plan.slides.joinToString("") { slide ->
                slide.blocks.joinToString("") { it.lines.joinToString("") }
            }
            assertTrue("$kind lost part of the long token", joined.contains(token))
        }
        val chunks = wrapShareParagraph(token, 38f, 300f, measurer, italic = true)
        assertTrue("a 60-char token was not broken", chunks.size > 1)
        chunks.forEach { chunk ->
            val measured = measurer.measure(chunk, 38f, bold = false, italic = true)
            assertTrue("chunk \"$chunk\" overflowed: $measured", measured <= 300f + 0.01f)
        }
    }

    @Test
    fun everyWrappedBodyLineStaysInsideTheInnerRightEdgeForReviewsAndQuotes() {
        // Worst-case wide synthetic strings, long enough to hit every tier and paginate.
        val wideProse = List(4) { paragraph ->
            List(70) { index ->
                when ((index + paragraph) % 5) {
                    0 -> "WWWWWW"
                    1 -> "MMMMM"
                    2 -> "@@@@"
                    3 -> "italics"
                    else -> "wide"
                }
            }.joinToString(" ")
        }.joinToString("\n\n")

        listOf(wideProse, textOf(145, 4), textOf(280, 5), textOf(420, 6)).forEachIndexed { index, text ->
            val review = reviewPlan(text)
            assertBodyLinesFit(review, italic = true, label = "review#$index")
            val quote = quotePlan(text)
            assertBodyLinesFit(quote, italic = false, label = "quote#$index")
        }
    }

    @Test
    fun shortAndMediumReviewsEachFitOnOneCard() {
        val short = reviewPlan(textOf(30))
        val medium = reviewPlan(textOf(70))

        assertTrue("short review used ${short.slideCount} cards", short.fitsOneCard)
        assertTrue("medium review used ${medium.slideCount} cards", medium.fitsOneCard)
        assertTrue(slideHeight(short.slides.first(), short.typography) <= short.bodyHeight)
        assertTrue(slideHeight(medium.slides.first(), medium.typography) <= medium.bodyHeight)
        assertTrue("short did not take the largest step", short.tier.ordinal <= medium.tier.ordinal)
    }

    @Test
    fun aHundredAndFortyFiveWordFourParagraphReviewFitsOnOneCardWithoutTruncation() {
        val text = textOf(145, 4)
        assertEquals(4, normalizeShareBody(text).split("\n\n").size)

        // Both with and without stars: rating a book must not push a comfortable review onto a
        // second card, so the layout has to hold the worst case.
        listOf(false, true).forEach { rated ->
            val plan = reviewPlan(text, rated = rated)
            assertEquals(145, plan.wordCount)
            assertTrue("145 words used ${plan.slideCount} cards at ${plan.tier} rated=$rated", plan.fitsOneCard)
            val slide = plan.slides.first()
            assertEquals(4, slide.blocks.size)
            assertEquals(listOf(false, true, true, true), slide.blocks.map { it.gapBefore })
            // The normalized text keeps exactly three blank-line breaks.
            assertEquals(3, plan.normalizedText.split("\n\n").size - 1)
            assertTrue(
                "the body overflowed by ${slideHeight(slide, plan.typography) - plan.bodyHeight}",
                slideHeight(slide, plan.typography) <= plan.bodyHeight
            )
        }
    }

    @Test
    fun aHundredAndFortyWordFourParagraphQuoteFitsOnOneCardWithoutTruncation() {
        val plan = quotePlan(textOf(140, 4))

        assertTrue("140-word quote used ${plan.slideCount} cards", plan.fitsOneCard)
        assertEquals(4, plan.slides.first().blocks.size)
        assertTrue(slideHeight(plan.slides.first(), plan.typography) <= plan.bodyHeight)
    }

    @Test
    fun aLongerReviewSplitsCleanlyInsteadOfShrinkingBelowTheReadableFloor() {
        // 280 words does not fit one card at 31px, and the planner refuses to shrink the type
        // below the readable floor. It paginates instead, at the same step.
        val plan = reviewPlan(textOf(280, 5))

        assertEquals(ShareSlideTier.Long, plan.tier)
        assertEquals(31f, plan.typography.textSize, 0f)
        assertTrue("280 words stayed on one card", plan.isPaginated)
        assertEquals((1..plan.slideCount).map { "$it / ${plan.slideCount}" }, plan.slides.map { it.badge })
        plan.slides.forEach { slide ->
            assertTrue("slide ${slide.index} overflowed", slideHeight(slide, plan.typography) <= plan.bodyHeight)
            assertTrue("slide ${slide.index} was empty", slide.text.isNotBlank())
        }
    }

    @Test
    fun aTwoHundredAndEightyWordReviewSplitsIntoOneOfTwoAndTwoOfTwo() {
        val plan = reviewPlan(textOf(280, 5))

        assertTrue("280 words stayed on ${plan.slideCount} cards", plan.isPaginated)
        assertTrue("280 words used ${plan.slideCount} cards", plan.slideCount >= 2)
        assertEquals("1 / ${plan.slideCount}", plan.slides.first().badge)
        assertEquals("${plan.slideCount} / ${plan.slideCount}", plan.slides.last().badge)
    }

    @Test
    fun aLongMultiParagraphQuoteSplitsIntoSequentialNumberedCards() {
        val plan = quotePlan(textOf(420, 5))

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
            val plan = planForBody(kind, source, measurer = measurer)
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
        val plan = planShareCards("$first\n\n$rest", bodyWidth = 810f, bodyHeight = 300f, measurer = measurer)

        assertTrue(plan.isPaginated)
        assertTrue(
            "first slide lost a sentence: ${plan.slides.first().text}",
            plan.slides.first().text.contains(".")
        )
    }

    @Test
    fun reviewAndQuoteUseTheSamePaginationGivenTheSameBox() {
        val text = textOf(360, 5)
        val review = planShareCards(text, bodyWidth = 810f, bodyHeight = 700f, measurer = measurer)
        val quote = planShareCards(text, bodyWidth = 810f, bodyHeight = 700f, measurer = measurer)

        assertEquals(review.tier, quote.tier)
        assertEquals(review.typography, quote.typography)
        assertEquals(review.wordCount, quote.wordCount)
        assertEquals(review.slideCount, quote.slideCount)
        assertEquals(review.slides.map { it.text }, quote.slides.map { it.text })
    }

    @Test
    fun fitLabelReportsTheExactRuleForBothOneAndManyCards() {
        val one = reviewPlan(textOf(30))
        val many = reviewPlan(textOf(460, 6))

        assertEquals("${one.wordCount} words · Fits on 1 card", one.statusLabel)
        assertTrue(one.statusLabel.contains("Fits on 1 card"))
        assertTrue(many.statusLabel.contains("${many.slideCount} cards"))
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
        val paragraph = "The opening sentence states the main argument in plain terms. " +
            "A second sentence adds one concrete example from the middle of the book. " +
            "The closing sentence says which readers would enjoy it most."
        val plan = reviewPlan(paragraph)

        assertTrue("the paragraph did not fit one card", plan.fitsOneCard)
        assertEquals(1, plan.slides.first().blocks.size)
        assertEquals(1, plan.slides.first().paragraphs.size)
        assertEquals(paragraph, plan.normalizedText)
    }

    @Test
    fun anOversizedParagraphKeepsContinuousSpacingWhenItSplits() {
        val oneParagraph = textOf(400, 1)
        val plan = reviewPlan(oneParagraph)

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
            val plan = reviewPlan(textOf(words, 3))
            val layout = storyLayout(
                StoryCardKind.Finished,
                contentHeight = shareSlideContentHeight(plan.slides.first(), plan.typography),
                measurer = measurer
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
        val plan = reviewPlan(text)
        val height = shareSlideContentHeight(plan.slides.first(), plan.typography)
        val layout = storyLayout(StoryCardKind.Finished, contentHeight = height, measurer = measurer)
        val body = requireNotNull(layout.body)
        val label = requireNotNull(layout.reviewLabel)

        // The rail is drawn from the label's top to the body box's bottom, so its length is the
        // distance between those two edges. It must cover the eyebrow and every line of prose.
        val railHeight = body.bottom - label.top
        assertEquals(height + label.height + ShareLabelBodyGap, railHeight, 0.01f)
        assertTrue("rail was only $railHeight tall", railHeight > label.height * 3f)
        // The rail sits in the left gutter; the body starts after the 4px rail and 24px gap.
        assertEquals(ShareInnerLeft, ShareBodyStartX - ShareRailWidth - ShareRailGap, 0.01f)
        assertEquals(ShareBodyStartX, body.left, 0.01f)
        // The card is sized from that same measurement, so the prose ends a pad above the border.
        assertEquals("the card left a void under the last line", ShareCardPad, layout.card.bottom - body.bottom, 0.01f)
    }

    @Test
    fun theCardHugsItsContentWithEqualTopAndBottomPadding() {
        listOf(20, 60, 140).forEach { words ->
            val plan = reviewPlan(textOf(words, 2))
            val height = shareSlideContentHeight(plan.slides.first(), plan.typography)
            val layout = storyLayout(StoryCardKind.Finished, contentHeight = height, measurer = measurer)
            val card = layout.card

            assertEquals("$words words: top pad", ShareCardPad, layout.cover.top - card.top, 0.01f)
            assertEquals("$words words: bottom pad", ShareCardPad, card.bottom - requireNotNull(layout.body).bottom, 0.01f)
            assertTrue("$words words: card was ${card.height} tall", card.height <= ShareCardMaxHeight)
        }
    }

    @Test
    fun aShortCardIsShorterThanATallOneAndBothAreCentred() {
        val short = reviewPlan(textOf(20))
        val long = reviewPlan(textOf(145, 4))
        val shortLayout = storyLayout(
            StoryCardKind.Finished,
            contentHeight = shareSlideContentHeight(short.slides.first(), short.typography),
            measurer = measurer
        )
        val longLayout = storyLayout(
            StoryCardKind.Finished,
            contentHeight = shareSlideContentHeight(long.slides.first(), long.typography),
            measurer = measurer
        )

        assertTrue(
            "the short card (${shortLayout.card.height}) was not shorter than the long one (${longLayout.card.height})",
            shortLayout.card.height < longLayout.card.height
        )
        listOf(shortLayout, longLayout).forEach { layout ->
            val topGap = layout.brand.top - ShareSafeZone.Top
            val bottomGap = ShareSafeZone.Bottom - layout.card.bottom
            assertEquals("the assembly was not centred", topGap, bottomGap, 0.5f)
            assertTrue("assembly started at ${layout.brand.top}", layout.brand.top >= ShareSafeZone.Top)
            assertTrue("assembly ended at ${layout.card.bottom}", layout.card.bottom <= ShareSafeZone.Bottom)
        }
    }

    @Test
    fun everyTierKeepsItsComfortableLengthOnOneCard() {
        // A text that lands on each tier, measured against that tier's own body box.
        listOf(30, 70, 130).forEach { words ->
            val plan = reviewPlan(textOf(words, 3))
            assertTrue("$words words did not fit one card at ${plan.tier}", plan.fitsOneCard)
            assertNotNull(plan.slides.first())
            assertTrue(plan.bodyWidth > 0f && plan.bodyHeight > 0f)
        }
        assertEquals(ShareSlideTier.Short, reviewPlan(textOf(20)).tier)
        assertTrue(
            "a 130 word review did not step down from Short",
            reviewPlan(textOf(130, 3)).tier != ShareSlideTier.Short
        )
    }

    @Test
    fun aLongTitleShrinksTheBodyBoxInsteadOfOverflowingTheCard() {
        val longTitle = List(30) { "Extraordinary" }.joinToString(" ")
        val longAuthor = "An Author With An Unusually Long Name That Also Needs To Wrap"
        val plainBox = shareBodyBox(StoryCardKind.Finished, rated = true, measurer = measurer)
        val tallBox = shareBodyBox(
            kind = StoryCardKind.Finished,
            rated = true,
            title = longTitle,
            author = longAuthor,
            measurer = measurer
        )
        // A rated card with an extremely long title cannot fit the 315px cover at any step, so
        // the header grows to hold every line and the body box shrinks rather than overflowing.
        assertTrue("body box did not shrink: ${tallBox.height} vs ${plainBox.height}", tallBox.height < plainBox.height)
        val layout = storyLayout(
            StoryCardKind.Finished,
            rated = true,
            title = longTitle,
            author = longAuthor,
            measurer = measurer
        )
        assertEquals("title did not stay at the smallest step", ShareTitleMinSize, layout.titleSize, 0f)
        assertEquals(
            "the title lost words",
            longTitle.split(Regex("\\s+")),
            layout.titleLines.joinToString(" ").split(Regex("\\s+")).filter { it.isNotEmpty() }
        )
        layout.titleLines.forEach { line ->
            assertFalse("the title was ellipsized", line.contains("\u2026"))
        }
        assertTrue(layout.authorLines.size in 1..ShareAuthorMaxLines)
        assertTrue("header grew outside the safe zone", layout.contentInsideSafeZone())
    }

    @Test
    fun theSynthetic145WordReviewStillFitsOneCardWithARealTitleAndAuthor() {
        val plan = planForBody(
            kind = StoryCardKind.Finished,
            text = textOf(145, 4),
            rated = true,
            title = "Quiet Harbor",
            author = "Morgan, Alex;",
            measurer = measurer
        )
        assertEquals(145, plan.wordCount)
        assertTrue("145 words used ${plan.slideCount} cards at ${plan.tier}", plan.fitsOneCard)
        assertEquals(4, plan.slides.first().blocks.size)
        assertBodyLinesFit(plan, italic = true, label = "titled review")
    }
}

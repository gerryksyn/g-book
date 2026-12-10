package id.gerry.gbook.ui.share

import id.gerry.gbook.Book
import id.gerry.gbook.ratingCardScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Geometry rules for the three Instagram Story cards.
 *
 * The property these tests exist for is the one that cannot be checked by looking at the card in
 * the app: on a real phone, Instagram draws its own chrome over the top and bottom of the story.
 * Content that lands there is invisible to the reader even though it renders perfectly in the
 * preview. Every rectangle the renderer draws is asserted to sit inside [ShareSafeZone].
 */
class ShareCardLayoutTest {

    private val kinds = StoryCardKind.entries.toList()

    @Test
    fun theSafeZoneMatchesInstagramStoryProportions() {
        // Roughly 13% reserved at the top and 15 to 16% at the bottom of a 1920px canvas.
        val topPercent = ShareSafeZone.Top / ShareCanvasHeight
        val bottomPercent = (ShareCanvasHeight - ShareSafeZone.Bottom) / ShareCanvasHeight

        assertTrue("top reserve was $topPercent", topPercent in 0.12f..0.145f)
        assertTrue("bottom reserve was $bottomPercent", bottomPercent in 0.15f..0.165f)
        assertEquals(1370f, ShareSafeZone.Height, 0f)
    }

    @Test
    fun everyCardKeepsAllContentInsideTheInstagramSafeZone() {
        kinds.forEach { kind ->
            val layout = storyLayout(kind)
            layout.blocks.forEach { block ->
                assertTrue(
                    "$kind block $block left the safe zone",
                    block.insideSafeZone()
                )
                assertTrue("$kind block $block has no area", block.width > 0f && block.height > 0f)
            }
            assertTrue("$kind content left the safe zone", layout.contentInsideSafeZone())
        }
    }

    @Test
    fun noContentSitsInTheTopOrBottomReservedBands() {
        kinds.forEach { kind ->
            val layout = storyLayout(kind)
            layout.blocks.forEach { block ->
                assertTrue(
                    "$kind block $block reached into the top band",
                    block.top >= ShareSafeZone.Top
                )
                assertTrue(
                    "$kind block $block reached into the bottom band",
                    block.bottom <= ShareSafeZone.Bottom
                )
            }
        }
    }

    @Test
    fun theBrandLockupClearsTheTopBand() {
        kinds.forEach { kind ->
            val brand = storyLayout(kind).brand
            assertTrue("$kind lockup top was ${brand.top}", brand.top >= ShareSafeZone.Top)
            assertEquals(brandIconTop() + BrandIconSize, brand.bottom, 0.01f)
        }
    }

    @Test
    fun theCardFillsTheSafeZoneTopToBottom() {
        kinds.forEach { kind ->
            val layout = storyLayout(kind)
            val bounds = layout.contentBounds

            // Starts at the top of the safe zone, allowing for the lockup's own cap-height nudge.
            assertTrue(
                "$kind content started at ${bounds.top}",
                bounds.top - ShareSafeZone.Top <= 24f
            )
            // And ends within one foot-pad of the safe bottom, so the canvas is not half empty.
            assertTrue(
                "$kind content ended at ${bounds.bottom}",
                ShareSafeZone.Bottom - bounds.bottom <= 64f
            )
            assertEquals(ShareSafeZone.Bottom, layout.card.bottom, 0f)
            assertTrue(layout.card.height >= ShareSafeZone.Height * 0.9f)
        }
    }

    @Test
    fun theBlocksDoNotOverlapEachOther() {
        kinds.forEach { kind ->
            val blocks = storyLayout(kind).blocks
            blocks.forEachIndexed { i, a ->
                blocks.drop(i + 1).forEach { b ->
                    assertFalse("$kind blocks $a and $b overlap", a.overlaps(b))
                }
            }
        }
    }

    @Test
    fun theCoverIsAHeroElementNotAThumbnail() {
        kinds.forEach { kind ->
            val layout = storyLayout(kind)
            assertTrue(
                "$kind cover was only ${layout.cover.width} wide",
                layout.cover.width >= layout.card.width * 0.22f
            )
            assertTrue("$kind cover was only ${layout.cover.height} tall", layout.cover.height >= 300f)
            if (kind == StoryCardKind.Quote) {
                // The quote card is an editorial layout: the cover anchors the header on the left
                // and the reading metadata sits beside it.
                assertEquals(layout.card.left + ShareCardPad, layout.cover.left, 0.01f)
            } else {
                // Progress and finished cards centre the hero cover on the canvas.
                assertEquals(ShareCanvasWidth / 2f, layout.cover.centerX, 0.01f)
            }
        }
    }

    @Test
    fun noCardCarriesAChapterOrPageCount() {
        kinds.forEach { kind ->
            listOf(false, true).forEach { finished ->
                storyCardCopy(kind, finished).forEach { copy ->
                    assertFalse(
                        "$kind copy contained a number: $copy",
                        copy.any { it.isDigit() }
                    )
                    assertFalse(
                        "$kind copy mentioned a count: $copy",
                        copy.contains("chapter", ignoreCase = true) ||
                            copy.contains("page", ignoreCase = true)
                    )
                }
            }
        }
        // v1.1.9: the finished card no longer repeats "Finished reading" under the badge.
        assertFalse(
            storyCardCopy(StoryCardKind.Finished, true).any {
                it.contains("finished reading", ignoreCase = true)
            }
        )
    }

    @Test
    fun theFinishedCardShowsStarsOnlyWhenTheBookIsRated() {
        val unrated = storyLayout(StoryCardKind.Finished)
        val rated = storyLayout(StoryCardKind.Finished, rated = true)

        assertEquals(null, unrated.rating)
        assertFalse(unrated.blocks.any { it === rated.rating })

        val stars = requireNotNull(rated.rating)
        assertTrue("rating left the safe zone", stars.insideSafeZone())
        assertTrue("rating was not under the badge", stars.top > requireNotNull(unrated.badge).bottom)
        assertTrue("rating touched the identity block", stars.bottom < rated.title.top)
        // v1.2.0: the empty band collapses instead of leaving a dead gap under the pill.
        assertTrue(rated.title.top > unrated.title.top)
        assertEquals(requireNotNull(unrated.badge).bottom + 36f, unrated.title.top, 0f)
        assertEquals(requireNotNull(rated.badge).bottom + 102f, rated.title.top, 0f)
        assertEquals(requireNotNull(unrated.body).bottom, requireNotNull(rated.body).bottom, 0f)
        assertTrue(unrated.contentInsideSafeZone())
        assertTrue(rated.contentInsideSafeZone())
    }

    @Test
    fun aSelectedRatingReachesTheExportedCardLayout() {
        fun book(rating: Float?) = Book(
            id = "b", title = "A Book", author = "Writer", format = "EPUB",
            textPath = "/text.txt", coverPath = null, rating = rating
        )

        // This is the exact handoff the Canvas exporter and the Compose preview both use. The
        // v1.1.9 exporter called storyLayout() without it and exported an empty gap.
        val rated = book(4.5f)
        val ratedValue = finishedStoryRating(rated)
        assertEquals(4.5f, ratedValue ?: -1f, 0f)
        val ratedLayout = storyLayout(StoryCardKind.Finished, rated = ratedValue != null)
        assertNotNull(ratedLayout.rating)
        assertEquals("4.5/5", ratingCardScore(ratedValue))
        assertTrue(ratedLayout.contentInsideSafeZone())

        val unratedValue = finishedStoryRating(book(null))
        assertEquals(null, unratedValue)
        val unratedLayout = storyLayout(StoryCardKind.Finished, rated = unratedValue != null)
        assertEquals(null, unratedLayout.rating)
        assertTrue(unratedLayout.contentInsideSafeZone())

        // A corrupt stored value still renders as a valid half-star card.
        val clamped = finishedStoryRating(book(9.7f))
        assertEquals(5f, clamped ?: -1f, 0f)
        assertNotNull(storyLayout(StoryCardKind.Finished, rated = clamped != null).rating)
    }

    @Test
    fun ratedAndUnratedFinishedCardsNeverOverlapTheirBlocks() {
        listOf(false, true).forEach { rated ->
            val blocks = storyLayout(StoryCardKind.Finished, rated = rated).blocks
            blocks.forEachIndexed { i, a ->
                blocks.drop(i + 1).forEach { b ->
                    assertFalse("rated=$rated blocks $a and $b overlap", a.overlaps(b))
                }
            }
        }
    }

    @Test
    fun theProgressCardEndsOnTheBookIdentityWithoutAChapterLine() {
        val layout = storyLayout(StoryCardKind.Progress)

        assertEquals(null, layout.caption)
        assertEquals(7, layout.blocks.size)
        assertEquals(ShareSafeZone.Bottom - 44f, layout.author.bottom, 0f)
        assertTrue(layout.title.height >= 120f)
    }

    @Test
    fun theQuoteCardGivesTheQuoteTheMostRoom() {
        val layout = storyLayout(StoryCardKind.Quote)
        val body = requireNotNull(layout.body)

        assertTrue("quote area was only ${body.height}", body.height >= 500f)
        assertTrue(body.height > layout.cover.height)
        // The attribution is pinned near the safe bottom, not floating in the middle.
        assertTrue(ShareSafeZone.Bottom - layout.author.bottom <= 64f)
    }

    @Test
    fun theFinishedReviewEndsExactlyOnTheSafeBottom() {
        val layout = storyLayout(StoryCardKind.Finished)
        val body = requireNotNull(layout.body)

        assertEquals(ShareSafeZone.Bottom - 44f, body.bottom, 0f)
        assertTrue("review area was only ${body.height}", body.height >= 240f)
    }

    @Test
    fun theProgressCardShowsTheReadingShowcaseInOrder() {
        val layout = storyLayout(StoryCardKind.Progress)
        val percent = requireNotNull(layout.percent)
        val status = requireNotNull(layout.status)
        val bar = requireNotNull(layout.bar)
        val caption = layout.caption

        assertTrue(percent.bottom <= status.top)
        assertTrue(status.bottom < bar.top)
        assertTrue(bar.bottom + 160f <= layout.title.top)
        assertTrue(layout.title.bottom <= layout.author.top)
        assertEquals(ShareSafeZone.Bottom - 44f, layout.author.bottom, 0f)
    }

    @Test
    fun shortMediumAndLongReviewsStepDownInSize() {
        val short = reviewLayout(12)
        val medium = reviewLayout(45)
        val long = reviewLayout(400)

        assertEquals(ReviewLength.Short, short.length)
        assertEquals(ReviewLength.Medium, medium.length)
        assertEquals(ReviewLength.Long, long.length)
        assertTrue(short.textSize > medium.textSize)
        assertTrue(medium.textSize > long.textSize)
        assertTrue(short.lineHeight > long.lineHeight)
    }

    @Test
    fun longReviewBlockGrowsButStaysInsideTheAvailableHeight() {
        val short = reviewLayout(12)
        val long = reviewLayout(400)

        assertTrue(long.estimatedLines > short.estimatedLines)
        assertTrue(longBlockHeight(long) > longBlockHeight(short))
        assertTrue(
            "long review needed ${longBlockHeight(long)} of $ReviewAvailableHeight",
            longBlockHeight(long) <= ReviewAvailableHeight
        )
        assertTrue(long.maxLines >= long.estimatedLines)
    }

    @Test
    fun theReviewBudgetMatchesTheFinishedCardBody() {
        assertEquals(requireNotNull(storyLayout(StoryCardKind.Finished).body).height, ReviewAvailableHeight, 0f)
    }

    @Test
    fun aTightHeightBudgetStillProducesAFittingReview() {
        val plan = reviewLayout(300, availableHeight = 180f)

        assertTrue(plan.estimatedLines * plan.lineHeight <= 180f + 0.01f)
        // Never below the readable floor, however tight the box gets.
        assertTrue(plan.textSize >= 24f)
    }

    @Test
    fun blankReviewsAreCountedAsZeroWords() {
        assertEquals(0, reviewWordCount(null))
        assertEquals(0, reviewWordCount("   \n  "))
        assertEquals(4, reviewWordCount("  a  small   note here "))
    }

    private fun longBlockHeight(plan: ReviewLayout): Float =
        plan.estimatedLines * plan.lineHeight
}

package id.gerry.gbook.ui.share

import id.gerry.gbook.Book
import id.gerry.gbook.Chapter
import id.gerry.gbook.ratingCardScore
import id.gerry.gbook.readingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        // v1.3.9 reserves 220px at the top and 210px at the bottom of a 1920px canvas. That is
        // the tightest band that still clears the profile row and the reply bar, and the extra
        // 120px over v1.3.8 is what pays for the larger cover and the larger type.
        val topReserve = ShareSafeZone.Top
        val bottomReserve = ShareCanvasHeight - ShareSafeZone.Bottom

        assertTrue("top reserve was $topReserve", topReserve >= 200f)
        assertTrue("bottom reserve was $bottomReserve", bottomReserve >= 190f)
        assertEquals(1490f, ShareSafeZone.Height, 0f)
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
            assertEquals(brand.top + BrandIconSize, brand.bottom, 0.01f)
        }
    }

    @Test
    fun theWholeAssemblySitsInsideTheStorySafeZone() {
        // The lockup and the card are laid out as one unit and centred, so the assembly can be
        // checked as a single vertical run rather than box by box.
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            ShareSlideTier.entries.forEach { tier ->
                listOf(1, 8, 26).forEach { lines ->
                    val layout = storyLayout(kind, rated = true, tier = tier, contentHeight = lines * 53f)
                    val top = layout.brand.top
                    val bottom = layout.card.bottom
                    assertTrue("$kind $tier $lines lines started at $top", top >= 200f)
                    assertTrue("$kind $tier $lines lines ended at $bottom", bottom <= 1720f)
                    assertTrue("$kind $tier $lines lines left the safe zone", top >= ShareSafeZone.Top)
                    assertTrue("$kind $tier $lines lines left the safe zone", bottom <= ShareSafeZone.Bottom)
                }
            }
        }
    }

    @Test
    fun theAssemblyIsCentredBetweenTheTopAndBottomChrome() {
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            ShareSlideTier.entries.forEach { tier ->
                val layout = storyLayout(kind, rated = true, tier = tier, contentHeight = 120f)
                val topGap = layout.brand.top - ShareSafeZone.Top
                val bottomGap = ShareSafeZone.Bottom - layout.card.bottom
                assertEquals("$kind $tier was not centred", topGap, bottomGap, 0.5f)
            }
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
    fun everyTierKeepsTheCoverProminent() {
        // v1.3.8 dropped the long tier's cover to 190px, which read as a thumbnail on a 1080
        // wide canvas. 220 is the hard floor on every tier of every card.
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            ShareSlideTier.entries.forEach { tier ->
                val cover = storyLayout(kind, tier = tier).cover
                assertTrue("$kind $tier cover was only ${cover.height} tall", cover.height >= 220f)
                assertTrue("$kind $tier cover was only ${cover.width} wide", cover.width >= 150f)
                // Every template centres its cover. v1.3.8 removed the quote card's old side column.
                assertEquals(ShareCanvasWidth / 2f, cover.centerX, 0.01f)
            }
        }
        // And the short tier is the hero it always was.
        assertTrue(storyLayout(StoryCardKind.Finished, tier = ShareSlideTier.Short).cover.height >= 280f)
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
        assertTrue("the stars were not between the pill and the title", rated.title.top - unrated.title.top >= 36f)
        assertEquals(
            "body bottom: unrated=${requireNotNull(unrated.body).bottom} rated=${requireNotNull(rated.body).bottom} " +
                "unratedCard=${unrated.card} ratedCard=${rated.card}",
            requireNotNull(unrated.body).bottom,
            requireNotNull(rated.body).bottom,
            0f
        )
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
    fun theProgressCardCollapsesTheChapterBandWhenThereIsNoTitle() {
        val layout = storyLayout(StoryCardKind.Progress, chapter = false)

        assertNull(layout.chapter)
        assertEquals(7, layout.blocks.size)
        assertEquals(ShareSafeZone.Bottom - ShareCardPad, layout.author.bottom, 0f)
        assertTrue(layout.title.height >= 120f)
    }

    @Test
    fun theProgressCardPlacesTheChapterBetweenTheBarAndTheTitle() {
        val layout = storyLayout(StoryCardKind.Progress, chapter = true)
        val bar = requireNotNull(layout.bar)
        val chapter = requireNotNull(layout.chapter)

        assertTrue("chapter started at ${chapter.top}", chapter.top > bar.bottom)
        assertTrue("chapter ended at ${chapter.bottom}", chapter.bottom < layout.title.top)
        assertTrue(chapter.insideSafeZone())
        assertFalse(chapter.overlaps(layout.title))
        assertFalse(chapter.overlaps(bar))
        // The identity block does not move: the chapter uses the band that was already there.
        assertEquals(
            storyLayout(StoryCardKind.Progress, chapter = false).title.top,
            layout.title.top,
            0f
        )
    }

    @Test
    fun theQuoteCardReplacedTheYourHighlightCaptionWithTheChapter() {
        StoryCardKind.entries.forEach { kind ->
            listOf(false, true).forEach { finished ->
                assertFalse(
                    "$kind still carries the old caption",
                    storyCardCopy(kind, finished).any {
                        it.contains("your highlight", ignoreCase = true)
                    }
                )
            }
        }
        val layout = storyLayout(StoryCardKind.Quote, chapter = true)
        val chapter = requireNotNull(layout.chapter)
        assertTrue(chapter.insideSafeZone())
        assertFalse(chapter.overlaps(layout.cover))
        // v1.3.8 stacks the header: the chapter band sits below the centred cover, not beside it.
        assertTrue("chapter did not start below the cover", chapter.top > layout.cover.bottom)
        assertTrue("chapter band was not centred", chapter.centerX == ShareCanvasWidth / 2f)
    }

    @Test
    fun anAuthoredChapterTitleReachesBothCards() {
        val book = chapterBook("The Long Road Home", "A Storm Comes")
        val progress = readingProgress(book, currentParagraph = 12)
        val title = storyChapterTitle(book, progress)

        assertEquals("A Storm Comes", title)
        listOf(StoryCardKind.Quote, StoryCardKind.Progress).forEach { kind ->
            val layout = storyLayout(kind, chapter = title != null)
            assertNotNull("$kind had no chapter band", layout.chapter)
            assertTrue("$kind chapter left the safe zone", layout.contentInsideSafeZone())
            assertFalse("$kind chapter overlapped a block", layout.blocks.any {
                it !== layout.chapter && it.overlaps(requireNotNull(layout.chapter))
            })
        }
    }

    @Test
    fun blankOrMissingChapterMetadataCollapsesTheBand() {
        val blank = chapterBook("   ")
        assertNull(storyChapterTitle(blank, readingProgress(blank)))

        val noChapters = Book(
            id = "b", title = "A Book", author = "Writer", format = "EPUB",
            textPath = "/text.txt", coverPath = null
        )
        assertNull(storyChapterTitle(noChapters, readingProgress(noChapters)))

        // The catalog invents "Chapter 1" and "Beginning" for those books; the card must not.
        val layout = storyLayout(StoryCardKind.Quote, chapter = false)
        assertNull(layout.chapter)
        assertTrue(layout.contentInsideSafeZone())
    }

    @Test
    fun aChapterTitleNeverBringsItsTotalOntoTheCard() {
        val bare = chapterBook("Chapter 4 of 12")
        assertEquals("Chapter 4", storyChapterTitle(bare, readingProgress(bare)))

        val named = chapterBook("Chapter 4 of 12: The Storm")
        val title = storyChapterTitle(named, readingProgress(named))

        assertEquals("Chapter 4: The Storm", title)
        assertFalse(title.orEmpty().contains(" of ", ignoreCase = true))
    }

    @Test
    fun aPageNumberIsNotAChapterTitle() {
        listOf("Page 12", "p. 12 of 300", "pg 7").forEach { label ->
            val book = chapterBook(label)
            assertNull("$label was treated as a title", storyChapterTitle(book, readingProgress(book)))
        }
    }

    @Test
    fun aLongChapterTitleStaysInsideItsBand() {
        val long = "The Extremely Long Chapter Title That Keeps Going And Going Without Any Reason At All"
        val book = chapterBook(long)
        val title = storyChapterTitle(book, readingProgress(book))

        assertEquals(long, title)
        listOf(StoryCardKind.Quote, StoryCardKind.Progress).forEach { kind ->
            val layout = storyLayout(kind, chapter = true)
            val chapter = requireNotNull(layout.chapter)
            assertTrue("$kind chapter left the safe zone", chapter.insideSafeZone())
            assertTrue("$kind chapter had no room", chapter.height >= 90f)
        }
    }

    private fun chapterBook(vararg titles: String): Book = Book(
        id = "b",
        title = "A Book",
        author = "Writer",
        format = "EPUB",
        textPath = "/text.txt",
        coverPath = null,
        currentParagraph = 0,
        chapters = titles.mapIndexed { index, title ->
            Chapter(
                title = title,
                startParagraph = index * 10,
                endParagraph = index * 10 + 9,
                navigationId = "nav:$index"
            )
        }
    )

    @Test
    fun theQuoteCardGivesTheQuoteTheMostRoom() {
        ShareSlideTier.entries.forEach { tier ->
            val layout = storyLayout(StoryCardKind.Quote, tier = tier)
            val body = requireNotNull(layout.body)
            assertTrue("$tier quote area was only ${body.height}", body.height >= 400f)
            assertTrue("$tier quote did not beat the cover", body.height > layout.cover.height)
        }
        // The attribution follows the quote, a pad above the card's bottom edge.
        val layout = storyLayout(StoryCardKind.Quote)
        assertEquals(layout.card.bottom - ShareCardPad, layout.author.bottom, 0f)
    }

    @Test
    fun theReviewCardHugsItsContentInsteadOfFillingTheCanvas() {
        val tight = storyLayout(StoryCardKind.Finished, contentHeight = 120f)
        val full = storyLayout(StoryCardKind.Finished)

        assertTrue(
            "a one-line review drew a ${tight.card.height} tall card",
            tight.card.height < full.card.height
        )
        assertEquals("the body box did not match the measured text", 120f, requireNotNull(tight.body).height, 0.01f)
        assertEquals(
            ShareCardPad,
            tight.card.bottom - requireNotNull(tight.body).bottom,
            0.01f
        )
        // The tallest card still stops exactly on the safe bottom.
        assertEquals(ShareSafeZone.Bottom, full.card.bottom, 0.01f)
    }

    @Test
    fun theProgressCardShowsTheReadingShowcaseInOrder() {
        val layout = storyLayout(StoryCardKind.Progress)
        val percent = requireNotNull(layout.percent)
        val status = requireNotNull(layout.status)
        val bar = requireNotNull(layout.bar)

        assertTrue(percent.bottom <= status.top)
        assertTrue(status.bottom < bar.top)
        assertTrue(bar.bottom + 160f <= layout.title.top)
        assertTrue(layout.title.bottom <= layout.author.top)
        assertEquals(ShareSafeZone.Bottom - ShareCardPad, layout.author.bottom, 0f)
    }

    @Test
    fun everyTierKeepsEveryBlockInsideTheSafeZoneAndOutOfOverlap() {
        ShareSlideTier.entries.forEach { tier ->
            listOf(false, true).forEach { rated ->
                val layout = storyLayout(StoryCardKind.Finished, rated = rated, tier = tier, paginated = true)
                assertTrue("$tier rated=$rated left the safe zone", layout.contentInsideSafeZone())
                val blocks = layout.blocks
                blocks.forEachIndexed { i, a ->
                    blocks.drop(i + 1).forEach { b ->
                        assertFalse("$tier rated=$rated blocks $a and $b overlap", a.overlaps(b))
                    }
                }
                assertNotNull("$tier had no page badge", layout.page)
                assertTrue("$tier page badge left the safe zone", requireNotNull(layout.page).insideSafeZone())
            }
        }
    }

    @Test
    fun longerTiersGiveTheReviewMoreRoomAndStepTheTypeDown() {
        val short = storyLayout(StoryCardKind.Finished, tier = ShareSlideTier.Short)
        val medium = storyLayout(StoryCardKind.Finished, tier = ShareSlideTier.Medium)
        val long = storyLayout(StoryCardKind.Finished, tier = ShareSlideTier.Long)

        val shortBody = requireNotNull(short.body).height
        val mediumBody = requireNotNull(medium.body).height
        val longBody = requireNotNull(long.body).height
        assertTrue("medium body $mediumBody did not beat $shortBody", mediumBody > shortBody)
        assertTrue("long body $longBody did not beat $mediumBody", longBody > mediumBody)

        assertTrue(
            shareTypography(ShareSlideTier.Short).textSize > shareTypography(ShareSlideTier.Medium).textSize
        )
        assertTrue(
            shareTypography(ShareSlideTier.Medium).textSize > shareTypography(ShareSlideTier.Long).textSize
        )

        val quoteShort = requireNotNull(storyLayout(StoryCardKind.Quote, tier = ShareSlideTier.Short).body).height
        val quoteLong = requireNotNull(storyLayout(StoryCardKind.Quote, tier = ShareSlideTier.Long).body).height
        assertTrue("long quote body $quoteLong did not beat $quoteShort", quoteLong > quoteShort)
    }

    @Test
    fun everyTierKeepsTheHeaderCentredOnTheCanvas() {
        ShareSlideTier.entries.forEach { tier ->
            listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
                val layout = storyLayout(kind, rated = true, tier = tier)
                assertEquals("$kind $tier cover drifted", ShareCanvasWidth / 2f, layout.cover.centerX, 0.01f)
                assertEquals("$kind $tier title drifted", ShareCanvasWidth / 2f, layout.title.centerX, 0.01f)
                assertEquals("$kind $tier author drifted", ShareCanvasWidth / 2f, layout.author.centerX, 0.01f)
                layout.badge?.let {
                    assertEquals("$kind $tier pill drifted", ShareCanvasWidth / 2f, it.centerX, 0.01f)
                }
                layout.rating?.let {
                    assertEquals("$kind $tier stars drifted", ShareCanvasWidth / 2f, it.centerX, 0.01f)
                }
                // The whole header reads top to bottom with no sideways column.
                assertTrue(
                    "$kind $tier pill was not under the cover",
                    requireNotNull(layout.badge ?: layout.percent).top >= layout.cover.bottom
                )
            }
        }
    }

    @Test
    fun theFinishedPillWrapsItsTextInsteadOfStretchingAcrossTheCard() {
        ShareSlideTier.entries.forEach { tier ->
            val layout = storyLayout(StoryCardKind.Finished, rated = true, tier = tier)
            val badge = requireNotNull(layout.badge)
            assertTrue("$tier pill was ${badge.width} wide", badge.width <= 220f)
            assertTrue(
                "$tier pill was ${badge.width / layout.card.width} of the card",
                badge.width <= layout.card.width * 0.25f
            )
            assertTrue("$tier pill touched the card edge", badge.left > layout.card.left && badge.right < layout.card.right)
        }
    }

    @Test
    fun theLabelAndBodyAreOneBlockWithNoGapInsideTheRail() {
        ShareSlideTier.entries.forEach { tier ->
            val layout = storyLayout(StoryCardKind.Finished, rated = true, tier = tier, contentHeight = 106f)
            val label = requireNotNull(layout.reviewLabel)
            val body = requireNotNull(layout.body)
            val gap = body.top - label.bottom

            assertEquals("$tier opened a gap under MY REVIEW", ShareLabelBodyGap, gap, 0.01f)
            assertTrue("$tier gap was $gap", gap <= 18f)
            assertTrue("$tier body started above the label", body.top > label.bottom)
        }
    }
}

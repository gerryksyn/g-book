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
            assertTrue("$kind cover was only ${layout.cover.height} tall", layout.cover.height >= 100f)
            // Every template centres its cover. v1.3.8 removed the quote card's old side column.
            assertEquals(ShareCanvasWidth / 2f, layout.cover.centerX, 0.01f)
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
    fun theProgressCardCollapsesTheChapterBandWhenThereIsNoTitle() {
        val layout = storyLayout(StoryCardKind.Progress, chapter = false)

        assertNull(layout.chapter)
        assertEquals(7, layout.blocks.size)
        assertEquals(ShareSafeZone.Bottom - 44f, layout.author.bottom, 0f)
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

        assertTrue(percent.bottom <= status.top)
        assertTrue(status.bottom < bar.top)
        assertTrue(bar.bottom + 160f <= layout.title.top)
        assertTrue(layout.title.bottom <= layout.author.top)
        assertEquals(ShareSafeZone.Bottom - 44f, layout.author.bottom, 0f)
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

        assertTrue(shareTypography(100).textSize > shareTypography(400).textSize)
        assertTrue(shareTypography(400).textSize > shareTypography(900).textSize)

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
                assertTrue("$kind $tier pill was not under the cover", requireNotNull(layout.badge ?: layout.percent).top >= layout.cover.bottom)
            }
        }
    }

    @Test
    fun theFinishedPillWrapsItsTextInsteadOfStretchingAcrossTheCard() {
        ShareSlideTier.entries.forEach { tier ->
            val layout = storyLayout(StoryCardKind.Finished, rated = true, tier = tier)
            val badge = requireNotNull(layout.badge)
            assertTrue("$tier pill was ${badge.width} wide", badge.width <= 220f)
            assertTrue("$tier pill was ${badge.width / layout.card.width} of the card", badge.width <= layout.card.width * 0.25f)
            assertTrue("$tier pill touched the card edge", badge.left > layout.card.left && badge.right < layout.card.right)
        }
    }

    @Test
    fun everyTierFillsTheCardWithoutADeadVoidUnderTheReview() {
        ShareSlideTier.entries.forEach { tier ->
            val layout = storyLayout(StoryCardKind.Finished, rated = true, tier = tier)
            val body = requireNotNull(layout.body)
            // The body box reaches the safe bottom, and the renderer centres short text inside it,
            // so the empty space is split above and below instead of pooling at the bottom.
            assertEquals(ShareSafeZone.Bottom - 44f, body.bottom, 0f)
            assertTrue("$tier body was only ${body.height}", body.height >= 250f)
        }
    }
}

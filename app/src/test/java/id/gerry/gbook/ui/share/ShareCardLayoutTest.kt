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
 *
 * v1.4.0 replaced the stacked header with one horizontal editorial header shared by the review
 * and quote cards: a fixed 210x315 cover on the left and a left-aligned metadata column beside
 * it. These tests pin the fixed cover, the column bounds, the wrap budgets and the dynamic card
 * height that keeps the whole assembly centred in the safe zone.
 */
class ShareCardLayoutTest {

    private val kinds = StoryCardKind.entries.toList()
    private val measurer: TextWidthMeasurer = MetricTextMeasurer

    private fun assertNoOverlaps(label: String, blocks: List<StoryBox>) {
        blocks.forEachIndexed { i, a ->
            blocks.drop(i + 1).forEach { b ->
                assertFalse("$label blocks $a and $b overlap", a.overlaps(b))
            }
        }
    }

    private fun assertHeaderInsideColumn(label: String, layout: StoryLayout) {
        val boxes = listOfNotNull(layout.badge, layout.title, layout.author, layout.rating)
        boxes.forEach { box ->
            assertTrue("$label $box started left of the metadata column", box.left >= ShareMetaLeft)
            assertTrue("$label $box ended past the inner right edge", box.right <= ShareInnerRight + 0.01f)
            assertTrue("$label $box touched the cover", box.left >= layout.cover.right)
            assertTrue("$label $box left the safe zone", box.insideSafeZone())
        }
        layout.badge?.let { badge ->
            assertEquals("$label pill did not start at the column edge", ShareMetaLeft, badge.left, 0.01f)
            val expected = sharePillWidth(layout.badgeText.orEmpty(), measurer)
            assertEquals("$label pill was not wrap-content", expected, badge.width, 0.01f)
            assertEquals("$label pill height", SharePillHeight, badge.height, 0.01f)
        }
        val title = layout.title
        assertTrue("$label title had no lines", layout.titleLines.isNotEmpty())
        assertTrue(
            "$label title size ${layout.titleSize} was outside the ladder",
            layout.titleSize >= ShareTitleMinSize && layout.titleSize <= ShareTitleSizes.first()
        )
        layout.titleLines.forEach { line ->
            assertFalse("$label title was ellipsized: $line", line.endsWith("\u2026"))
            val measured = measurer.measure(line, layout.titleSize, bold = true, italic = false)
            val safety = shareSafetyMargin(layout.titleSize, italic = false)
            assertTrue(
                "$label title line \"$line\" measured $measured in ${ShareMetaWidth}px",
                ShareMetaLeft + measured + safety <= ShareInnerRight + 0.01f
            )
        }
        assertEquals(layout.titleLines.size * layout.titleLineHeight, title.height, 0.01f)

        val author = layout.author
        assertTrue("$label author had ${layout.authorLines.size} lines", layout.authorLines.size <= ShareAuthorMaxLines)
        assertTrue("$label author had no lines", layout.authorLines.isNotEmpty())
        layout.authorLines.forEach { line ->
            val measured = measurer.measure(line, layout.authorSize, bold = false, italic = false)
            val safety = shareSafetyMargin(layout.authorSize, italic = false)
            assertTrue(
                "$label author line \"$line\" measured $measured in ${ShareMetaWidth}px",
                ShareMetaLeft + measured + safety <= ShareInnerRight + 0.01f
            )
        }
        assertEquals(layout.authorLines.size * ShareAuthorLineHeight, author.height, 0.01f)
    }

    @Test
    fun theSafeZoneMatchesInstagramStoryProportions() {
        // 220px reserved at the top and 210px at the bottom of a 1920px canvas.
        val topReserve = ShareSafeZone.Top
        val bottomReserve = ShareCanvasHeight - ShareSafeZone.Bottom

        assertTrue("top reserve was $topReserve", topReserve >= 200f)
        assertTrue("bottom reserve was $bottomReserve", bottomReserve >= 190f)
        assertEquals(1490f, ShareSafeZone.Height, 0f)
        // v1.4.0 narrows the outer side margins to 60 so the card spans x = 60..1020.
        assertEquals(60f, ShareSafeZone.Left, 0f)
        assertEquals(1020f, ShareSafeZone.Right, 0f)
        assertEquals(856f, ShareInnerWidth, 0f)
        assertEquals(112f, ShareInnerLeft, 0f)
        assertEquals(968f, ShareInnerRight, 0f)
    }

    @Test
    fun everyCardKeepsAllContentInsideTheInstagramSafeZone() {
        kinds.forEach { kind ->
            listOf(false, true).forEach { rated ->
                listOf(false, true).forEach { paginated ->
                    val layout = storyLayout(kind, rated = rated, paginated = paginated)
                    layout.blocks.forEach { block ->
                        assertTrue("$kind block $block left the safe zone", block.insideSafeZone())
                        assertTrue("$kind block $block has no area", block.width > 0f && block.height > 0f)
                    }
                    assertTrue("$kind content left the safe zone", layout.contentInsideSafeZone())
                }
            }
        }
    }

    @Test
    fun noContentSitsInTheTopOrBottomReservedBands() {
        kinds.forEach { kind ->
            val layout = storyLayout(kind)
            layout.blocks.forEach { block ->
                assertTrue("$kind block $block reached into the top band", block.top >= ShareSafeZone.Top)
                assertTrue("$kind block $block reached into the bottom band", block.bottom <= ShareSafeZone.Bottom)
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
    fun theWholeAssemblySitsInsideTheStorySafeZoneAndIsCentred() {
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            listOf(0f, 120f, 400f, 845f).forEach { height ->
                listOf(false, true).forEach { rated ->
                    val layout = storyLayout(kind, rated = rated, contentHeight = height)
                    val top = layout.brand.top
                    val bottom = layout.card.bottom
                    assertTrue("$kind $height lines started at $top", top >= ShareSafeZone.Top)
                    assertTrue("$kind $height lines ended at $bottom", bottom <= ShareSafeZone.Bottom)
                    val topGap = top - ShareSafeZone.Top
                    val bottomGap = ShareSafeZone.Bottom - bottom
                    assertEquals("$kind $height rated=$rated was not centred", topGap, bottomGap, 0.5f)
                }
            }
        }
    }

    @Test
    fun theBlocksDoNotOverlapEachOther() {
        kinds.forEach { kind ->
            listOf(false, true).forEach { rated ->
                listOf(false, true).forEach { chapter ->
                    listOf(false, true).forEach { paginated ->
                        val layout = storyLayout(kind, rated = rated, chapter = chapter, paginated = paginated)
                        assertNoOverlaps("$kind rated=$rated chapter=$chapter paginated=$paginated", layout.blocks)
                    }
                }
            }
        }
    }

    @Test
    fun theCoverIsTheSameProminentTwoByThreeArtworkOnEveryCard() {
        // v1.4.0 fixes the cover at 210x315 on the left of every review and quote card. It never
        // shrinks with the text length and never depends on the type tier.
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            listOf(0f, 120f, 500f, 845f).forEach { height ->
                listOf(false, true).forEach { rated ->
                    val layout = storyLayout(kind, rated = rated, contentHeight = height)
                    val cover = layout.cover
                    assertEquals("$kind $height cover width", 210f, cover.width, 0f)
                    assertEquals("$kind $height cover height", 315f, cover.height, 0f)
                    assertEquals("$kind $height cover left", ShareInnerLeft, cover.left, 0f)
                    assertEquals("$kind $height cover top", layout.card.top + ShareCardPad, cover.top, 0.01f)
                    assertEquals(18f, layout.coverRadius, 0f)
                    assertTrue("$kind $height cover was 2:3", cover.width / cover.height == 2f / 3f)
                }
            }
        }
    }

    @Test
    fun theHorizontalHeaderKeepsEveryColumnBlockInsideItsBounds() {
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            listOf(false, true).forEach { rated ->
                listOf(false, true).forEach { chapter ->
                    val layout = storyLayout(
                        kind,
                        rated = rated,
                        chapter = chapter,
                        title = "A Long Enough Title To Wrap Across Two Lines Of The Column",
                        author = "An Author With A Long Name That May Need A Second Line To Fit"
                    )
                    assertHeaderInsideColumn("$kind rated=$rated chapter=$chapter", layout)
                    val cover = layout.cover
                    assertEquals("$kind meta column gap", ShareMetaGap, ShareMetaLeft - cover.right, 0.01f)
                    assertEquals("$kind meta column width", ShareMetaWidth, ShareInnerRight - ShareMetaLeft, 0.01f)
                    // Pill, title, author, optional stars stack top to bottom in that order.
                    val badge = requireNotNull(layout.badge)
                    assertTrue(badge.bottom <= layout.title.top)
                    assertTrue(layout.title.bottom <= layout.author.top)
                    layout.rating?.let { rating ->
                        assertTrue("$kind stars overlapped the author", rating.top >= layout.author.bottom)
                        assertTrue("$kind stars overlapped the title", rating.top > layout.title.bottom)
                    }
                    // The header never reaches the divider.
                    val headerBottom = listOfNotNull(
                        cover.bottom,
                        badge.bottom,
                        layout.title.bottom,
                        layout.author.bottom,
                        layout.rating?.bottom
                    ).max()
                    assertTrue(
                        "$kind header bottom $headerBottom reached divider ${layout.dividerY}",
                        headerBottom + ShareDividerGap <= layout.dividerY + 0.01f
                    )
                    assertTrue("$kind header left the card", headerBottom <= layout.card.bottom - ShareCardPad)
                }
            }
        }
    }

    @Test
    fun aShortTitleTakesTheLargestStepAndLeavesTheHeaderAtCoverHeight() {
        // A one-word title fills the metadata column at the 56px step and keeps the header at
        // exactly 315px, so the body box is untouched.
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            val layout = storyLayout(kind, title = "Dune", author = "Frank Herbert")
            assertTrue(
                "$kind short title picked ${layout.titleSize}",
                layout.titleSize >= 52f && layout.titleSize == ShareTitleSizes.first()
            )
            assertEquals("$kind title took more than one line", 1, layout.titleLines.size)
            assertTrue("$kind metadata stack left the cover band", layout.author.bottom <= layout.cover.bottom)
            assertEquals(
                "$kind header height changed for a short title",
                ShareCoverHeight,
                maxOf(layout.cover.bottom, layout.author.bottom, layout.title.bottom) - layout.cover.top,
                0.01f
            )
            // Same card height as the default title: short titles take zero body space.
            assertEquals(
                "$kind short title changed the card height",
                storyLayout(kind).card.height,
                layout.card.height,
                0.01f
            )
            assertHeaderInsideColumn("$kind short title", layout)
        }
    }

    @Test
    fun aLongTitleWithSubtitleStepsDownWithZeroTruncationOnReviewsAndQuotes() {
        val title = "The Cartographer's Daughter: A Novel of Maps, Memory, and the Long Road " +
            "Home Through Distant Cities"
        val author = "Alexandra Montgomery-Sinclair"
        assertTrue(title.split(Regex("\\s+")).size in 15..20)
        val words = title.split(Regex("\\s+"))

        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            listOf(false, true).forEach { rated ->
                val layout = storyLayout(
                    kind,
                    rated = rated,
                    title = title,
                    author = author,
                    contentHeight = 212f
                )
                // The whole title survives, word for word, with no ellipsis anywhere.
                val shown = layout.titleLines.joinToString(" ").split(Regex("\\s+")).filter { it.isNotEmpty() }
                assertEquals("$kind rated=$rated title lost words", words, shown)
                layout.titleLines.forEach { line ->
                    assertFalse("$kind rated=$rated title was ellipsized: $line", line.contains("\u2026"))
                    val measured = measurer.measure(line, layout.titleSize, bold = true, italic = false)
                    val safety = shareSafetyMargin(layout.titleSize, italic = false)
                    assertTrue(
                        "$kind rated=$rated line \"$line\" overflowed the column",
                        ShareMetaLeft + measured + safety <= ShareInnerRight + 0.01f
                    )
                }
                // It stepped down from the largest step, and the stack still fits the cover.
                assertTrue(
                    "$kind rated=$rated title did not step down: ${layout.titleSize}",
                    layout.titleSize < ShareTitleSizes.first()
                )
                val stackBottom = layout.rating?.bottom ?: layout.author.bottom
                assertTrue("$kind rated=$rated title grew past the cover", stackBottom <= layout.cover.bottom + 0.01f)
                val headerBottom = listOfNotNull(
                    layout.cover.bottom, layout.title.bottom, layout.author.bottom, layout.rating?.bottom
                ).max()
                assertTrue(
                    "$kind rated=$rated header overlapped the divider",
                    headerBottom + ShareDividerGap <= layout.dividerY + 0.01f
                )
                assertTrue("$kind rated=$rated title overlapped the cover", layout.title.left >= layout.cover.right)
                assertTrue("$kind rated=$rated left the safe zone", layout.contentInsideSafeZone())
                assertNoOverlaps("$kind rated=$rated long title", layout.blocks)
            }
        }
    }

    @Test
    fun anExtremelyLongTitleGrowsTheHeaderInsteadOfTruncatingOrOverflowing() {
        val title = List(30) { "Extraordinary" }.joinToString(" ")
        val author = "Alexandra Montgomery-Sinclair"
        val words = title.split(Regex("\\s+"))
        val plainBox = shareBodyBox(StoryCardKind.Finished, rated = true, measurer = measurer)
        val tallBox = shareBodyBox(
            kind = StoryCardKind.Finished,
            rated = true,
            title = title,
            author = author,
            measurer = measurer
        )
        // Even the smallest step overflows the cover, so the header grows and the body shrinks.
        assertTrue("body box did not shrink: ${tallBox.height} vs ${plainBox.height}", tallBox.height < plainBox.height)

        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            val layout = storyLayout(
                kind,
                rated = true,
                title = title,
                author = author,
                contentHeight = 212f
            )
            assertEquals("$kind long title did not stay at the smallest step", ShareTitleMinSize, layout.titleSize, 0f)
            val shown = layout.titleLines.joinToString(" ").split(Regex("\\s+")).filter { it.isNotEmpty() }
            assertEquals("$kind long title lost words", words, shown)
            layout.titleLines.forEach { line ->
                assertFalse("$kind long title was ellipsized: $line", line.contains("\u2026"))
                val measured = measurer.measure(line, layout.titleSize, bold = true, italic = false)
                val safety = shareSafetyMargin(layout.titleSize, italic = false)
                assertTrue(
                    "$kind long title line overflowed the column",
                    ShareMetaLeft + measured + safety <= ShareInnerRight + 0.01f
                )
            }
            // The metadata column is taller than the cover and the header followed it.
            assertTrue("$kind header did not grow", layout.author.bottom > layout.cover.bottom)
            val headerBottom = listOfNotNull(
                layout.cover.bottom, layout.title.bottom, layout.author.bottom, layout.rating?.bottom
            ).max()
            assertEquals(
                "$kind header bottom did not match the stack",
                layout.rating?.bottom ?: layout.author.bottom,
                headerBottom,
                0.01f
            )
            assertTrue(
                "$kind grown header overlapped the divider",
                headerBottom + ShareDividerGap <= layout.dividerY + 0.01f
            )
            assertTrue("$kind grown header left the safe zone", layout.contentInsideSafeZone())
            assertNoOverlaps("$kind extremely long title", layout.blocks)
            assertTrue("$kind card exceeded max height", layout.card.height <= ShareCardMaxHeight)
            assertEquals("$kind body was not clipped to the remaining height", 212f, requireNotNull(layout.body).height, 0.01f)
        }
    }

    @Test
    fun thePillIsWrapContentAndNamesTheTemplate() {
        val finished = storyLayout(StoryCardKind.Finished)
        val quote = storyLayout(StoryCardKind.Quote)
        assertEquals(StoryCopy.FinishedBadge, finished.badgeText)
        assertEquals(StoryCopy.QuoteBadge, quote.badgeText)
        assertEquals("QUOTE", quote.badgeText)
        listOf(finished, quote).forEach { layout ->
            val badge = requireNotNull(layout.badge)
            assertEquals(ShareMetaLeft, badge.left, 0f)
            assertTrue("pill was ${badge.width} wide", badge.width <= 220f)
            assertEquals(sharePillWidth(layout.badgeText.orEmpty(), measurer), badge.width, 0.01f)
            assertEquals(SharePillHeight, badge.height, 0f)
        }
        // The progress card has no pill; its own showcase is unchanged.
        assertNull(storyLayout(StoryCardKind.Progress).badge)
        assertNull(storyLayout(StoryCardKind.Progress).badgeText)
    }

    @Test
    fun noCardCarriesAChapterOrPageCount() {
        kinds.forEach { kind ->
            listOf(false, true).forEach { finished ->
                storyCardCopy(kind, finished).forEach { copy ->
                    assertFalse("$kind copy contained a number: $copy", copy.any { it.isDigit() })
                    assertFalse(
                        "$kind copy mentioned a count: $copy",
                        copy.contains("chapter", ignoreCase = true) ||
                            copy.contains("page", ignoreCase = true)
                    )
                }
            }
        }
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

        assertNull(unrated.rating)
        val stars = requireNotNull(rated.rating)
        assertTrue("rating left the safe zone", stars.insideSafeZone())
        assertTrue("rating was not under the author", stars.top > rated.author.bottom)
        assertTrue("rating left the metadata column", stars.left >= ShareMetaLeft)
        assertEquals("rating is left-aligned with the column", ShareMetaLeft, stars.left, 0f)
        assertEquals(
            "the header keeps the same height with or without stars",
            unrated.card.height,
            rated.card.height,
            0.01f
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

        val ratedValue = finishedStoryRating(book(4.5f))
        assertEquals(4.5f, ratedValue ?: -1f, 0f)
        val ratedLayout = storyLayout(StoryCardKind.Finished, rated = ratedValue != null)
        assertNotNull(ratedLayout.rating)
        assertEquals("4.5/5", ratingCardScore(ratedValue))
        assertTrue(ratedLayout.contentInsideSafeZone())

        val unratedValue = finishedStoryRating(book(null))
        assertNull(unratedValue)
        val unratedLayout = storyLayout(StoryCardKind.Finished, rated = unratedValue != null)
        assertNull(unratedLayout.rating)
        assertTrue(unratedLayout.contentInsideSafeZone())

        // A corrupt stored value still renders as a valid half-star card.
        val clamped = finishedStoryRating(book(9.7f))
        assertEquals(5f, clamped ?: -1f, 0f)
        assertNotNull(storyLayout(StoryCardKind.Finished, rated = clamped != null).rating)
    }

    @Test
    fun ratedAndUnratedFinishedCardsNeverOverlapTheirBlocks() {
        listOf(false, true).forEach { rated ->
            val layout = storyLayout(StoryCardKind.Finished, rated = rated)
            assertNoOverlaps("rated=$rated", layout.blocks)
        }
    }

    @Test
    fun aRatingOnlyReviewCardOmitsTheDividerLabelAndRail() {
        val ratingOnly = storyLayout(StoryCardKind.Finished, rated = true, hasBody = false)

        assertNull("a rating-only card had a body box", ratingOnly.body)
        assertNull("a rating-only card kept MY REVIEW", ratingOnly.reviewLabel)
        assertEquals("a rating-only card drew a divider", 0f, ratingOnly.dividerY, 0f)
        assertNotNull("a rating-only card lost its stars", ratingOnly.rating)
        assertTrue(ratingOnly.contentInsideSafeZone())
        assertNoOverlaps("rating-only", ratingOnly.blocks)
        // The card hugs the header instead of keeping an empty body section.
        val full = storyLayout(StoryCardKind.Finished, rated = true)
        assertTrue("rating-only card was ${ratingOnly.card.height}", ratingOnly.card.height < full.card.height)
        assertEquals(
            "rating-only card did not use equal padding",
            ShareCardPad,
            ratingOnly.card.bottom - ratingOnly.cover.bottom,
            0.01f
        )
    }

    @Test
    fun aFinishedCardWithABodyDrawsTheDividerLabelAndRail() {
        val layout = storyLayout(StoryCardKind.Finished, hasBody = true, contentHeight = 212f)
        val body = requireNotNull(layout.body)
        val label = requireNotNull(layout.reviewLabel)

        assertTrue("divider was not drawn", layout.dividerY > 0f)
        assertTrue("divider sat above the header", layout.dividerY >= layout.cover.bottom)
        assertEquals("label did not sit a gap under the divider", ShareDividerGap, label.top - layout.dividerY, 0.01f)
        assertEquals("label was not a fixed gap above the body", ShareLabelBodyGap, body.top - label.bottom, 0.01f)
        assertEquals(ShareBodyStartX, body.left, 0f)
        assertEquals(ShareInnerRight, body.right, 0f)
        assertEquals(ShareLabelHeight, label.height, 0f)
        assertEquals(212f, body.height, 0.01f)
        assertEquals(ShareCardPad, layout.card.bottom - body.bottom, 0.01f)
    }

    @Test
    fun aQuoteCardDrawsTheDividerAndRailButNoReviewLabel() {
        val layout = storyLayout(StoryCardKind.Quote, chapter = false, hasBody = true, contentHeight = 212f)
        val body = requireNotNull(layout.body)

        assertNull("a quote card grew a MY REVIEW label", layout.reviewLabel)
        assertNull("a quote card had a star row", layout.rating)
        assertTrue("quote divider was not drawn", layout.dividerY > 0f)
        assertEquals("quote body did not sit a gap under the divider", ShareDividerGap, body.top - layout.dividerY, 0.01f)
        assertEquals(ShareBodyStartX, body.left, 0f)
        assertEquals(212f, body.height, 0.01f)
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
        assertTrue("chapter did not start below the header", chapter.top > layout.cover.bottom)
        assertTrue("chapter did not sit below the metadata column", chapter.top > layout.author.bottom)
        assertEquals("chapter band was not centred", ShareCanvasWidth / 2f, chapter.centerX, 0.01f)
        assertTrue(chapter.width == ShareInnerWidth)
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
        assertTrue("quote area was only ${body.height}", body.height >= 700f)
        assertTrue("quote body did not beat the cover", body.height > layout.cover.height)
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
        assertEquals(ShareCardPad, tight.card.bottom - requireNotNull(tight.body).bottom, 0.01f)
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
    fun paginatedCardsKeepThePageBadgeClearOfEveryOtherBlock() {
        listOf(StoryCardKind.Finished, StoryCardKind.Quote).forEach { kind ->
            listOf(false, true).forEach { rated ->
                val layout = storyLayout(kind, rated = rated, paginated = true, contentHeight = 300f)
                val page = requireNotNull(layout.page)
                assertTrue("$kind page badge left the safe zone", page.insideSafeZone())
                assertEquals("$kind page badge did not end at the inner right edge", ShareInnerRight, page.right, 0f)
                assertTrue("$kind page badge reached into the header", page.bottom <= layout.cover.top)
                assertNoOverlaps("$kind paginated", layout.blocks)
            }
        }
    }

    @Test
    fun aLongerBodyGrowsTheCardDownwardsWithEqualPadding() {
        val short = storyLayout(StoryCardKind.Finished, contentHeight = 120f)
        val medium = storyLayout(StoryCardKind.Finished, contentHeight = 400f)
        val long = storyLayout(StoryCardKind.Finished, contentHeight = 845f)

        assertTrue(short.card.height < medium.card.height)
        assertTrue(medium.card.height < long.card.height)
        listOf(short, medium, long).forEach { layout ->
            assertEquals(
                "top and bottom padding disagreed",
                ShareCardPad,
                layout.card.bottom - requireNotNull(layout.body).bottom,
                0.01f
            )
            assertTrue("card grew past the max height", layout.card.height <= ShareCardMaxHeight)
        }
    }

    @Test
    fun everyTierKeepsTheLabelAndBodyAsOneBlock() {
        ShareSlideTier.entries.forEach { tier ->
            val typography = shareTypography(tier)
            val layout = storyLayout(
                StoryCardKind.Finished,
                rated = true,
                contentHeight = typography.lineHeight * 3
            )
            val label = requireNotNull(layout.reviewLabel)
            val body = requireNotNull(layout.body)
            val gap = body.top - label.bottom

            assertEquals("$tier opened a gap under MY REVIEW", ShareLabelBodyGap, gap, 0.01f)
            assertTrue("$tier gap was $gap", gap <= 18f)
            assertTrue("$tier body started above the label", body.top > label.bottom)
        }
    }
}

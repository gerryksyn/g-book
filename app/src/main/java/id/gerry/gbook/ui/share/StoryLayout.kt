package id.gerry.gbook.ui.share

import id.gerry.gbook.Book
import id.gerry.gbook.ChapterTitles
import id.gerry.gbook.ReadingProgress
import id.gerry.gbook.chapterProgress
import id.gerry.gbook.readingProgress
import id.gerry.gbook.snapRating

/**
 * Geometry for the three Instagram Story cards, in canvas pixels on a 1080x1920 canvas.
 *
 * The whole point of this file is that the layout is *data*, not drawing code. The canvas
 * renderer in [ShareUtils] and the Compose preview in [ShareCard] both read the same boxes, so
 * the preview cannot promise something the exported PNG does not do. The JVM tests then assert
 * the property that matters and cannot be checked by eye: every box sits inside the Instagram
 * Story safe zone, on both the top and the bottom edge.
 *
 * v1.3.9 made the card height a function of the measured content instead of a fixed 1248px
 * block. A short review now gets a short card and a long one gets a tall card, and the whole
 * lockup plus card assembly is centred inside the safe zone, so the bottom of the card is never
 * a hollow band and the wordmark is never jammed against Instagram's top chrome.
 */

/** The 9:16 canvas every card is rasterised at. */
internal const val ShareCanvasWidth = 1080
internal const val ShareCanvasHeight = 1920

/**
 * The band of the canvas Instagram actually leaves visible.
 *
 * The Story viewer draws its own chrome over the image. Across the top it puts the profile
 * picture, the username and the close button; across the bottom it puts the reply bar, the heart
 * and the share icons. v1.3.9 set the reserve to the tightest values that still clear that
 * chrome, which buys 120px of extra card height compared with v1.3.8 and is what lets a 140 word
 * review sit on one card at 30px instead of 26px.
 *
 * The card keeps 54px of its own padding below the last line, so the text itself ends at 1656
 * and the reply bar only ever covers the card's bottom border, never a glyph.
 *
 * The *background* still bleeds across the full canvas: the gradient and the cover wash run edge
 * to edge, and only the content is confined to this box. That is what makes the card feel full
 * screen while staying readable.
 */
internal object ShareSafeZone {
    /** 220px: 11.5% of 1920, reserved for the profile row and close button. */
    const val Top = 220f

    /** 1710px: 1920 minus 210px (10.9%), reserved for the reply bar and the action icons. */
    const val Bottom = 1710f

    /** Usable height, 1490px. */
    const val Height = Bottom - Top

    /** Side margin of every card, wide enough to read as a framed card rather than a bleed. */
    const val Left = 56f
    const val Right = ShareCanvasWidth - 56f
    const val Width = Right - Left
}

/**
 * A rectangle on the story canvas.
 *
 * Left/top are inclusive, right/bottom exclusive in the usual layout sense; the safe-zone test
 * treats them as edges, which is the conservative reading.
 */
internal data class StoryBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    /** True when the whole box sits inside the Story safe zone. */
    fun insideSafeZone(): Boolean =
        top >= ShareSafeZone.Top &&
            bottom <= ShareSafeZone.Bottom &&
            left >= 0f &&
            right <= ShareCanvasWidth

    /** True when the two boxes share any area. Touching edges do not count as an overlap. */
    fun overlaps(other: StoryBox): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}

/** Which of the three story templates a layout describes. */
internal enum class StoryCardKind { Quote, Progress, Finished }

/** Inner padding of the card shell. Equal on all four sides in v1.3.9. */
internal const val ShareCardPad = 54f

/** Wordmark and icon sizes, shared by the canvas renderer and the Compose preview. */
internal const val BrandWordmarkSize = 72f
internal const val BrandIconSize = 72f

/**
 * Cap height of the serif wordmark as a share of its text size.
 *
 * Android's Paint exposes ascent and descent, not cap height, so a fixed ratio is the only value
 * the canvas and the preview can agree on. 0.70 is close to the cap height of the device serif
 * face at this size and keeps the icon's visual centre on the capital B rather than the line box.
 */
internal const val BrandCapHeightRatio = 0.70f

/** Gap between the brand lockup and the top of the card. */
internal const val ShareBrandGap = 48f

/**
 * Tallest card that still fits the safe zone with the lockup above it.
 *
 * 1490 - 72 - 48 = 1370. Every template clamps its content-measured height to this, and the
 * progress card uses it outright because it has no variable-length body.
 */
internal const val ShareCardMaxHeight = ShareSafeZone.Height - BrandIconSize - ShareBrandGap

/**
 * Gap between the MY REVIEW label and the first body line.
 *
 * The label and the body are one block: the accent rail runs from the label's top to the last
 * line's bottom, so any slack here would show as a floating bar with a hole in it. 14px is
 * enough to separate the eyebrow from the prose without opening that hole.
 */
internal const val ShareLabelBodyGap = 14f

/** Baseline the brand lockup is drawn on when the assembly fills the safe zone. */
internal const val brandBaseline = ShareSafeZone.Top + (BrandCapHeightRatio * BrandWordmarkSize + BrandIconSize) / 2f

/** Height of the capital letters in a wordmark of [textSize]. */
internal fun brandCapHeight(textSize: Float = BrandWordmarkSize): Float = textSize * BrandCapHeightRatio

/**
 * Top of the icon frame that centres the artwork on the wordmark's cap-height centre.
 *
 * Bottom-aligning the frame to the baseline put the icon 10.8px too high. Centring the icon and
 * the cap band on the same line is what makes "-Book" read as one word with its logo.
 */
internal fun brandIconTop(
    baseline: Float = brandBaseline,
    iconSize: Float = BrandIconSize,
    capHeight: Float = brandCapHeight()
): Float = baseline - (capHeight + iconSize) / 2f

/**
 * Baseline for a lockup whose icon top is [iconTop].
 *
 * The inverse of [brandIconTop]. v1.3.9 places the lockup from the layout instead of a constant,
 * so the renderer derives its baseline from the box the layout produced.
 */
internal fun brandBaselineAt(iconTop: Float, iconSize: Float = BrandIconSize, capHeight: Float = brandCapHeight()): Float =
    iconTop + (capHeight + iconSize) / 2f

/**
 * Downward shift of the icon in the Compose preview.
 *
 * The preview uses a centred Row, so it cannot position against a text baseline. Applying this
 * same delta to the badge gives the preview the alignment the exported PNG actually has.
 */
internal fun brandIconVerticalShift(
    iconSize: Float = BrandIconSize,
    capHeight: Float = brandCapHeight()
): Float = (iconSize - capHeight) / 2f

/** Left edge of the icon frame once the whole lockup is centred on [canvasWidth]. */
internal fun brandHeaderStartX(iconSize: Float, wordWidth: Float, canvasWidth: Int): Float =
    (canvasWidth - (iconSize + brandLockupGap + wordWidth)) / 2f

/** X where the "-Book" wordmark is drawn: flush against the icon frame. */
internal fun brandWordX(startX: Float, iconSize: Float): Float = startX + iconSize + brandLockupGap

/**
 * Space between the logo tile and the wordmark, in canvas pixels.
 *
 * Zero, matching HouseBrandRow in MainActivity. The tile already draws the "G" and the wordmark
 * starts at the hyphen, whose own left side bearing supplies the small optical space. Any extra
 * gap made the logo and wordmark read as two separate elements.
 */
internal const val brandLockupGap = 0f

/**
 * Every line of app-generated copy on a story card.
 *
 * The canvas renderer and the Compose preview both draw from these constants, so a card cannot
 * show a chapter count in the exported PNG while the preview shows something else. None of them
 * carries a chapter number, a page number or any other count: the only numbers on a card are the
 * reading percentage and the progress bar, both of which the reader asked to keep.
 */
internal object StoryCopy {
    const val Reading = "READ"
    const val Complete = "COMPLETE"
    const val FinishedBadge = "FINISHED"
    const val ReviewLabel = "MY REVIEW"
}

/**
 * The one rating value the finished card renders.
 *
 * Both the Canvas exporter and the Compose preview call this before they ask for [storyLayout], so
 * a selected rating can never be dropped by a default `rated = false` argument. It also snaps the
 * stored value one last time, which keeps an old or hand-edited book from producing a star that is
 * neither full nor half.
 */
internal fun finishedStoryRating(book: Book): Float? = snapRating(book.rating)

/**
 * The authored chapter title for the reader's current position, or null when the book has none.
 *
 * This deliberately does not use [ReadingProgress.chapterTitle] on its own. The chapter catalog
 * fills a missing label with "Chapter N", and a book with no table of contents becomes a single
 * chapter called "Beginning". Both are useful in the chapter picker, where something has to be
 * listed, but on a share card they would be invented text. The card only prints a title the
 * publisher actually wrote; anything blank or placeholder returns null so the chapter band
 * collapses instead of showing a made-up label.
 *
 * The raw chapter is found by the catalog's navigation id first and by its start paragraph
 * second, so filtering and merging in the catalog cannot make this point at a different chapter
 * than the one [readingProgress] reports.
 */
internal fun storyChapterTitle(
    book: Book,
    progress: ReadingProgress = readingProgress(book)
): String? {
    if (book.chapters.isEmpty()) return null
    val catalog = chapterProgress(book, progress.paragraphCount)
    val index = progress.chapterIndex
    val navigationId = catalog.navigationId(index)
    val start = catalog.start(index)
    val raw = book.chapters.firstOrNull {
        navigationId.isNotBlank() && it.navigationId == navigationId
    } ?: book.chapters.firstOrNull { it.startParagraph == start }
    val cleaned = ChapterTitles.clean(raw?.title)
    if (cleaned.isEmpty() || ChapterTitles.isPlaceholder(cleaned)) return null
    // A page number is not a chapter title, and a card never shows a total.
    if (PageLabel.matches(cleaned)) return null
    // Some tables of contents write "Chapter 4 of 12" as the label itself; keep the chapter,
    // drop the count.
    val authored = ChapterTotal.replace(cleaned, "$1")
    return ChapterTitles.normalize(authored, index)
}

/** "Chapter 4 of 12" -> "Chapter 4". Only the chapter label is kept. */
private val ChapterTotal = Regex("^(chapter\\s+\\d+)\\s+of\\s+\\d+\\b", RegexOption.IGNORE_CASE)

/** "Page 12" and "p. 12 of 300" are positions, not chapter names. */
private val PageLabel = Regex("^(?:page|pg|p)\\.?\\s*\\d+(?:\\s+of\\s+\\d+)?$", RegexOption.IGNORE_CASE)

/** Status line for the progress and quote cards. */
internal fun storyStatusLabel(finished: Boolean): String =
    if (finished) StoryCopy.Complete else StoryCopy.Reading

/**
 * All app-generated card copy, exposed so a JVM test can assert that no count ever appears on a
 * card. Book titles, quotes and reviews are reader content and are deliberately not included.
 */
internal fun storyCardCopy(kind: StoryCardKind, finished: Boolean): List<String> = listOfNotNull(
    StoryCopy.FinishedBadge.takeIf { kind == StoryCardKind.Finished },
    storyStatusLabel(finished).takeIf { kind != StoryCardKind.Finished },
    StoryCopy.ReviewLabel
)

/**
 * One card's full layout: every rectangle the renderer and the preview need, plus the type sizes
 * that belong to those rectangles.
 *
 * Blocks are nullable because the three templates genuinely differ: only the progress card has a
 * percentage headline, only the finished card has a badge, only the quote card has an attribution
 * footer.
 */
internal data class StoryLayout(
    val kind: StoryCardKind,
    val brand: StoryBox,
    val card: StoryBox,
    val cover: StoryBox,
    val percent: StoryBox?,
    val status: StoryBox?,
    val bar: StoryBox?,
    /** Authored chapter title. Null when the book has no usable chapter metadata. */
    val chapter: StoryBox?,
    val badge: StoryBox?,
    /** Star row directly under the FINISHED badge. Null on an unrated finished book. */
    val rating: StoryBox?,
    /** Page badge ("1 / 2") on a paginated card. Null on a single-card share. */
    val page: StoryBox?,
    /** Rule under the quote card's header. Zero on the other templates. */
    val dividerY: Float,
    val title: StoryBox,
    val author: StoryBox,
    val reviewLabel: StoryBox?,
    /** Quote text for a quote card, review text for a finished card. Null for the progress card. */
    val body: StoryBox?,
    val percentSize: Float,
    val statusSize: Float,
    val chapterSize: Float,
    val titleSize: Float,
    val authorSize: Float,
    val pageSize: Float,
    val coverRadius: Float
) {
    /** Every rectangle that carries content, in reading order. */
    val blocks: List<StoryBox> get() = listOfNotNull(
        brand, cover, percent, status, bar, chapter, badge, rating, page,
        title, author, reviewLabel, body
    )

    /** Bounding box of all content, ignoring the card shell. */
    val contentBounds: StoryBox
        get() = StoryBox(
            left = blocks.minOf { it.left },
            top = blocks.minOf { it.top },
            right = blocks.maxOf { it.right },
            bottom = blocks.maxOf { it.bottom }
        )

    /** True when every content rectangle sits inside the Story safe zone. */
    fun contentInsideSafeZone(): Boolean = blocks.all { it.insideSafeZone() }
}

/** The progress card keeps its hero cover; review and quote covers come from their tier profile. */
private const val ProgressCoverWidth = 320f
private const val ProgressCoverHeight = 460f

/** Type sizes. Named here so the preview and the PNG cannot disagree. */
private const val ProgressPercentSize = 124f
private const val QuotePercentSize = 104f
private const val StatusSize = 30f
private const val ChapterSize = 30f
private const val TitleSize = 46f

/**
 * Height of the chapter band. Two comfortable lines at [ChapterSize], or three smaller lines
 * after the renderer fits a long title. Both cards use the same band so a title wraps the same
 * way on each.
 */
private const val ChapterBandHeight = 104f
private const val AuthorSize = 32f

/** Vertical breathing room under the quote card's divider, before the first line. */
private const val QuoteBodyGap = 14f

/**
 * Header spacing for the review card. Every tier uses the same centred stack: cover, compact
 * FINISHED pill, stars, title and author.
 *
 * v1.3.9 keeps the cover between 236 and 420 tall on every tier. v1.3.8 dropped the long tier to
 * 190, which read as a thumbnail on a 1080 wide canvas; the extra card height bought by the
 * tighter safe zone pays for the larger cover without shrinking the type.
 */
private data class FinishedProfile(
    val coverWidth: Float,
    val coverHeight: Float,
    val badgeWidth: Float,
    val badgeHeight: Float,
    val badgeGap: Float,
    val ratingGap: Float,
    val ratingHeight: Float,
    val ratedTitleGap: Float,
    val plainTitleGap: Float,
    val titleHeight: Float,
    val authorGap: Float,
    val authorHeight: Float,
    val labelGap: Float,
    val labelHeight: Float,
    val titleSize: Float,
    val authorSize: Float
)

private fun finishedProfile(tier: ShareSlideTier): FinishedProfile = when (tier) {
    ShareSlideTier.Short -> FinishedProfile(
        300f, 420f, 200f, 56f, 28f, 18f, 48f, 100f, 36f, 120f, 8f, 38f, 38f, 38f, 46f, 32f
    )
    ShareSlideTier.Medium -> FinishedProfile(
        243f, 340f, 190f, 52f, 24f, 16f, 44f, 76f, 28f, 108f, 8f, 36f, 32f, 34f, 42f, 28f
    )
    ShareSlideTier.Long -> FinishedProfile(
        176f, 232f, 180f, 44f, 16f, 10f, 34f, 56f, 22f, 88f, 4f, 32f, 16f, 26f, 38f, 26f
    )
}

/**
 * Height of the cover-to-label stack, from the top of the cover to the bottom of the label.
 *
 * The star row is *not* added separately: [FinishedProfile.ratedTitleGap] is measured from the
 * pill's bottom and already spans the stars, so adding their height again would inflate the
 * header by 66px and leave a hole under the review.
 */
private fun finishedHeaderHeight(p: FinishedProfile, rated: Boolean): Float =
    p.coverHeight + p.badgeGap + p.badgeHeight +
        (if (rated) p.ratedTitleGap else p.plainTitleGap) +
        p.titleHeight + p.authorGap + p.authorHeight + p.labelGap + p.labelHeight

/** Everything in a review card that is not the body text. */
private fun finishedFixedHeight(p: FinishedProfile, rated: Boolean): Float =
    ShareCardPad * 2f + finishedHeaderHeight(p, rated) + ShareLabelBodyGap

/**
 * Body height for a review card: the measured text, clamped to the space the tallest card leaves.
 *
 * [contentHeight] is null when the caller only wants the maximum box, which is what the
 * pagination probe and the Compose preview use before a slide exists.
 */
private fun finishedBodyHeight(p: FinishedProfile, rated: Boolean, contentHeight: Float?): Float {
    val available = (ShareCardMaxHeight - finishedFixedHeight(p, rated)).coerceAtLeast(1f)
    return (contentHeight ?: available).coerceIn(1f, available)
}

/** Centred header for the quote card. The reading metadata follows the cover, not a side column. */
private data class QuoteProfile(
    val coverWidth: Float,
    val coverHeight: Float,
    val metaWidth: Float,
    val metaGap: Float,
    val percentHeight: Float,
    val statusHeight: Float,
    val barGap: Float,
    val barHeight: Float,
    val chapterGap: Float,
    val dividerGap: Float,
    val footerBodyGap: Float,
    val titleHeight: Float,
    val authorGap: Float,
    val authorHeight: Float
)

private fun quoteProfile(tier: ShareSlideTier): QuoteProfile = when (tier) {
    ShareSlideTier.Short -> QuoteProfile(
        300f, 420f, 420f, 20f, 118f, 40f, 10f, 30f, 12f, 24f, 24f, 76f, 10f, 38f
    )
    ShareSlideTier.Medium -> QuoteProfile(
        243f, 340f, 380f, 16f, 100f, 36f, 8f, 28f, 10f, 20f, 20f, 66f, 8f, 34f
    )
    ShareSlideTier.Long -> QuoteProfile(
        176f, 232f, 340f, 12f, 64f, 28f, 8f, 20f, 8f, 16f, 16f, 58f, 6f, 30f
    )
}

/** Everything in a quote card that is not the quote itself. */
private fun quoteFixedHeight(q: QuoteProfile, chapter: Boolean): Float =
    ShareCardPad * 2f + q.coverHeight + q.metaGap + q.percentHeight + q.statusHeight +
        q.barGap + q.barHeight + (if (chapter) q.chapterGap + ChapterBandHeight else 0f) +
        q.dividerGap + QuoteBodyGap + q.footerBodyGap + q.titleHeight + q.authorGap + q.authorHeight

private fun quoteBodyHeight(q: QuoteProfile, chapter: Boolean, contentHeight: Float?): Float {
    val available = (ShareCardMaxHeight - quoteFixedHeight(q, chapter)).coerceAtLeast(1f)
    return (contentHeight ?: available).coerceIn(1f, available)
}

/**
 * Top of the lockup + card assembly when the card is [cardHeight] tall.
 *
 * The assembly is centred in the safe zone, so a short card floats in the middle of the story
 * instead of hugging the top and leaving a black band underneath it. When the card reaches
 * [ShareCardMaxHeight] the assembly is exactly the safe zone and this returns [ShareSafeZone.Top].
 */
internal fun shareAssemblyTop(cardHeight: Float): Float =
    ShareSafeZone.Top + ((ShareSafeZone.Height - (BrandIconSize + ShareBrandGap + cardHeight)) / 2f)
        .coerceAtLeast(0f)

/** Top edge of the card shell for a card [cardHeight] tall. */
internal fun shareCardTop(cardHeight: Float): Float =
    shareAssemblyTop(cardHeight) + BrandIconSize + ShareBrandGap

/**
 * Builds the layout for [kind] and [tier].
 *
 * [contentHeight] is the measured ink height of the body text for the slide being drawn. It is
 * what makes the card hug its content: pass the real height and the card grows to exactly that,
 * pass null and the layout reports the tallest box the card can offer, which is what pagination
 * measures against.
 */
internal fun storyLayout(
    kind: StoryCardKind,
    rated: Boolean = false,
    chapter: Boolean = false,
    tier: ShareSlideTier = ShareSlideTier.Short,
    paginated: Boolean = false,
    contentHeight: Float? = null
): StoryLayout {
    val cardHeight = when (kind) {
        StoryCardKind.Progress -> ShareCardMaxHeight
        StoryCardKind.Finished -> {
            val p = finishedProfile(tier)
            finishedFixedHeight(p, rated) + finishedBodyHeight(p, rated, contentHeight)
        }
        StoryCardKind.Quote -> {
            val q = quoteProfile(tier)
            quoteFixedHeight(q, chapter) + quoteBodyHeight(q, chapter, contentHeight)
        }
    }
    val cardTop = shareCardTop(cardHeight)
    val card = StoryBox(ShareSafeZone.Left, cardTop, ShareSafeZone.Right, cardTop + cardHeight)
    val brandTop = shareAssemblyTop(cardHeight)
    val brand = StoryBox(
        left = ShareSafeZone.Left,
        top = brandTop,
        right = ShareSafeZone.Right,
        bottom = brandTop + BrandIconSize
    )
    val contentLeft = card.left + ShareCardPad
    val contentRight = card.right - ShareCardPad
    val contentTop = card.top + ShareCardPad
    val contentBottom = card.bottom - ShareCardPad
    // Page badge sits in the quiet strip inside the card's top edge, clear of the centred cover.
    val page = if (paginated) {
        StoryBox(contentRight - 132f, card.top + 18f, contentRight, card.top + 58f)
    } else null

    return when (kind) {
        StoryCardKind.Progress -> {
            val cover = StoryBox(
                left = (ShareCanvasWidth - ProgressCoverWidth) / 2f,
                top = contentTop,
                right = (ShareCanvasWidth + ProgressCoverWidth) / 2f,
                bottom = contentTop + ProgressCoverHeight
            )
            val percentTop = cover.bottom + 56f
            val percent = StoryBox(contentLeft, percentTop, contentRight, percentTop + 160f)
            val status = StoryBox(contentLeft, percent.bottom, contentRight, percent.bottom + 44f)
            val barTop = status.bottom + 34f
            val bar = StoryBox(contentLeft, barTop, contentRight, barTop + 32f)
            val chapterBox = if (chapter) {
                StoryBox(
                    contentLeft,
                    bar.bottom + 34f,
                    contentRight,
                    bar.bottom + 34f + ChapterBandHeight
                )
            } else null
            val title = StoryBox(contentLeft, bar.bottom + 160f, contentRight, contentBottom - 54f)
            val author = StoryBox(contentLeft, title.bottom + 8f, contentRight, contentBottom)

            StoryLayout(
                kind = kind,
                brand = brand,
                card = card,
                cover = cover,
                percent = percent,
                status = status,
                bar = bar,
                chapter = chapterBox,
                badge = null,
                rating = null,
                page = null,
                dividerY = 0f,
                title = title,
                author = author,
                reviewLabel = null,
                body = null,
                percentSize = ProgressPercentSize,
                statusSize = StatusSize,
                chapterSize = ChapterSize,
                titleSize = TitleSize,
                authorSize = AuthorSize,
                pageSize = 26f,
                coverRadius = 26f
            )
        }

        StoryCardKind.Finished -> {
            val p = finishedProfile(tier)
            val coverLeft = (ShareCanvasWidth - p.coverWidth) / 2f
            val cover = StoryBox(
                left = coverLeft,
                top = contentTop,
                right = coverLeft + p.coverWidth,
                bottom = contentTop + p.coverHeight
            )
            // The pill wraps only its own text. It is centred on the canvas, never stretched to
            // the width of the card or of an invisible side column.
            val badgeLeft = (ShareCanvasWidth - p.badgeWidth) / 2f
            val badge = StoryBox(
                left = badgeLeft,
                top = cover.bottom + p.badgeGap,
                right = badgeLeft + p.badgeWidth,
                bottom = cover.bottom + p.badgeGap + p.badgeHeight
            )
            val rating = if (rated) {
                StoryBox(
                    contentLeft,
                    badge.bottom + p.ratingGap,
                    contentRight,
                    badge.bottom + p.ratingGap + p.ratingHeight
                )
            } else null
            val titleTop = badge.bottom + if (rated) p.ratedTitleGap else p.plainTitleGap
            val title = StoryBox(contentLeft, titleTop, contentRight, titleTop + p.titleHeight)
            val author = StoryBox(
                contentLeft,
                title.bottom + p.authorGap,
                contentRight,
                title.bottom + p.authorGap + p.authorHeight
            )
            val labelTop = author.bottom + p.labelGap
            val reviewLabel = StoryBox(contentLeft, labelTop, contentRight, labelTop + p.labelHeight)
            // Label and body are one block: the first line starts a fixed 14px under the label
            // and the card ends a pad under the last line, so the rail never spans a hole.
            val bodyTop = reviewLabel.bottom + ShareLabelBodyGap
            val body = StoryBox(
                contentLeft,
                bodyTop,
                contentRight,
                bodyTop + finishedBodyHeight(p, rated, contentHeight)
            )

            StoryLayout(
                kind = kind,
                brand = brand,
                card = card,
                cover = cover,
                percent = null,
                status = null,
                bar = null,
                chapter = null,
                badge = badge,
                rating = rating,
                page = page,
                dividerY = 0f,
                title = title,
                author = author,
                reviewLabel = reviewLabel,
                body = body,
                percentSize = ProgressPercentSize,
                statusSize = StatusSize,
                chapterSize = ChapterSize,
                titleSize = p.titleSize,
                authorSize = p.authorSize,
                pageSize = 26f,
                coverRadius = 26f
            )
        }

        StoryCardKind.Quote -> {
            val q = quoteProfile(tier)
            val coverLeft = (ShareCanvasWidth - q.coverWidth) / 2f
            val cover = StoryBox(
                left = coverLeft,
                top = contentTop,
                right = coverLeft + q.coverWidth,
                bottom = contentTop + q.coverHeight
            )
            val metaLeft = (ShareCanvasWidth - q.metaWidth) / 2f
            val metaRight = metaLeft + q.metaWidth
            val percentTop = cover.bottom + q.metaGap
            val percent = StoryBox(metaLeft, percentTop, metaRight, percentTop + q.percentHeight)
            val status = StoryBox(metaLeft, percent.bottom, metaRight, percent.bottom + q.statusHeight)
            val barTop = status.bottom + q.barGap
            val bar = StoryBox(metaLeft, barTop, metaRight, barTop + q.barHeight)
            val chapterBox = if (chapter) {
                StoryBox(
                    metaLeft,
                    bar.bottom + q.chapterGap,
                    metaRight,
                    bar.bottom + q.chapterGap + ChapterBandHeight
                )
            } else null
            val headerBottom = chapterBox?.bottom ?: bar.bottom
            val dividerY = headerBottom + q.dividerGap
            val bodyTop = dividerY + QuoteBodyGap
            val body = StoryBox(
                contentLeft,
                bodyTop,
                contentRight,
                bodyTop + quoteBodyHeight(q, chapter, contentHeight)
            )
            val titleTop = body.bottom + q.footerBodyGap
            val title = StoryBox(contentLeft, titleTop, contentRight, titleTop + q.titleHeight)
            val authorTop = title.bottom + q.authorGap
            val author = StoryBox(contentLeft, authorTop, contentRight, authorTop + q.authorHeight)

            StoryLayout(
                kind = kind,
                brand = brand,
                card = card,
                cover = cover,
                percent = percent,
                status = status,
                bar = bar,
                chapter = chapterBox,
                badge = null,
                rating = null,
                page = page,
                dividerY = dividerY,
                title = title,
                author = author,
                reviewLabel = null,
                body = body,
                percentSize = QuotePercentSize,
                statusSize = StatusSize,
                chapterSize = ChapterSize,
                titleSize = 36f,
                authorSize = 30f,
                pageSize = 26f,
                coverRadius = 22f
            )
        }
    }
}

/**
 * The body box a tier offers before any content is measured.
 *
 * This is the box pagination measures against, and it is the only place that decides how much
 * text one card can hold. Keeping it in this file means the planner cannot invent a body size
 * that the renderer does not draw.
 */
internal fun shareBodyBox(
    kind: StoryCardKind,
    rated: Boolean = false,
    chapter: Boolean = false,
    tier: ShareSlideTier = ShareSlideTier.Short
): StoryBox = requireNotNull(storyLayout(kind, rated = rated, chapter = chapter, tier = tier).body)

/** Y of the rule under the quote card's header, carried by the layout so every tier agrees. */
internal fun quoteDividerY(layout: StoryLayout): Float = layout.dividerY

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
 */

/** The 9:16 canvas every card is rasterised at. */
internal const val ShareCanvasWidth = 1080
internal const val ShareCanvasHeight = 1920

/**
 * The band of the canvas Instagram actually leaves visible.
 *
 * The Story viewer draws its own chrome over the image. Across the top it puts the profile
 * picture, the username and the close button; across the bottom it puts the reply bar, the heart
 * and the share icons. Roughly 13% of the height is lost at the top and 15 to 16% at the bottom,
 * which on a 1080x1920 story is about 250px and 300px. Content in those bands is simply covered
 * on the phone, so no card content is allowed there.
 *
 * The *background* still bleeds across the full canvas: the gradient and the cover wash run edge
 * to edge, and only the content is confined to this box. That is what makes the card feel full
 * screen while staying readable.
 */
internal object ShareSafeZone {
    /** 250px: 13% of 1920, reserved for the profile row and close button. */
    const val Top = 250f

    /** 1620px: 1920 minus 300px (15.6%), reserved for the reply bar and the action icons. */
    const val Bottom = 1620f

    /** Usable height, 1370px. */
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

/** Shared card shell: the same frame for all three formats, so a run of shares lines up. */
internal const val ShareCardTop = 372f
internal const val ShareCardBottom = ShareSafeZone.Bottom

/** Inner padding, and the breathing room left under the last block. */
internal const val ShareCardPad = 64f
private const val ShareCardFootPad = 44f

/** Baseline the brand lockup is drawn on. Its icon top lands at 258.8, inside the safe zone. */
internal const val brandBaseline = 320f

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

/** Content column inside the card: the card minus its padding. */
private const val ContentLeft = ShareSafeZone.Left + ShareCardPad
private const val ContentRight = ShareSafeZone.Right - ShareCardPad
private const val ContentTop = ShareCardTop + ShareCardPad
private const val ContentBottom = ShareCardBottom - ShareCardFootPad

/** Cover sizes per template. Progress keeps the tallest cover, the finished card trades cover for review. */
private const val ProgressCoverWidth = 320f
private const val ProgressCoverHeight = 460f
private const val FinishedCoverWidth = 300f
private const val FinishedCoverHeight = 420f
private const val QuoteCoverWidth = 260f
private const val QuoteCoverHeight = 368f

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

/**
 * Builds the layout for [kind].
 *
 * The vertical rhythm is hand-tuned but expressed once, as arithmetic over the content column, so
 * the finished card's review always ends exactly on [ContentBottom] and the quote card's quote
 * always owns everything between its header and its attribution. Nothing here depends on the book
 * or the review length: a long review is fitted inside [StoryLayout.body], never by moving the
 * blocks around it.
 */
/**
 * Header spacing for the review card. Short is the original hero layout; longer entries trade
 * cover height and label gaps for reading room. Long moves the cover beside the identity block,
 * which is the only way a 200+ word review can stay legible on one 9:16 card.
 */
private data class FinishedProfile(
    val coverWidth: Float,
    val coverHeight: Float,
    val badgeGap: Float,
    val badgeHeight: Float,
    val ratingGap: Float,
    val ratingHeight: Float,
    val ratedTitleGap: Float,
    val plainTitleGap: Float,
    val titleHeight: Float,
    val authorHeight: Float,
    val labelGap: Float,
    val labelHeight: Float,
    val inlineCover: Boolean,
    val titleSize: Float,
    val authorSize: Float
)

private fun finishedProfile(tier: ShareSlideTier): FinishedProfile = when (tier) {
    ShareSlideTier.Short -> FinishedProfile(
        300f, 420f, 28f, 56f, 18f, 48f, 102f, 36f, 120f, 38f, 38f, 38f, false, 46f, 32f
    )
    ShareSlideTier.Medium -> FinishedProfile(
        240f, 280f, 18f, 48f, 12f, 40f, 62f, 24f, 88f, 36f, 22f, 32f, false, 42f, 28f
    )
    ShareSlideTier.Long -> FinishedProfile(
        150f, 170f, 8f, 40f, 8f, 32f, 44f, 18f, 56f, 28f, 10f, 22f, true, 34f, 24f
    )
}

/** Equivalent spacing profile for the quote card's editorial header. */
private data class QuoteProfile(
    val coverWidth: Float,
    val coverHeight: Float,
    val dividerGap: Float,
    val bodyGap: Float,
    val footerOffset: Float,
    val footerBodyGap: Float,
    val titleHeight: Float,
    val authorOffset: Float,
    val authorHeight: Float
)

private fun quoteProfile(tier: ShareSlideTier): QuoteProfile = when (tier) {
    ShareSlideTier.Short -> QuoteProfile(260f, 368f, 40f, 40f, 136f, 40f, 76f, 52f, 38f)
    ShareSlideTier.Medium -> QuoteProfile(220f, 280f, 28f, 28f, 124f, 32f, 66f, 46f, 34f)
    ShareSlideTier.Long -> QuoteProfile(150f, 200f, 20f, 20f, 112f, 24f, 58f, 42f, 30f)
}

/**
 * Builds the layout for [kind] and [tier].
 *
 * The tier changes only the height of the header and the cover, never the safe zone or the card
 * shell. The body box is whatever remains above the safe bottom, so [planShareCards] can measure
 * the real space available instead of guessing from a word count. Short tier reproduces the
 * original geometry exactly, which keeps older cards visually stable.
 */
internal fun storyLayout(
    kind: StoryCardKind,
    rated: Boolean = false,
    chapter: Boolean = false,
    tier: ShareSlideTier = ShareSlideTier.Short,
    paginated: Boolean = false
): StoryLayout {
    val card = StoryBox(ShareSafeZone.Left, ShareCardTop, ShareSafeZone.Right, ShareCardBottom)
    val brandTop = brandIconTop()
    val brand = StoryBox(
        left = ShareSafeZone.Left,
        top = brandTop,
        right = ShareSafeZone.Right,
        bottom = brandTop + BrandIconSize
    )
    // Page badge sits in the quiet strip between the lockup and the card's cover. It only exists
    // on paginated cards, so a single-card share keeps the original composition.
    val page = if (paginated) {
        StoryBox(ContentRight - 132f, ShareCardTop + 16f, ContentRight, ShareCardTop + 56f)
    } else null

    return when (kind) {
        StoryCardKind.Progress -> {
            val cover = StoryBox(
                left = (ShareCanvasWidth - ProgressCoverWidth) / 2f,
                top = ContentTop,
                right = (ShareCanvasWidth + ProgressCoverWidth) / 2f,
                bottom = ContentTop + ProgressCoverHeight
            )
            val percentTop = cover.bottom + 56f
            val percent = StoryBox(ContentLeft, percentTop, ContentRight, percentTop + 160f)
            val status = StoryBox(ContentLeft, percent.bottom, ContentRight, percent.bottom + 44f)
            val barTop = status.bottom + 34f
            val bar = StoryBox(ContentLeft, barTop, ContentRight, barTop + 32f)
            val chapterBox = if (chapter) {
                StoryBox(
                    ContentLeft,
                    bar.bottom + 34f,
                    ContentRight,
                    bar.bottom + 34f + ChapterBandHeight
                )
            } else null
            val title = StoryBox(ContentLeft, bar.bottom + 160f, ContentRight, ContentBottom - 54f)
            val author = StoryBox(ContentLeft, title.bottom + 8f, ContentRight, ContentBottom)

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
            val coverLeft = if (p.inlineCover) ContentLeft else (ShareCanvasWidth - p.coverWidth) / 2f
            val cover = StoryBox(
                left = coverLeft,
                top = ContentTop,
                right = coverLeft + p.coverWidth,
                bottom = ContentTop + p.coverHeight
            )
            // In the long layout the identity block sits beside the cover, exactly as it does on
            // the quote card. Metadata stays full width on the shorter layouts.
            val metaLeft = if (p.inlineCover) cover.right + 24f else ContentLeft
            val badge = StoryBox(
                left = if (p.inlineCover) metaLeft else cover.left + 20f,
                top = cover.bottom + p.badgeGap,
                right = if (p.inlineCover) ContentRight else cover.right - 20f,
                bottom = cover.bottom + p.badgeGap + p.badgeHeight
            )
            val rating = if (rated) {
                StoryBox(
                    metaLeft,
                    badge.bottom + p.ratingGap,
                    ContentRight,
                    badge.bottom + p.ratingGap + p.ratingHeight
                )
            } else null
            val titleTop = badge.bottom + if (rated) p.ratedTitleGap else p.plainTitleGap
            val title = StoryBox(metaLeft, titleTop, ContentRight, titleTop + p.titleHeight)
            val author = StoryBox(
                metaLeft,
                title.bottom + 8f,
                ContentRight,
                title.bottom + 8f + p.authorHeight
            )
            val headerBottom = maxOf(cover.bottom, author.bottom)
            val labelTop = headerBottom + p.labelGap
            val reviewLabel = StoryBox(ContentLeft, labelTop, ContentRight, labelTop + p.labelHeight)
            // The review owns every pixel left above the safe bottom.
            val body = StoryBox(ContentLeft, reviewLabel.bottom + 8f, ContentRight, ContentBottom)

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
            val cover = StoryBox(
                left = ContentLeft,
                top = ContentTop,
                right = ContentLeft + q.coverWidth,
                bottom = ContentTop + q.coverHeight
            )
            val metaLeft = cover.right + 44f
            val percentTop = cover.top + 34f
            val percent = StoryBox(metaLeft, percentTop, ContentRight, percentTop + 118f)
            val status = StoryBox(metaLeft, percent.bottom, ContentRight, percent.bottom + 40f)
            val barTop = status.bottom + 26f
            val bar = StoryBox(metaLeft, barTop, ContentRight, barTop + 30f)
            val chapterBox = if (chapter) {
                val top = bar.bottom + 12f
                StoryBox(
                    metaLeft,
                    top,
                    ContentRight,
                    (top + ChapterBandHeight).coerceAtMost(cover.bottom - 4f)
                )
            } else null
            val titleTop = ContentBottom - q.footerOffset
            val title = StoryBox(ContentLeft, titleTop, ContentRight, titleTop + q.titleHeight)
            val author = StoryBox(
                ContentLeft,
                ContentBottom - q.authorOffset,
                ContentRight,
                ContentBottom - q.authorOffset + q.authorHeight
            )
            val dividerY = cover.bottom + q.dividerGap
            val body = StoryBox(
                ContentLeft,
                dividerY + q.bodyGap,
                ContentRight,
                title.top - q.footerBodyGap
            )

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

/** Y of the rule under the quote card's header, carried by the layout so every tier agrees. */
internal fun quoteDividerY(layout: StoryLayout): Float = layout.dividerY

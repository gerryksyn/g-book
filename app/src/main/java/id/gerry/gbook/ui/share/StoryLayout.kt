package id.gerry.gbook.ui.share

import id.gerry.gbook.Book
import id.gerry.gbook.ChapterTitles
import id.gerry.gbook.ReadingProgress
import id.gerry.gbook.chapterProgress
import id.gerry.gbook.readingProgress
import id.gerry.gbook.snapRating
import kotlin.math.max

/**
 * Geometry for the three Instagram Story cards, in canvas pixels on a 1080x1920 canvas.
 *
 * The whole point of this file is that the layout is *data*, not drawing code. The canvas
 * renderer in [ShareUtils] and the in-app preview both read the same boxes and the same
 * pre-wrapped lines, so the preview cannot promise something the exported PNG does not do.
 *
 * v1.4.0 replaced the vertically stacked header with one editorial horizontal header shared by
 * the review and quote cards: a fixed 210x315 cover on the left, and a left-aligned metadata
 * column (pill, title, author, optional stars) beside it. The cover never shrinks, whatever the
 * length of the text, and every text column is wrapped against the exact right edge it will be
 * drawn into.
 */

/** The 9:16 canvas every card is rasterised at. */
internal const val ShareCanvasWidth = 1080
internal const val ShareCanvasHeight = 1920

/**
 * The band of the canvas Instagram actually leaves visible.
 *
 * The Story viewer draws its own chrome over the image: the profile row and close button across
 * the top, the reply bar and action icons across the bottom. The card keeps 52px of its own
 * padding below the last line, so the text ends 52px above the reserve and the reply bar only
 * ever covers the card's bottom border, never a glyph.
 *
 * The *background* still bleeds across the full canvas: the gradient and the cover wash run edge
 * to edge, and only the content is confined to this box.
 */
internal object ShareSafeZone {
    /** 220px: reserved for the profile row and close button. */
    const val Top = 220f

    /** 1710px: reserved for the reply bar and the action icons. */
    const val Bottom = 1710f

    /** Usable height, 1490px. */
    const val Height = Bottom - Top

    /** Outer side margin of every card. v1.4.0 narrowed this to 60 to widen the content box. */
    const val Left = 60f
    const val Right = ShareCanvasWidth - 60f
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

/** Inner padding of the card shell. Equal on all four sides. */
internal const val ShareCardPad = 52f

/** Wordmark and icon sizes, shared by the canvas renderer and the in-app preview. */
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
 * 1490 - 72 - 48 = 1370. Every card clamps its content-measured height to this.
 */
internal const val ShareCardMaxHeight = ShareSafeZone.Height - BrandIconSize - ShareBrandGap

/** Inner content box: the card minus its padding. x = 112..968, width 856. */
internal const val ShareInnerLeft = ShareSafeZone.Left + ShareCardPad
internal const val ShareInnerRight = ShareSafeZone.Right - ShareCardPad
internal const val ShareInnerWidth = ShareInnerRight - ShareInnerLeft

/** The fixed cover: 210x315, a 2:3 book ratio, identical on every card and every tier. */
internal const val ShareCoverWidth = 210f
internal const val ShareCoverHeight = 315f
internal const val ShareCoverRadius = 18f

/** Gap between the cover and the metadata column. */
internal const val ShareMetaGap = 36f

/** Left edge of the metadata column: 112 + 210 + 36 = 358. */
internal const val ShareMetaLeft = ShareInnerLeft + ShareCoverWidth + ShareMetaGap

/** Width of the metadata column: 968 - 358 = 610. */
internal const val ShareMetaWidth = ShareInnerRight - ShareMetaLeft

/** The 4px accent rail and the 24px gap that together push the body text to x = 140. */
internal const val ShareRailWidth = 4f
internal const val ShareRailGap = 24f
internal const val ShareBodyStartX = ShareInnerLeft + ShareRailWidth + ShareRailGap

/** Gap between the MY REVIEW label and the first body line. */
internal const val ShareLabelBodyGap = 14f

/** Height of the MY REVIEW eyebrow box. */
internal const val ShareLabelHeight = 28f

/** Vertical breathing room above and below the divider. */
internal const val ShareDividerGap = 32f

/** Thickness of the divider rule. */
internal const val ShareDividerThickness = 1.5f

/** Pill metrics: a wrap-content capsule, measured from its own text. */
internal const val SharePillHeight = 50f
internal const val SharePillTextSize = 30f
internal const val SharePillPadX = 28f

/**
 * Header type.
 *
 * v1.4.0 polish scales the metadata column up so it balances the 210x315 cover. The title has no
 * line cap and is never ellipsized: [fitShareTitle] walks this ladder from largest to smallest
 * and keeps the first step whose wrapped lines still let the whole stack fit beside the cover.
 * If even the smallest step is taller than the cover, the header simply grows past 315px and
 * every line is kept.
 */
internal val ShareTitleSizes = floatArrayOf(56f, 48f, 42f, 36f, 32f)
internal const val ShareTitleMinSize = 32f
internal const val ShareTitleLineFactor = 1.24f
internal const val ShareAuthorSize = 33f
internal const val ShareAuthorLineHeight = 41f
internal const val ShareAuthorMaxLines = 2
internal const val ShareRatingHeight = 52f
private const val SharePillGap = 18f
private const val ShareTitleAuthorGap = 12f
private const val ShareRatingGap = 14f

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
 * The inverse of [brandIconTop]. The renderer derives its baseline from the box the layout
 * produced, so the lockup can follow the card as the card's height changes.
 */
internal fun brandBaselineAt(iconTop: Float, iconSize: Float = BrandIconSize, capHeight: Float = brandCapHeight()): Float =
    iconTop + (capHeight + iconSize) / 2f

/**
 * Left edge of the icon frame once the whole lockup is centred on [canvasWidth].
 */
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
 * The canvas renderer and the in-app preview both draw from these constants, so a card cannot
 * show a chapter count in the exported PNG while the preview shows something else. None of them
 * carries a chapter number, a page number or any other count.
 */
internal object StoryCopy {
    const val Reading = "READ"
    const val Complete = "COMPLETE"
    const val FinishedBadge = "FINISHED"
    const val QuoteBadge = "QUOTE"
    const val ReviewLabel = "MY REVIEW"
}

/**
 * The one rating value the finished card renders.
 *
 * Both the Canvas exporter and the preview call this before they ask for [storyLayout], so a
 * selected rating can never be dropped by a default `rated = false` argument. It also snaps the
 * stored value one last time, which keeps an old or hand-edited book from producing a star that
 * is neither full nor half.
 */
internal fun finishedStoryRating(book: Book): Float? = snapRating(book.rating)

/**
 * The authored chapter title for the reader's current position, or null when the book has none.
 *
 * The card only prints a title the publisher actually wrote; anything blank or placeholder
 * returns null so the chapter band collapses instead of showing a made-up label.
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

/** Status line for the progress card. */
internal fun storyStatusLabel(finished: Boolean): String =
    if (finished) StoryCopy.Complete else StoryCopy.Reading

/**
 * All app-generated card copy, exposed so a JVM test can assert that no count ever appears on a
 * card. Book titles, quotes and reviews are reader content and are deliberately not included.
 */
internal fun storyCardCopy(kind: StoryCardKind, finished: Boolean): List<String> = listOfNotNull(
    StoryCopy.FinishedBadge.takeIf { kind == StoryCardKind.Finished },
    StoryCopy.QuoteBadge.takeIf { kind == StoryCardKind.Quote },
    storyStatusLabel(finished).takeIf { kind == StoryCardKind.Progress },
    StoryCopy.ReviewLabel
)

/**
 * One card's full layout: every rectangle the renderer needs, the pre-wrapped header lines, and
 * the type sizes that belong to those rectangles.
 */
internal data class StoryLayout(
    val kind: StoryCardKind,
    val brand: StoryBox,
    val card: StoryBox,
    val cover: StoryBox,
    /** Reading percentage. Progress card only. */
    val percent: StoryBox?,
    /** READ / COMPLETE caption. Progress card only. */
    val status: StoryBox?,
    /** Progress bar. Progress card only. */
    val bar: StoryBox?,
    /** Authored chapter title. Null when the book has no usable chapter metadata. */
    val chapter: StoryBox?,
    /** Wrap-content pill: FINISHED on reviews, QUOTE on quotes. Null on the progress card. */
    val badge: StoryBox?,
    /** Star row under the metadata column. Null on an unrated review or a quote. */
    val rating: StoryBox?,
    /** Page badge ("1 / 2") on a paginated card. Null on a single-card share. */
    val page: StoryBox?,
    /** Rule between the header and the body. Zero when there is no body. */
    val dividerY: Float,
    val title: StoryBox,
    val author: StoryBox,
    val reviewLabel: StoryBox?,
    /** Body text column. Left edge is [ShareBodyStartX], so the rail never eats a wrapped line. */
    val body: StoryBox?,
    /** Text inside the pill, or null on the progress card. */
    val badgeText: String?,
    /** Title wrapped at its chosen size, drawn verbatim; never truncated. */
    val titleLines: List<String>,
    /** Author already wrapped to its two-line budget, drawn verbatim. */
    val authorLines: List<String>,
    val percentSize: Float,
    val statusSize: Float,
    val chapterSize: Float,
    val titleSize: Float,
    val titleLineHeight: Float,
    val authorSize: Float,
    val authorLineHeight: Float,
    val badgeSize: Float,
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

/** The progress card keeps its own vertical showcase; it is not a review or a quote card. */
private const val ProgressCoverWidth = 320f
private const val ProgressCoverHeight = 460f
private const val ProgressPercentSize = 124f
private const val StatusSize = 30f
private const val ChapterSize = 30f
private const val ProgressTitleSize = 46f
private const val ProgressAuthorSize = 32f
private const val ChapterBandHeight = 104f

/** Right-side allowance for header text, which is always upright. */
private fun headerSafety(textSize: Float): Float = shareSafetyMargin(textSize, italic = false)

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

/** The pill label a template prints. */
internal fun storyPillText(kind: StoryCardKind): String? = when (kind) {
    StoryCardKind.Finished -> StoryCopy.FinishedBadge
    StoryCardKind.Quote -> StoryCopy.QuoteBadge
    StoryCardKind.Progress -> null
}

/** Wrap-content pill width: its own measured text plus a fixed horizontal padding. */
internal fun sharePillWidth(text: String, measurer: TextWidthMeasurer): Float =
    measurer.measure(text, SharePillTextSize, bold = true, italic = false) + SharePillPadX * 2f

/** Measured height of the metadata column beside the cover. */
private fun metaStackHeight(
    pillHeight: Float,
    titleHeight: Float,
    authorHeight: Float,
    ratingHeight: Float
): Float {
    var height = 0f
    if (pillHeight > 0f) height += pillHeight + SharePillGap
    height += titleHeight + ShareTitleAuthorGap + authorHeight
    if (ratingHeight > 0f) height += ShareRatingGap + ratingHeight
    return height
}

/** The title at one ladder step: the size, its line box, and every wrapped line. */
internal data class ShareTitleFit(
    val size: Float,
    val lineHeight: Float,
    val lines: List<String>
) {
    val height: Float get() = max(1, lines.size) * lineHeight
}

/**
 * Picks the largest bold title step whose full stack still fits beside the 315px cover.
 *
 * Every step wraps with the real [measurer] against `metaMaxWidth - rightSafetyMargin`, and no
 * line is ever dropped or ellipsized. When even the smallest step overflows, that step is
 * returned with all its lines intact so the caller can grow the header instead of cutting text.
 */
internal fun fitShareTitle(
    title: String,
    measurer: TextWidthMeasurer,
    pillHeight: Float = SharePillHeight,
    authorHeight: Float = ShareAuthorLineHeight,
    ratingHeight: Float = 0f
): ShareTitleFit {
    val limit = ShareMetaWidth - shareSafetyMargin(ShareTitleMinSize, italic = false)
    var last: ShareTitleFit? = null
    ShareTitleSizes.forEach { size ->
        val lineHeight = size * ShareTitleLineFactor
        val lines = wrapShareParagraph(title, size, limit, measurer, bold = true, italic = false)
        val fit = ShareTitleFit(size, lineHeight, lines)
        last = fit
        val stack = metaStackHeight(pillHeight, fit.height, authorHeight, ratingHeight)
        if (stack <= ShareCoverHeight) return fit
    }
    return last ?: ShareTitleFit(ShareTitleMinSize, ShareTitleMinSize * ShareTitleLineFactor, emptyList())
}

/**
 * Builds the layout for [kind].
 *
 * [contentHeight] is the measured ink height of the body text for the slide being drawn. It is
 * what makes the card hug its content: pass the real height and the card grows to exactly that,
 * pass null and the layout reports the tallest body the card can offer, which is what pagination
 * measures against.
 *
 * [hasBody] is false for a rating-only review card, where the divider, the MY REVIEW label and
 * the accent rail are omitted entirely instead of being left dangling over an empty section.
 *
 * [title] and [author] are the raw book strings. They are wrapped here with [measurer] so the
 * header height the card is built from is the height the renderer actually draws.
 */
internal fun storyLayout(
    kind: StoryCardKind,
    rated: Boolean = false,
    chapter: Boolean = false,
    paginated: Boolean = false,
    contentHeight: Float? = null,
    hasBody: Boolean = true,
    title: String = "Untitled",
    author: String = "Unknown author",
    measurer: TextWidthMeasurer = MetricTextMeasurer
): StoryLayout {
    val pillText = storyPillText(kind)
    val pillWidth = pillText?.let {
        sharePillWidth(it, measurer).coerceAtMost(ShareMetaWidth - headerSafety(SharePillTextSize))
    }

    val titleText = title.ifBlank { "Untitled" }
    val authorText = cleanShareAuthor(author).ifBlank { "Unknown author" }
    val authorLimit = ShareMetaWidth - headerSafety(ShareAuthorSize)
    val authorLines = wrapShareLimited(
        authorText, ShareAuthorSize, authorLimit, ShareAuthorMaxLines, measurer
    )
    val authorHeight = max(1, authorLines.size) * ShareAuthorLineHeight
    val ratingHeight = if (kind == StoryCardKind.Finished && rated) ShareRatingHeight else 0f
    val pillHeight = if (pillText != null) SharePillHeight else 0f
    // The title walks the size ladder until the full stack fits beside the cover. It is never
    // capped or ellipsized: if even the smallest step overflows, every line is kept and the
    // header grows past 315px below.
    val titleFit = fitShareTitle(
        title = titleText,
        measurer = measurer,
        pillHeight = pillHeight,
        authorHeight = authorHeight,
        ratingHeight = ratingHeight
    )
    val titleLines = titleFit.lines
    val titleHeight = titleFit.height
    val stackHeight = metaStackHeight(
        pillHeight = pillHeight,
        titleHeight = titleHeight,
        authorHeight = authorHeight,
        ratingHeight = ratingHeight
    )

    val headerHeight = max(ShareCoverHeight, stackHeight)
    val chapterBand = if (kind == StoryCardKind.Quote && chapter) 16f + ChapterBandHeight else 0f
    val sectionHeight = when {
        kind == StoryCardKind.Progress -> 0f
        !hasBody -> 0f
        kind == StoryCardKind.Finished -> ShareDividerGap * 2f + ShareLabelHeight + ShareLabelBodyGap
        else -> ShareDividerGap * 2f
    }
    val fixedHeight = ShareCardPad * 2f + headerHeight + chapterBand + sectionHeight
    val available = (ShareCardMaxHeight - fixedHeight).coerceAtLeast(1f)
    val bodyHeight = when {
        kind == StoryCardKind.Progress -> 0f
        !hasBody -> 0f
        else -> (contentHeight ?: available).coerceIn(1f, available)
    }
    val cardHeight = if (kind == StoryCardKind.Progress) ShareCardMaxHeight else fixedHeight + bodyHeight

    val cardTop = shareCardTop(cardHeight)
    val card = StoryBox(ShareSafeZone.Left, cardTop, ShareSafeZone.Right, cardTop + cardHeight)
    val brandTop = shareAssemblyTop(cardHeight)
    val brand = StoryBox(
        left = ShareSafeZone.Left,
        top = brandTop,
        right = ShareSafeZone.Right,
        bottom = brandTop + BrandIconSize
    )
    val innerTop = card.top + ShareCardPad
    val innerBottom = card.bottom - ShareCardPad

    // Page pill sits in the card's top padding band, clear of the header, the metadata column
    // and the body, so it can never collide with any of them.
    val page = if (paginated) {
        StoryBox(ShareInnerRight - 96f, card.top + 10f, ShareInnerRight, card.top + 46f)
    } else null

    if (kind == StoryCardKind.Progress) {
        // The progress card keeps its own centred showcase and its own larger identity type, so
        // its lines are wrapped against the full inner width at the sizes it actually draws.
        val progressTitleLines = wrapShareLimited(
            title.ifBlank { "Untitled" },
            ProgressTitleSize,
            ShareInnerWidth - headerSafety(ProgressTitleSize),
            2,
            measurer,
            bold = true
        )
        val progressAuthorLines = wrapShareLimited(
            cleanShareAuthor(author).ifBlank { "Unknown author" },
            ProgressAuthorSize,
            ShareInnerWidth - headerSafety(ProgressAuthorSize),
            2,
            measurer
        )
        val cover = StoryBox(
            left = (ShareCanvasWidth - ProgressCoverWidth) / 2f,
            top = innerTop,
            right = (ShareCanvasWidth + ProgressCoverWidth) / 2f,
            bottom = innerTop + ProgressCoverHeight
        )
        val percentTop = cover.bottom + 56f
        val percent = StoryBox(ShareInnerLeft, percentTop, ShareInnerRight, percentTop + 160f)
        val status = StoryBox(ShareInnerLeft, percent.bottom, ShareInnerRight, percent.bottom + 44f)
        val barTop = status.bottom + 34f
        val bar = StoryBox(ShareInnerLeft, barTop, ShareInnerRight, barTop + 32f)
        val chapterBox = if (chapter) {
            StoryBox(ShareInnerLeft, bar.bottom + 34f, ShareInnerRight, bar.bottom + 34f + ChapterBandHeight)
        } else null
        val titleBox = StoryBox(ShareInnerLeft, bar.bottom + 160f, ShareInnerRight, innerBottom - 54f)
        val authorBox = StoryBox(ShareInnerLeft, titleBox.bottom + 8f, ShareInnerRight, innerBottom)
        return StoryLayout(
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
            title = titleBox,
            author = authorBox,
            reviewLabel = null,
            body = null,
            badgeText = null,
            titleLines = progressTitleLines,
            authorLines = progressAuthorLines,
            percentSize = ProgressPercentSize,
            statusSize = StatusSize,
            chapterSize = ChapterSize,
            titleSize = ProgressTitleSize,
            titleLineHeight = ProgressTitleSize * 1.36f,
            authorSize = ProgressAuthorSize,
            authorLineHeight = ProgressAuthorSize * 1.36f,
            badgeSize = SharePillTextSize,
            pageSize = 24f,
            coverRadius = 26f
        )
    }

    val cover = StoryBox(
        left = ShareInnerLeft,
        top = innerTop,
        right = ShareInnerLeft + ShareCoverWidth,
        bottom = innerTop + ShareCoverHeight
    )
    // The metadata stack is centred against the cover, so a short title sits level with the
    // middle of the artwork instead of clinging to its top edge.
    var cursor = innerTop + (headerHeight - stackHeight) / 2f
    val badge = pillText?.let { text ->
        StoryBox(ShareMetaLeft, cursor, ShareMetaLeft + pillWidth!!, cursor + SharePillHeight).also {
            cursor = it.bottom + SharePillGap
        }
    }
    val titleBox = StoryBox(ShareMetaLeft, cursor, ShareInnerRight, cursor + titleHeight)
    cursor = titleBox.bottom + ShareTitleAuthorGap
    val authorBox = StoryBox(ShareMetaLeft, cursor, ShareInnerRight, cursor + authorHeight)
    cursor = authorBox.bottom
    val rating = if (ratingHeight > 0f) {
        StoryBox(ShareMetaLeft, cursor + ShareRatingGap, ShareInnerRight, cursor + ShareRatingGap + ratingHeight)
    } else null

    val headerBottom = innerTop + headerHeight
    val chapterBox = if (kind == StoryCardKind.Quote && chapter) {
        StoryBox(
            ShareInnerLeft,
            headerBottom + 16f,
            ShareInnerRight,
            headerBottom + 16f + ChapterBandHeight
        )
    } else null
    val dividerY = if (hasBody) (chapterBox?.bottom ?: headerBottom) + ShareDividerGap else 0f
    val reviewLabel: StoryBox?
    val body: StoryBox?
    if (!hasBody) {
        reviewLabel = null
        body = null
    } else if (kind == StoryCardKind.Finished) {
        val labelTop = dividerY + ShareDividerGap
        reviewLabel = StoryBox(ShareInnerLeft, labelTop, ShareInnerRight, labelTop + ShareLabelHeight)
        val bodyTop = reviewLabel.bottom + ShareLabelBodyGap
        body = StoryBox(ShareBodyStartX, bodyTop, ShareInnerRight, bodyTop + bodyHeight)
    } else {
        reviewLabel = null
        val bodyTop = dividerY + ShareDividerGap
        body = StoryBox(ShareBodyStartX, bodyTop, ShareInnerRight, bodyTop + bodyHeight)
    }

    return StoryLayout(
        kind = kind,
        brand = brand,
        card = card,
        cover = cover,
        percent = null,
        status = null,
        bar = null,
        chapter = chapterBox,
        badge = badge,
        rating = rating,
        page = page,
        dividerY = dividerY,
        title = titleBox,
        author = authorBox,
        reviewLabel = reviewLabel,
        body = body,
        badgeText = pillText,
        titleLines = titleLines,
        authorLines = authorLines,
        percentSize = ProgressPercentSize,
        statusSize = StatusSize,
        chapterSize = ChapterSize,
        titleSize = titleFit.size,
        titleLineHeight = titleFit.lineHeight,
        authorSize = ShareAuthorSize,
        authorLineHeight = ShareAuthorLineHeight,
        badgeSize = SharePillTextSize,
        pageSize = 24f,
        coverRadius = ShareCoverRadius
    )
}

/**
 * The body box a card offers before any content is measured.
 *
 * This is the box pagination measures against, and it is the only place that decides how much
 * text one card can hold. The left edge is [ShareBodyStartX], so the accent rail is already
 * accounted for and no wrapped line can ever run under it.
 */
internal fun shareBodyBox(
    kind: StoryCardKind,
    rated: Boolean = false,
    chapter: Boolean = false,
    title: String = "Untitled",
    author: String = "Unknown author",
    measurer: TextWidthMeasurer = MetricTextMeasurer
): StoryBox = requireNotNull(
    storyLayout(
        kind = kind,
        rated = rated,
        chapter = chapter,
        title = title,
        author = author,
        measurer = measurer
    ).body
)

/** Y of the rule between the header and the body, carried by the layout so every card agrees. */
internal fun quoteDividerY(layout: StoryLayout): Float = layout.dividerY

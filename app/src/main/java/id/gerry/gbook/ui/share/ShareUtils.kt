package id.gerry.gbook.ui.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import androidx.core.content.FileProvider
import id.gerry.gbook.Book
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.R
import id.gerry.gbook.ReadingProgress
import id.gerry.gbook.readingProgress
import id.gerry.gbook.bookIsComplete
import id.gerry.gbook.ratingCardScore
import id.gerry.gbook.snapRating
import id.gerry.gbook.ui.theme.RatingStarEmptyArgb
import id.gerry.gbook.ui.theme.RatingStarGoldArgb
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/**
 * Story-format sharing: renders a polished 1080x1920 image for the Quote, Progress and Finished
 * cards.
 *
 * v1.1.6 rebuilt all three around [StoryLayout]. The composition now fills the whole Instagram
 * Story safe zone instead of a fixed 1536px card with a dead band under it, the book cover is a
 * hero element rather than a thumbnail, and every rectangle comes from the shared layout so the
 * in-app preview ([ShareCard.kt]) and this renderer cannot drift apart.
 *
 * The background is the one part that is *not* confined: the gradient and the cover wash run edge
 * to edge across the full 9:16 canvas, so the card reads as a full screen story rather than a
 * framed picture floating in black.
 */
private const val ACCENT = 0xFFCDB7FF.toInt()
private const val ACCENT_2 = 0xFFE7B8FF.toInt()
private const val WIDTH = ShareCanvasWidth
private const val HEIGHT = ShareCanvasHeight

/**
 * Resolution the cover is decoded at.
 *
 * The cover is used twice on the card: once as the full-bleed background wash, cropped and drawn
 * behind a heavy scrim, and once as the hero artwork at 210x315. 900px covers the hero case
 * crisply without decoding the original (often 1600x2400, about 15 MB) on the share path.
 */
private const val HERO_COVER_TARGET_PX = 900

/** The preview draws at full story resolution so it is the same bitmap the export produces. */
private const val PREVIEW_COVER_TARGET_PX = 900

/**
 * The one measurer the app uses for card layout.
 *
 * It measures with the same `TextPaint` the renderer draws with: serif, the same weight and
 * slant, the same size. Every card string is serif so one measurer covers the whole card. The
 * four faces are cached and the paint is only retargeted when the size actually changes, which
 * keeps a full plan down to a few hundred cheap `measureText` calls.
 *
 * Synchronised because the exporter plans off the main thread while the live fit label in the
 * review sheet and the quote toolbar plans on it.
 */
internal object AndroidTextMeasurer : TextWidthMeasurer {
    private val paints = arrayOfNulls<TextPaint>(4)

    @Synchronized
    override fun measure(text: String, textSizePx: Float, bold: Boolean, italic: Boolean): Float {
        val index = (if (bold) 2 else 0) + (if (italic) 1 else 0)
        var paint = paints[index]
        if (paint == null) {
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.SERIF, style)
            }
            paints[index] = paint
        }
        if (paint.textSize != textSizePx) paint.textSize = textSizePx
        return paint.measureText(text)
    }
}

/**
 * Renders a review as one or more numbered story cards.
 *
 * The caller already holds the latest in-memory book. A fresh GBookStore read here used to race
 * with SharedPreferences.apply() and return an older snapshot, so every share surface uses the
 * same passed-in book and the same readingProgress().
 */
internal fun renderReviewCards(context: Context, book: Book, review: String? = null): List<File> {
    val progress = readingProgress(book)
    if (!bookIsComplete(book, progress)) {
        return listOfNotNull(
            renderStoryCard(context, book, StoryCardKind.Progress, progress)
        )
    }
    val text = (review?.takeIf { it.isNotBlank() } ?: book.review.orEmpty()).trim()
    if (text.isEmpty()) {
        return listOfNotNull(
            renderStoryCard(context, book, StoryCardKind.Finished, progress)
        )
    }
    val plan = planForBody(
        kind = StoryCardKind.Finished,
        text = text,
        rated = finishedStoryRating(book) != null,
        title = book.title,
        author = book.author,
        measurer = AndroidTextMeasurer
    )
    return plan.slides.mapNotNull { slide ->
        renderStoryCard(context, book, StoryCardKind.Finished, progress, plan to slide)
    }
}

/**
 * Builds the pagination plan against the *real* body box of the chosen tier.
 *
 * [storyLayout] owns the geometry and [planShareCards] owns the text; neither can invent a line
 * count the other disagrees with. The Compose preview and the live fit labels call this same
 * helper, which is why what the reader sees is the exact set of lines the exported PNG draws.
 *
 * Each tier is judged against its own card. The card's header height depends on the wrapped
 * title and author, so those strings and the [measurer] are part of the geometry: a long title
 * can push the body box down and make a tier that looked fine with a short title overflow.
 *
 * v1.4.0 measures every candidate wrap with [measurer] (the real Paint in the app) and subtracts
 * [shareSafetyMargin] from the column, so a line accepted here cannot overhang the card's right
 * edge when drawn. Reviews are italic serif; quotes are upright.
 */
internal fun planForBody(
    kind: StoryCardKind,
    text: String,
    rated: Boolean = false,
    chapter: Boolean = false,
    title: String = "Untitled",
    author: String = "Unknown author",
    measurer: TextWidthMeasurer = MetricTextMeasurer
): ShareCardPlan {
    val body = normalizeShareBody(text)
    val italic = kind == StoryCardKind.Finished
    val box = shareBodyBox(kind, rated, chapter, title, author, measurer)
    val tier = ShareSlideTier.entries.firstOrNull { candidate ->
        val typography = shareTypography(candidate)
        val width = box.width - shareSafetyMargin(typography.textSize, italic)
        shareBlocksHeight(wrapShareBody(body, typography, width, measurer, italic = italic), typography) <= box.height
    } ?: ShareSlideTier.Long
    val typography = shareTypography(tier)
    val width = box.width - shareSafetyMargin(typography.textSize, italic)
    return planShareCards(
        rawText = text,
        bodyWidth = width,
        bodyHeight = box.height,
        measurer = measurer,
        tier = tier,
        italic = italic
    )
}

/**
 * The layout for one card, built from the book, the progress and the slide being drawn.
 *
 * The exporter and the preview both route through this single function so neither can build a
 * card whose height disagrees with the text it holds. When [plan] and [slide] are present the
 * card hugs their measured height; otherwise it reports the tallest box available. A finished
 * card with no review has no body at all, which is what collapses the divider, the MY REVIEW
 * label and the accent rail instead of leaving them floating over an empty section.
 */
internal fun storyLayoutFor(
    kind: StoryCardKind,
    book: Book,
    progress: ReadingProgress,
    plan: ShareCardPlan? = null,
    slide: ShareSlide? = null
): StoryLayout {
    val hasSlide = plan != null && slide != null
    val contentHeight = if (hasSlide) shareSlideContentHeight(slide!!, plan!!.typography) else null
    val title = book.title.ifBlank { "Untitled" }
    val author = book.author
    return when (kind) {
        StoryCardKind.Progress -> storyLayout(
            kind = kind,
            chapter = storyChapterTitle(book, progress) != null,
            title = title,
            author = author,
            measurer = AndroidTextMeasurer
        )
        StoryCardKind.Finished -> storyLayout(
            kind = kind,
            rated = finishedStoryRating(book) != null,
            paginated = plan?.isPaginated ?: false,
            contentHeight = contentHeight,
            hasBody = hasSlide,
            title = title,
            author = author,
            measurer = AndroidTextMeasurer
        )
        StoryCardKind.Quote -> storyLayout(
            kind = kind,
            chapter = storyChapterTitle(book, progress) != null,
            paginated = plan?.isPaginated ?: false,
            contentHeight = contentHeight,
            hasBody = hasSlide,
            title = title,
            author = author,
            measurer = AndroidTextMeasurer
        )
    }
}

/** Shared renderer for all three templates. One bitmap per card, recycled before the next. */
private fun renderStoryCard(
    context: Context,
    book: Book,
    kind: StoryCardKind,
    progress: ReadingProgress,
    planAndSlide: Pair<ShareCardPlan, ShareSlide>? = null
): File? = runCatching {
    val targetDir = File(context.cacheDir, "share").apply { mkdirs() }
    val plan = planAndSlide?.first
    val slide = planAndSlide?.second
    val suffix = if (slide != null && plan != null && plan.isPaginated) "-${slide.index}" else ""
    val file = File(targetDir, "gbook-${book.id}-${kind.name.lowercase()}$suffix.png")

    // The cover bitmap is owned by CoverImageLoader's bounded cache; never recycle it here.
    val cover = CoverImageLoader.load(book.coverPath, HERO_COVER_TARGET_PX)
    val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    try {
        drawStoryCanvas(context, Canvas(bitmap), book, kind, progress, plan, slide, cover)
        file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    } finally {
        // At most one 1080x1920 bitmap is live at a time, even for a long paginated review.
        bitmap.recycle()
    }
    file
}.getOrNull()

/**
 * Draws one complete story card onto [canvas].
 *
 * The exporter and the in-app preview both call this function with the same arguments, so the
 * preview is the exported 1080x1920 composition scaled down rather than a parallel implementation
 * that could drift. Everything is drawn from [storyLayoutFor], the single source of geometry.
 */
private fun drawStoryCanvas(
    context: Context,
    canvas: Canvas,
    book: Book,
    kind: StoryCardKind,
    progress: ReadingProgress,
    plan: ShareCardPlan?,
    slide: ShareSlide?,
    cover: Bitmap?
) {
    drawBackdrop(canvas, cover)
    // The layout is resolved before anything is drawn: the card height depends on the measured
    // text, and the lockup position depends on the card height.
    val layout = storyLayoutFor(kind, book, progress, plan, slide)
    drawBrandHeader(context, canvas, layout.brand)
    // Secondary safety belt only: every line is already wrapped to fit the inner box, so this
    // clip should never trim a glyph. It exists so a future geometry bug cannot paint text
    // outside the card shell.
    canvas.save()
    canvas.clipRect(layout.card.left, layout.card.top, layout.card.right, layout.card.bottom)
    when (kind) {
        StoryCardKind.Progress -> drawProgressPanel(canvas, cover, book, progress, layout)
        StoryCardKind.Finished -> drawReviewCard(canvas, cover, book, layout, plan, slide)
        StoryCardKind.Quote -> drawQuoteCard(canvas, book, cover, progress, layout, plan, slide)
    }
    canvas.restore()
}

/**
 * Renders the same composition as the exported PNG at a preview resolution.
 *
 * Returns a fresh bitmap the caller owns, or null if the device could not allocate it. The full
 * 1080x1920 frame is allocated, drawn and recycled inside this call, so only the scaled preview
 * survives.
 */
internal fun renderStoryPreviewBitmap(
    context: Context,
    book: Book,
    progress: ReadingProgress,
    plan: ShareCardPlan? = null,
    slide: ShareSlide? = null,
    scale: Float = 0.5f
): Bitmap? = runCatching {
    val kind = when {
        !bookIsComplete(book, progress) -> StoryCardKind.Progress
        else -> StoryCardKind.Finished
    }
    val cover = CoverImageLoader.load(book.coverPath, HERO_COVER_TARGET_PX)
    val full = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    try {
        drawStoryCanvas(context, Canvas(full), book, kind, progress, plan, slide, cover)
        val targetW = (WIDTH * scale).toInt().coerceAtLeast(1)
        val targetH = (HEIGHT * scale).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(full, targetW, targetH, true)
    } finally {
        full.recycle()
    }
}.getOrNull()

internal suspend fun shareProgress(context: Context, book: Book, review: String? = null) {
    // Bitmap drawing and PNG compression are heavy enough to drop frames if run on Main, and a
    // long paginated review renders several 1080x1920 cards. Render on the default pool, then
    // dispatch the chooser back on Main.
    val files = withContext(Dispatchers.Default) { renderReviewCards(context, book, review) }
    if (files.isEmpty()) return
    val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
    val shareText = if (review != null && review.isNotBlank()) {
        "\"${normalizeShareBody(review)}\" — My review of ${book.title} on G-Book"
    } else {
        "My reading progress on G-Book: ${book.title}"
    }
    val label = if (uris.size == 1) "G-Book reading progress" else "G-Book review"
    dispatchShare(context, uris, shareText, label, "Share to…")
}

/** One image goes to ACTION_SEND with the Instagram Story shortcut; several go out together. */
private fun dispatchShare(
    context: Context,
    uris: List<android.net.Uri>,
    text: String,
    label: String,
    chooserTitle: String
) {
    val base = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            clipData = ClipData.newUri(context.contentResolver, label, uris.first())
            putExtra(Intent.EXTRA_STREAM, uris.first())
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            clipData = ClipData.newUri(context.contentResolver, label, uris.first())
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
    }
    base.putExtra(Intent.EXTRA_TEXT, text)
    base.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    uris.forEach { grantShareTargets(context, it, base) }

    val instagramStory = uris.singleOrNull()?.let { instagramStoryIntent(context, it) }
    try {
        val chooser = Intent.createChooser(base, chooserTitle)
        if (instagramStory != null) {
            chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(instagramStory))
        }
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        runCatching { context.startActivity(base) }
    } catch (_: Exception) {
        // Keep the app usable if a social target rejects the intent.
    }
}

/** Renders a selected quote as one or more numbered story cards. */
internal fun renderQuoteCards(
    context: Context,
    book: Book,
    quote: String,
    paragraph: Int = book.currentParagraph,
    paragraphCount: Int = book.paragraphCount
): List<File> {
    val clean = normalizeShareBody(quote)
    if (clean.isBlank()) return emptyList()
    // The caller already holds the current book. Re-reading SharedPreferences here was a second
    // disk round-trip on the share path and could return an older snapshot than the one on screen.
    val progress = readingProgress(
        book = book,
        currentParagraph = paragraph,
        paragraphCount = paragraphCount,
        finished = book.finished
    )
    val plan = planForBody(
        kind = StoryCardKind.Quote,
        text = clean,
        chapter = storyChapterTitle(book, progress) != null,
        title = book.title,
        author = book.author,
        measurer = AndroidTextMeasurer
    )
    return plan.slides.mapNotNull { slide ->
        renderStoryCard(context, book, StoryCardKind.Quote, progress, plan to slide)
    }
}

/** Generates the quote cards and opens Android's native share picker with all of them. */
internal suspend fun shareQuote(
    context: Context,
    book: Book,
    quote: String,
    paragraph: Int,
    paragraphCount: Int
) {
    if (quote.isBlank()) return
    val files = withContext(Dispatchers.Default) {
        renderQuoteCards(context, book, quote, paragraph, paragraphCount)
    }
    if (files.isEmpty()) return
    val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
    dispatchShare(
        context = context,
        uris = uris,
        text = "“${normalizeShareBody(quote)}” — ${book.title}",
        label = "G-Book highlighted quote",
        chooserTitle = "Share quote…"
    )
}

// ---- background ------------------------------------------------------------------------

/**
 * The full-bleed scene. This is the only drawing that is allowed outside the safe zone: it is
 * what makes the card look like a story rather than a picture in a frame.
 */
private fun drawBackdrop(canvas: Canvas, cover: Bitmap?) {
    // Base wash: deep charcoal into violet-black. This is the colour the whole card system is
    // built on, so a book without a cover still looks deliberate rather than broken.
    canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, HEIGHT.toFloat(),
            intArrayOf(0xFF0D0B14.toInt(), 0xFF1A1226.toInt(), 0xFF0B0810.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
    })

    if (cover != null) {
        // The book's own art is the scene. It is visible enough to be recognisable, while the
        // scrim below and the solid card panel keep the reading text the focal point.
        val bgSrc = centerCropRect(cover.width, cover.height, WIDTH, HEIGHT)
        canvas.drawBitmap(
            cover,
            bgSrc,
            Rect(-80, -120, WIDTH + 80, HEIGHT / 2 + 260),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 132 }
        )
        canvas.drawBitmap(
            cover,
            bgSrc,
            Rect(-120, HEIGHT - 760, WIDTH + 120, HEIGHT + 140),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 104 }
        )
    }

    // Violet bloom behind the header ties the card to the app's accent.
    canvas.drawRect(0f, 0f, WIDTH.toFloat(), 900f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            WIDTH / 2f, 150f, 980f,
            intArrayOf(0x59CDB7FF, 0x1ACDB7FF, 0x00CDB7FF),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    })

    // Legibility scrim: darkens top and bottom so white text and the card edges stay crisp.
    canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, HEIGHT.toFloat(),
            intArrayOf(0x96000000.toInt(), 0x38000000, 0x70000000.toInt(), 0xD9000000.toInt()),
            floatArrayOf(0f, 0.30f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
    })
}

/**
 * Centred G-Book lockup: app icon plus wordmark.
 *
 * The lockup is placed from [brand], which [storyLayout] derives from the card height. A short
 * card centres the whole assembly lower in the story, so the wordmark can no longer be a fixed
 * baseline: it follows the card it belongs to, and every card computes that baseline the same way.
 */
private fun drawBrandHeader(context: Context, canvas: Canvas, brand: StoryBox) {
    val word = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ACCENT
        textSize = BrandWordmarkSize
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        setShadowLayer(14f, 0f, 4f, 0x80000000.toInt())
    }
    val wordWidth = word.measureText("-Book")
    val iconSize = BrandIconSize
    val startX = brandHeaderStartX(iconSize = iconSize, wordWidth = wordWidth, canvasWidth = WIDTH)
    val baseline = brandBaselineAt(brand.top)

    val logo = decodeResourceSampled(context, R.drawable.ic_logo, 240, 240)
    // Centre the icon on the wordmark's cap band. A bottom-aligned frame put its visual centre
    // above the dash and capital B, which read as a raised icon rather than one lockup.
    val icon = RectF(startX, brand.top, startX + iconSize, brand.top + iconSize)
    if (logo != null) {
        canvas.drawBitmap(
            logo,
            null,
            Rect(icon.left.toInt(), icon.top.toInt(), icon.right.toInt(), icon.bottom.toInt()),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        logo.recycle()
    }
    canvas.drawText("-Book", brandWordX(startX = startX, iconSize = iconSize), baseline, word)
}

// ---- cards ----------------------------------------------------------------------------

/** Draws the card shell: AMOLED fill, accent hairline, and nothing else. */
private fun drawCardShell(canvas: Canvas, box: StoryBox) {
    val rect = box.toRectF()
    canvas.drawRoundRect(rect, 56f, 56f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF20B0910.toInt()
    })
    canvas.drawRoundRect(rect, 56f, 56f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0x66CDB7FF
    })
}

/**
 * Hero cover: rounded, framed, and lifted off the card with a soft drop shadow.
 *
 * The shadow is drawn as an offset rounded rectangle rather than a blurred layer. A real blur on
 * a 1080px canvas costs a software layer for every share, and at this size the offset block reads
 * the same under the card's dark surface.
 */
private fun drawHeroCover(canvas: Canvas, cover: Bitmap?, box: StoryBox, radius: Float) {
    val rect = box.toRectF()
    canvas.drawRoundRect(
        RectF(rect.left, rect.top + 16f, rect.right, rect.bottom + 16f),
        radius, radius,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8C000000.toInt() }
    )
    if (cover != null) {
        drawRoundedBitmap(canvas, cover, rect, radius)
    } else {
        drawNoCover(canvas, rect, radius)
    }
    canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x59CDB7FF
    })
}

/**
 * The in-progress card: hero cover, then the reading showcase.
 *
 * Every rectangle comes from [StoryLayout], so the preview and the PNG are the same composition.
 */
private fun drawProgressPanel(
    canvas: Canvas,
    cover: Bitmap?,
    book: Book,
    progress: ReadingProgress,
    layout: StoryLayout
) {
    val chapterTitle = storyChapterTitle(book, progress)
    drawCardShell(canvas, layout.card)
    drawHeroCover(canvas, cover, layout.cover, layout.coverRadius)

    layout.percent?.let { box ->
        drawCenteredText(
            canvas = canvas,
            text = "${progress.percent}%",
            color = ACCENT,
            size = layout.percentSize,
            baselineY = box.bottom - 26f,
            style = Typeface.NORMAL,
            centerX = box.centerX
        )
    }
    layout.status?.let { box ->
        drawCenteredText(
            canvas = canvas,
            text = storyStatusLabel(false),
            color = 0xFFE9DCFF.toInt(),
            size = layout.statusSize,
            baselineY = box.bottom - 8f,
            style = Typeface.BOLD,
            centerX = box.centerX
        )
    }
    layout.bar?.let { box ->
        drawStoryProgressBar(canvas, box, progress.fraction, showBookmark = true)
    }
    layout.chapter?.let { box ->
        drawChapterTitle(canvas, chapterTitle.orEmpty(), box, layout.chapterSize)
    }
    drawStoryIdentity(canvas, layout)
}

/** The finished card: cover, header, divider, optional rating, identity and planned review. */
private fun drawReviewCard(
    canvas: Canvas,
    cover: Bitmap?,
    book: Book,
    layout: StoryLayout,
    plan: ShareCardPlan?,
    slide: ShareSlide?
) {
    // The rating must be decided before the layout is built. finishedStoryRating() is shared
    // with the preview and the exporter so the two cannot drift apart.
    val rating = finishedStoryRating(book)
    drawCardShell(canvas, layout.card)
    drawHeroCover(canvas, cover, layout.cover, layout.coverRadius)
    layout.badge?.let { drawStoryPill(canvas, it, layout.badgeText.orEmpty(), layout.badgeSize) }
    drawStoryIdentity(canvas, layout)
    layout.rating?.let { drawStoryRating(canvas, it, rating) }

    val body = layout.body
    if (slide != null && plan != null && body != null) {
        layout.page?.let { drawPageBadge(canvas, it, slide.badge, layout.pageSize) }
        drawStoryDivider(canvas, layout.dividerY)
        // These are the exact lines the planner measured against this same column: the body box
        // already starts at ShareBodyStartX, so the rail is accounted for and nothing is re-wrapped.
        drawPlannedLines(canvas, body, slide.blocks, plan.typography, italic = true)
        layout.reviewLabel?.let { drawReviewRailAndLabel(canvas, it, body.bottom) }
    }
}

/** Shared capsule for FINISHED / QUOTE. Width comes from the layout's wrap-content measurement. */
private fun drawStoryPill(canvas: Canvas, box: StoryBox, text: String, size: Float) {
    val rect = box.toRectF()
    val radius = rect.height() / 2f
    canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x2ECDB7FF
    })
    canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x80CDB7FF.toInt()
    })
    drawCenteredText(
        canvas = canvas,
        text = text,
        color = ACCENT,
        size = size,
        baselineY = box.centerY + size * 0.35f,
        style = Typeface.BOLD,
        centerX = box.centerX
    )
}

/** The 1.5px rule between the horizontal header and the body text. */
private fun drawStoryDivider(canvas: Canvas, y: Float) {
    if (y <= 0f) return
    canvas.drawLine(
        ShareInnerLeft, y, ShareInnerRight, y,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33CDB7FF
            strokeWidth = ShareDividerThickness
        }
    )
}

/** The 4px accent rail in the left gutter. */
private fun drawAccentRail(canvas: Canvas, top: Float, bottom: Float) {
    if (bottom <= top) return
    canvas.drawRoundRect(
        RectF(ShareInnerLeft, top, ShareInnerLeft + ShareRailWidth, bottom),
        ShareRailWidth / 2f, ShareRailWidth / 2f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
    )
}

/**
 * Accent rail from the top of the label down to the last line of the review, plus the caption.
 *
 * [textBottom] is the bottom of the measured text block. Because the card is sized from that same
 * measurement, the rail always ends exactly where the prose ends: it cannot stop after two lines,
 * and it cannot run into the card's bottom padding. The label sits flush at [ShareBodyStartX],
 * 14px above the first body line, so the eyebrow and the prose read as one block.
 */
private fun drawReviewRailAndLabel(canvas: Canvas, box: StoryBox, textBottom: Float) {
    drawAccentRail(canvas, box.top, textBottom)
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ACCENT
        textSize = 26f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    canvas.drawText(StoryCopy.ReviewLabel, ShareBodyStartX, box.bottom - 5f, labelPaint)
}

/** "1 / 2" badge on a paginated card, drawn in the quiet strip above the cover. */
private fun drawPageBadge(canvas: Canvas, box: StoryBox, text: String, size: Float) {
    val rect = box.toRectF()
    canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x2ECDB7FF
    })
    canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x80CDB7FF.toInt()
    })
    drawCenteredText(
        canvas = canvas,
        text = text,
        color = ACCENT,
        size = size,
        baselineY = box.centerY + size * 0.35f,
        style = Typeface.BOLD,
        centerX = box.centerX
    )
}

/**
 * Draws the lines produced by [planShareCards] verbatim.
 *
 * There is no Paint-only size search and no ellipsis here. The tier chose the size, the planner
 * chose the wraps and the slide boundaries, and this function only puts ink on the canvas. The
 * in-app preview renders this same canvas pipeline, which is what guarantees that the preview
 * and the exported PNG contain the same words on the same lines.
 *
 * v1.3.9 top-aligns the block instead of centring it: the card is now sized from this same
 * measurement, so the body box has no slack to distribute and the first line sits exactly
 * [ShareLabelBodyGap] under the label.
 */
private fun drawPlannedLines(
    canvas: Canvas,
    box: StoryBox,
    blocks: List<ShareTextBlock>,
    typography: ShareTypography,
    italic: Boolean = false,
    color: Int = 0xFFF8F0FF.toInt()
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = typography.textSize
        typeface = Typeface.create(Typeface.SERIF, if (italic) Typeface.ITALIC else Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    var y = box.top + typography.textSize
    blocks.forEachIndexed { index, block ->
        if (index > 0 && block.gapBefore) y += typography.paragraphGap
        block.lines.forEach { line ->
            canvas.drawText(line, box.left, y, paint)
            y += typography.lineHeight
        }
    }
}

/**
 * Five crisp stars plus the score, left-aligned in the metadata column.
 *
 * Half stars are drawn by clipping a filled star to half its width, which keeps the outline and
 * the fill on exactly the same path. The row starts at the column's left edge, in line with the
 * pill, title and author above it.
 */
private fun drawStoryRating(canvas: Canvas, box: StoryBox, value: Float?) {
    val rating = snapRating(value) ?: return
    val starSize = 52f
    val gap = 12f
    val score = ratingCardScore(rating).orEmpty()
    val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = RatingStarGoldArgb
        textSize = 46f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    val scoreGap = 20f
    var x = box.left
    for (index in 0 until 5) {
        drawStoryStar(
            canvas = canvas,
            centerX = x + starSize / 2f,
            centerY = box.centerY,
            radius = starSize / 2f,
            fill = (rating - index).coerceIn(0f, 1f)
        )
        x += starSize + gap
    }
    scorePaint.textAlign = Paint.Align.LEFT
    canvas.drawText(score, x + scoreGap, box.centerY + 16f, scorePaint)
}

/** One outlined star with its left [fill] fraction painted in the accent colour. */
private fun drawStoryStar(canvas: Canvas, centerX: Float, centerY: Float, radius: Float, fill: Float) {
    val star = storyStarPath(centerX, centerY, radius)
    canvas.drawPath(star, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RatingStarEmptyArgb })
    if (fill > 0f) {
        canvas.save()
        canvas.clipPath(star)
        canvas.drawRect(
            centerX - radius, centerY - radius,
            centerX - radius + radius * 2f * fill, centerY + radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RatingStarGoldArgb }
        )
        canvas.restore()
    }
    canvas.drawPath(star, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = RatingStarGoldArgb
    })
}

/** Ten-point star, point up. Shared by every half-star on the finished card. */
private fun storyStarPath(centerX: Float, centerY: Float, radius: Float): Path = Path().apply {
    val inner = radius * 0.45f
    for (index in 0 until 10) {
        val angle = (-Math.PI / 2.0 + index * Math.PI / 5.0).toFloat()
        val r = if (index % 2 == 0) radius else inner
        val x = centerX + cos(angle) * r
        val y = centerY + sin(angle) * r
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * The quote card. It reads the same [ShareCardPlan] as the review card, so the two templates
 * step down in size and paginate at exactly the same boundaries. The header is the same
 * horizontal editorial block with a QUOTE pill; the body gets the same accent rail and divider.
 */
private fun drawQuoteCard(
    canvas: Canvas,
    book: Book,
    cover: Bitmap?,
    progress: ReadingProgress,
    layout: StoryLayout,
    plan: ShareCardPlan?,
    slide: ShareSlide?
) {
    val chapterTitle = storyChapterTitle(book, progress)
    drawCardShell(canvas, layout.card)
    drawHeroCover(canvas, cover, layout.cover, layout.coverRadius)
    layout.badge?.let { drawStoryPill(canvas, it, layout.badgeText.orEmpty(), layout.badgeSize) }
    drawStoryIdentity(canvas, layout)
    layout.chapter?.let { box ->
        drawChapterTitle(canvas, chapterTitle.orEmpty(), box, layout.chapterSize)
    }

    val bodyBox = layout.body
    if (bodyBox != null && slide != null && plan != null) {
        layout.page?.let { drawPageBadge(canvas, it, slide.badge, layout.pageSize) }
        drawStoryDivider(canvas, quoteDividerY(layout))
        drawPlannedLines(canvas, bodyBox, slide.blocks, plan.typography)
        // The quote card has no MY REVIEW eyebrow, so its rail spans the quote lines themselves.
        drawAccentRail(canvas, bodyBox.top, bodyBox.bottom)
    }
}

/**
 * Book title and author, drawn verbatim from the lines [storyLayout] already wrapped.
 *
 * The review and quote cards left-align their metadata column beside the cover. The progress
 * card keeps its own centred showcase, so its lines are centred and vertically centred in the
 * fixed identity boxes. Nothing is re-wrapped or re-fitted here: the height the card was sized
 * from is the height these lines occupy.
 */
private fun drawStoryIdentity(canvas: Canvas, layout: StoryLayout) {
    val centered = layout.kind == StoryCardKind.Progress
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = layout.titleSize
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textAlign = if (centered) Paint.Align.CENTER else Paint.Align.LEFT
    }
    val authorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCCDB7FF.toInt()
        textSize = layout.authorSize
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        textAlign = if (centered) Paint.Align.CENTER else Paint.Align.LEFT
    }
    drawIdentityLines(
        canvas = canvas,
        lines = layout.titleLines,
        paint = titlePaint,
        box = layout.title,
        size = layout.titleSize,
        lineHeight = layout.titleLineHeight,
        centered = centered
    )
    drawIdentityLines(
        canvas = canvas,
        lines = layout.authorLines,
        paint = authorPaint,
        box = layout.author,
        size = layout.authorSize,
        lineHeight = layout.authorLineHeight,
        centered = centered
    )
}

private fun drawIdentityLines(
    canvas: Canvas,
    lines: List<String>,
    paint: Paint,
    box: StoryBox,
    size: Float,
    lineHeight: Float,
    centered: Boolean
) {
    if (lines.isEmpty()) return
    val blockHeight = lines.size * lineHeight
    val top = if (centered) box.top + (box.height - blockHeight) / 2f else box.top
    val x = if (centered) box.centerX else box.left
    var baseline = top + size
    lines.forEach { line ->
        canvas.drawText(line, x, baseline, paint)
        baseline += lineHeight
    }
}

// ---- chapter fitting ------------------------------------------------------------------

/** A wrapped block plus the type size and line height it was measured at. */
private data class FittedParagraph(
    val lines: List<String>,
    val size: Float,
    val lineHeight: Float
) {
    val blockHeight: Float get() = lines.size * lineHeight
}

/**
 * Draws an authored chapter title inside [box] without ever cutting it.
 *
 * A chapter title must never be truncated: this keeps wrapping and steps the type down until
 * every line fits, so the last line is never replaced by an ellipsis. The floor is deliberately
 * low because a publisher can name a chapter anything.
 */
private fun drawChapterTitle(canvas: Canvas, text: String, box: StoryBox, maxSize: Float) {
    val clean = normaliseStoryText(text)
    if (clean.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDDF8F0FF.toInt()
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    val fitted = fitChapterParagraph(
        text = clean,
        paint = paint,
        maxWidth = box.width,
        maxHeight = box.height,
        maxSize = maxSize
    )
    var baseline = box.top + (box.height - fitted.blockHeight) / 2f + fitted.size
    fitted.lines.forEach { line ->
        canvas.drawText(line, box.centerX, baseline, paint)
        baseline += fitted.lineHeight
    }
}

/** Wraps a chapter title and shrinks it until every line fits. Never ellipsizes. */
private fun fitChapterParagraph(
    text: String,
    paint: Paint,
    maxWidth: Float,
    maxHeight: Float,
    maxSize: Float
): FittedParagraph {
    var size = maxSize
    while (size > 10f) {
        paint.textSize = size
        val wrapped = wrapText(text, paint, maxWidth)
        if (wrapped.size * size * 1.36f <= maxHeight) {
            return FittedParagraph(wrapped, size, size * 1.36f)
        }
        size -= 1f
    }
    paint.textSize = 10f
    val wrapped = wrapText(text, paint, maxWidth)
    return FittedParagraph(wrapped, 10f, 10f * 1.36f)
}

/** Slim rounded progress bar with an optional bookmark tab at the far end. */
private fun drawStoryProgressBar(
    canvas: Canvas,
    box: StoryBox,
    fraction: Float,
    showBookmark: Boolean
) {
    val rect = box.toRectF()
    val radius = rect.height() / 2f
    canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF221A2E.toInt()
    })
    val barRight = if (showBookmark) rect.right - 26f else rect.right
    val fillRight = rect.left + (barRight - rect.left) * fraction.coerceIn(0f, 1f)
    if (fillRight > rect.left + 1f) {
        canvas.drawRoundRect(
            RectF(rect.left, rect.top, fillRight, rect.bottom),
            radius, radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left, rect.top, barRight, rect.bottom,
                    ACCENT, ACCENT_2, Shader.TileMode.CLAMP
                )
            }
        )
    }
    if (showBookmark) {
        val tab = Path().apply {
            moveTo(rect.right - 20f, rect.top + 6f)
            lineTo(rect.right - 2f, rect.top + 6f)
            lineTo(rect.right - 2f, rect.bottom - 4f)
            lineTo(rect.right - 11f, rect.bottom - 13f)
            lineTo(rect.right - 20f, rect.bottom - 4f)
            close()
        }
        canvas.drawPath(tab, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT })
    }
}

// ---- helpers --------------------------------------------------------------------------

private fun StoryBox.toRectF(): RectF = RectF(left, top, right, bottom)

/**
 * Collapses every run of whitespace to a single space and trims the ends.
 *
 * Shared story text arrives from three different places (a highlighted sentence, a typed review,
 * a publisher's chapter title) and all of them can carry newlines and double spaces. One
 * definition here keeps the measured line count and the drawn line count identical.
 */
private fun normaliseStoryText(raw: String): String = raw.replace(Regex("\\s+"), " ").trim()

private fun instagramStoryIntent(context: Context, uri: android.net.Uri): Intent? {
    val intent = Intent("com.instagram.share.ADD_TO_STORY").apply {
        setDataAndType(uri, "image/png")
        clipData = ClipData.newUri(context.contentResolver, "G-Book Instagram story", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        setPackage("com.instagram.android")
    }
    return if (intent.resolveActivity(context.packageManager) != null) {
        context.grantUriPermission("com.instagram.android", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent
    } else null
}

private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
    if (text.isBlank()) return listOf("")
    val lines = mutableListOf<String>()
    var current = ""
    text.split(' ').forEach { rawWord ->
        // A single "word" can still be wider than the column (a long URL, or a script that does
        // not separate words with spaces). Break those by character instead of letting them run
        // off the card.
        val pieces = if (paint.measureText(rawWord) > maxWidth) {
            breakWord(rawWord, paint, maxWidth)
        } else {
            listOf(rawWord)
        }
        pieces.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                current = candidate
            } else {
                lines += current
                current = word
            }
        }
    }
    if (current.isNotEmpty()) lines += current
    return lines
}

/** Splits a word that is wider than [maxWidth] into character-sized chunks. */
private fun breakWord(word: String, paint: Paint, maxWidth: Float): List<String> {
    val chunks = mutableListOf<String>()
    var current = StringBuilder()
    word.forEach { ch ->
        val candidate = current.toString() + ch
        if (current.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
            chunks += current.toString()
            current = StringBuilder().append(ch)
        } else {
            current.append(ch)
        }
    }
    if (current.isNotEmpty()) chunks += current.toString()
    return chunks
}

private fun grantShareTargets(context: Context, uri: android.net.Uri, intent: Intent) {
    context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).forEach { info ->
        context.grantUriPermission(info.activityInfo.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private fun decodeResourceSampled(context: Context, resId: Int, reqW: Int, reqH: Int): Bitmap? = runCatching {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeResource(context.resources, resId, opts)
    opts.inSampleSize = calcSample(opts.outWidth, opts.outHeight, reqW, reqH)
    opts.inJustDecodeBounds = false
    BitmapFactory.decodeResource(context.resources, resId, opts)
}.getOrNull()

private fun calcSample(w: Int, h: Int, rw: Int, rh: Int): Int {
    if (w <= 0 || h <= 0) return 1
    var sample = 1
    while (w / (sample * 2) >= rw && h / (sample * 2) >= rh) sample *= 2
    return sample
}

private fun centerCropRect(srcW: Int, srcH: Int, outW: Int, outH: Int): Rect {
    if (srcW <= 0 || srcH <= 0) return Rect(0, 0, srcW.coerceAtLeast(1), srcH.coerceAtLeast(1))
    val srcRatio = srcW.toFloat() / srcH
    val outRatio = outW.toFloat() / outH
    return if (srcRatio > outRatio) {
        val cropW = (srcH * outRatio).toInt().coerceAtLeast(1)
        val left = ((srcW - cropW) / 2).coerceAtLeast(0)
        Rect(left, 0, left + cropW, srcH)
    } else {
        val cropH = (srcW / outRatio).toInt().coerceAtLeast(1)
        val top = ((srcH - cropH) / 2).coerceAtLeast(0)
        Rect(0, top, srcW, top + cropH)
    }
}

private fun drawRoundedBitmap(canvas: Canvas, bitmap: Bitmap, dst: RectF, radius: Float) {
    canvas.save()
    val clip = Path().apply { addRoundRect(dst, radius, radius, Path.Direction.CW) }
    canvas.clipPath(clip)
    canvas.drawBitmap(
        bitmap,
        Rect(0, 0, bitmap.width, bitmap.height),
        Rect(dst.left.toInt(), dst.top.toInt(), dst.right.toInt(), dst.bottom.toInt()),
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    )
    canvas.restore()
}

private fun drawNoCover(canvas: Canvas, rect: RectF, radius: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            0xFF2A173D.toInt(), 0xFF0B0710.toInt(), Shader.TileMode.CLAMP
        )
    }
    canvas.drawRoundRect(rect, radius, radius, paint)
    drawCenteredText(canvas, "G", ACCENT, 118f, rect.centerY() + 38f, Typeface.BOLD, rect.centerX())
}

private fun drawCenteredText(
    canvas: Canvas,
    text: String,
    color: Int,
    size: Float,
    baselineY: Float,
    style: Int = Typeface.NORMAL,
    centerX: Float = WIDTH / 2f,
    typeface: Typeface = Typeface.DEFAULT
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        textAlign = Paint.Align.CENTER
        this.typeface = Typeface.create(typeface, style)
        setShadowLayer(6f, 0f, 2f, 0x66000000)
    }
    canvas.drawText(text, centerX, baselineY, paint)
}

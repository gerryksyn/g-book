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
import kotlin.math.ceil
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
 * behind a heavy scrim, and once as the hero artwork at 300 to 320px wide. 900px covers the hero
 * case crisply without decoding the original (often 1600x2400, about 15 MB) on the share path.
 */
private const val HERO_COVER_TARGET_PX = 900

internal fun renderShareImage(context: Context, book: Book, review: String? = null): File? = runCatching {
    val targetDir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(targetDir, "gbook-${book.id}.png")

    // The caller already holds the latest in-memory book. A fresh GBookStore read here used to
    // race with SharedPreferences.apply() and return an older snapshot (0%, not finished), so
    // every share surface now uses the same passed-in book and the same readingProgress().
    val source = book
    val progress = readingProgress(source)
    val finished = bookIsComplete(source, progress)

    val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cover = CoverImageLoader.load(source.coverPath, HERO_COVER_TARGET_PX)

    drawBackdrop(canvas, cover)
    drawBrandHeader(context, canvas)
    if (finished) {
        drawFinishedPanel(canvas, cover, source, review?.takeIf { it.isNotBlank() } ?: source.review)
    } else {
        drawProgressPanel(canvas, cover, source, progress)
    }

    file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    // The cover bitmap is owned by CoverImageLoader's bounded cache; never recycle it here.
    bitmap.recycle()
    file
}.getOrNull()

internal fun shareProgress(context: Context, book: Book, review: String? = null) {
    val png = renderShareImage(context, book, review) ?: return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", png)
    val shareText = if (review != null && review.isNotBlank()) {
        "\"${review.trim()}\" — My review of ${book.title} on G-Book"
    } else {
        "My reading progress on G-Book: ${book.title}"
    }
    val base = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        clipData = ClipData.newUri(context.contentResolver, "G-Book reading progress", uri)
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, shareText)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    grantShareTargets(context, uri, base)

    val instagramStory = instagramStoryIntent(context, uri)
    try {
        val chooser = Intent.createChooser(base, "Share to…")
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

/** Renders the currently visible highlighted sentence as a standalone story image. */
internal fun renderQuoteImage(
    context: Context,
    book: Book,
    quote: String,
    paragraph: Int = book.currentParagraph,
    paragraphCount: Int = book.paragraphCount
): File? = runCatching {
    val targetDir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(targetDir, "gbook-quote-${book.id}.png")
    // The caller already holds the current book. Re-reading SharedPreferences here was a second
    // disk round-trip on the share path and could return an older snapshot than the one on screen.
    val source = book
    val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cover = CoverImageLoader.load(source.coverPath, HERO_COVER_TARGET_PX)
    val progress = readingProgress(
        book = source,
        currentParagraph = paragraph,
        paragraphCount = paragraphCount,
        finished = source.finished
    )

    drawBackdrop(canvas, cover)
    drawBrandHeader(context, canvas)
    drawQuotePanel(canvas, source, cover, quote.trim(), progress)

    file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    // The cover bitmap is owned by CoverImageLoader's bounded cache; never recycle it here.
    bitmap.recycle()
    file
}.getOrNull()

/** Generates the quote card and immediately opens Android's native share picker. */
internal fun shareQuote(
    context: Context,
    book: Book,
    quote: String,
    paragraph: Int,
    paragraphCount: Int
) {
    if (quote.isBlank()) return
    val source = book
    val png = renderQuoteImage(context, source, quote, paragraph, paragraphCount) ?: return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", png)
    val base = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        clipData = ClipData.newUri(context.contentResolver, "G-Book highlighted quote", uri)
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "“${quote.trim()}” — ${source.title}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    grantShareTargets(context, uri, base)
    try {
        context.startActivity(Intent.createChooser(base, "Share quote…"))
    } catch (_: ActivityNotFoundException) {
        runCatching { context.startActivity(base) }
    } catch (_: Exception) {
        // Keep reading usable if a target rejects the generated image.
    }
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
 * Shared by all three cards, so a run of shares lines up. The lockup sits at [brandBaseline],
 * which places the icon top at 258.8 and keeps the whole lockup inside the Story safe zone.
 */
private fun drawBrandHeader(context: Context, canvas: Canvas) {
    val word = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ACCENT
        textSize = BrandWordmarkSize
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        setShadowLayer(14f, 0f, 4f, 0x80000000.toInt())
    }
    val wordWidth = word.measureText("-Book")
    val iconSize = BrandIconSize
    val startX = brandHeaderStartX(iconSize = iconSize, wordWidth = wordWidth, canvasWidth = WIDTH)

    val logo = decodeResourceSampled(context, R.drawable.ic_logo, 240, 240)
    // Centre the icon on the wordmark's cap band. A bottom-aligned frame put its visual centre
    // above the dash and capital B, which read as a raised icon rather than one lockup.
    val iconTop = brandIconTop(brandBaseline, iconSize)
    val icon = RectF(startX, iconTop, startX + iconSize, iconTop + iconSize)
    if (logo != null) {
        canvas.drawBitmap(
            logo,
            null,
            Rect(icon.left.toInt(), icon.top.toInt(), icon.right.toInt(), icon.bottom.toInt()),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        logo.recycle()
    }
    canvas.drawText("-Book", brandWordX(startX = startX, iconSize = iconSize), brandBaseline, word)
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
    progress: ReadingProgress
) {
    val chapterTitle = storyChapterTitle(book, progress)
    val layout = storyLayout(StoryCardKind.Progress, chapter = chapterTitle != null)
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
    drawStoryIdentity(canvas, book, layout)
}

/** The finished card: hero cover, completion badge, optional rating, identity and review. */
private fun drawFinishedPanel(
    canvas: Canvas,
    cover: Bitmap?,
    book: Book,
    review: String?
) {
    // The rating must be decided before the layout is built. Passing the default `rated = false`
    // here is exactly what made v1.1.9 export a gap with no stars even though the preview showed
    // them. finishedStoryRating() is shared with the preview so the two cannot drift apart.
    val rating = finishedStoryRating(book)
    val layout = storyLayout(StoryCardKind.Finished, rated = rating != null)
    drawCardShell(canvas, layout.card)
    drawHeroCover(canvas, cover, layout.cover, layout.coverRadius)

    layout.badge?.let { box ->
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
            text = StoryCopy.FinishedBadge,
            color = ACCENT,
            size = 28f,
            baselineY = box.centerY + 10f,
            style = Typeface.BOLD,
            centerX = box.centerX
        )
    }
    // "Finished reading" used to sit here directly under the FINISHED pill. It was pure
    // repetition: the badge already says it. The space now belongs to the rating when there is
    // one, and collapses to clean empty space when there is not.
    layout.rating?.let { box -> drawStoryRating(canvas, box, rating) }
    drawStoryIdentity(canvas, book, layout)

    // The review block is drawn whenever the reader wrote one, independently of the finished
    // flag: a book sitting in the Finished category without the flag used to lose it silently.
    val reviewBody = normaliseStoryText(review.orEmpty())
    val reviewBox = layout.body
    val labelBox = layout.reviewLabel
    if (reviewBody.isNotEmpty() && reviewBox != null && labelBox != null) {
        // Accent rail marking the review block, sized to the label rather than to the text, so it
        // cannot run past the bottom of the card when the review is short.
        canvas.drawRoundRect(
            RectF(labelBox.left, labelBox.top + 4f, labelBox.left + 6f, labelBox.bottom + 26f),
            3f, 3f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
        )
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(StoryCopy.ReviewLabel, labelBox.left + 30f, labelBox.bottom - 8f, labelPaint)

        drawFittedParagraph(
            canvas = canvas,
            text = reviewBody,
            paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF3EDF7.toInt()
                typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                textAlign = Paint.Align.LEFT
            },
            box = StoryBox(reviewBox.left + 30f, reviewBox.top, reviewBox.right, reviewBox.bottom),
            maxSize = reviewLayout(reviewWordCount(review), availableHeight = reviewBox.height).textSize,
            minSize = 22f,
            maxLines = 16,
            align = Paint.Align.LEFT,
            centerVertically = false
        )
    }
}

/**
 * Five crisp stars plus the score, centred in the band under the badge.
 *
 * Half stars are drawn by clipping a filled star to half its width, which keeps the outline and
 * the fill on exactly the same path. The whole row is built around the layout box, so it cannot
 * reach into the identity block below or the safe-zone chrome above.
 */
private fun drawStoryRating(canvas: Canvas, box: StoryBox, value: Float?) {
    val rating = snapRating(value) ?: return
    val starSize = 46f
    val gap = 12f
    val score = ratingCardScore(rating).orEmpty()
    val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = RatingStarGoldArgb
        textSize = 42f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    val scoreWidth = scorePaint.measureText(score)
    val starsWidth = starSize * 5f + gap * 4f
    val scoreGap = 20f
    var x = box.centerX - (starsWidth + scoreGap + scoreWidth) / 2f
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
    canvas.drawText(score, x + scoreGap, box.centerY + 14f, scorePaint)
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
 * The quote card.
 *
 * The quote is *fitted*, not assumed: the type size is searched downward from the display size
 * until the wrapped block genuinely fits the space between the header rule and the attribution,
 * and only if even the smallest readable size cannot fit does it get ellipsized. The card itself
 * is a fixed frame that fills the safe zone, so the quote is centred in whatever room is left
 * rather than the card growing and shrinking around it.
 */
private fun drawQuotePanel(
    canvas: Canvas,
    book: Book,
    cover: Bitmap?,
    quote: String,
    progress: ReadingProgress
) {
    val chapterTitle = storyChapterTitle(book, progress)
    val layout = storyLayout(StoryCardKind.Quote, chapter = chapterTitle != null)
    val cleanQuote = normaliseStoryText(quote)
    drawCardShell(canvas, layout.card)
    drawHeroCover(canvas, cover, layout.cover, layout.coverRadius)

    val finished = bookIsComplete(book, progress)
    layout.percent?.let { box ->
        drawCenteredText(
            canvas = canvas,
            text = if (finished) "100%" else "${progress.percent}%",
            color = ACCENT,
            size = layout.percentSize,
            baselineY = box.bottom - 18f,
            style = Typeface.NORMAL,
            centerX = box.centerX
        )
    }
    layout.status?.let { box ->
        drawCenteredText(
            canvas = canvas,
            text = storyStatusLabel(finished),
            color = 0xFFE9DCFF.toInt(),
            size = layout.statusSize,
            baselineY = box.bottom - 6f,
            style = Typeface.BOLD,
            centerX = box.centerX
        )
    }
    layout.bar?.let { box ->
        drawStoryProgressBar(
            canvas = canvas,
            box = box,
            fraction = if (finished) 1f else progress.fraction,
            showBookmark = !finished
        )
    }
    layout.chapter?.let { box ->
        drawChapterTitle(canvas, chapterTitle.orEmpty(), box, layout.chapterSize)
    }

    val dividerY = quoteDividerY(layout)
    canvas.drawLine(
        layout.card.left + 42f, dividerY, layout.card.right - 42f, dividerY,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33CDB7FF; strokeWidth = 2f }
    )

    // Decorative opening mark, tucked into the card margin so it never touches the text.
    val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF8F0FF.toInt()
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
        setShadowLayer(6f, 0f, 2f, 0x88000000.toInt())
    }
    val bodyBox = layout.body
    if (bodyBox != null) {
        val fitted = fitParagraph(
            text = cleanQuote,
            paint = quotePaint,
            maxWidth = bodyBox.width,
            maxHeight = bodyBox.height,
            maxSize = 64f,
            minSize = 30f,
            maxLines = 12
        )
        var y = bodyBox.top + (bodyBox.height - fitted.blockHeight) / 2f + fitted.lineHeight * 0.76f
        canvas.drawText(
            "\u201C",
            bodyBox.left - 34f,
            y - fitted.lineHeight * 0.42f,
            Paint(quotePaint).apply {
                color = ACCENT
                textSize = fitted.size * 1.25f
            }
        )
        fitted.lines.forEach { line ->
            canvas.drawText(line, bodyBox.left, y, quotePaint)
            y += fitted.lineHeight
        }
    }

    drawStoryIdentity(canvas, book, layout)
}

/**
 * Book title and author, wrapped inside their layout boxes.
 *
 * All three cards draw the identity block through this one function, so a long title wraps to a
 * second line and shrinks to fit its box instead of running past the card edge or being cut. The
 * quote card's footer attribution is the same block, one type size down.
 */
private fun drawStoryIdentity(canvas: Canvas, book: Book, layout: StoryLayout) {
    drawFittedParagraph(
        canvas = canvas,
        text = book.title.ifBlank { "Untitled" },
        paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        },
        box = layout.title,
        maxSize = layout.titleSize,
        minSize = 22f,
        maxLines = 2,
        align = Paint.Align.CENTER,
        centerVertically = true
    )
    drawFittedParagraph(
        canvas = canvas,
        text = book.author.ifBlank { "Unknown author" },
        paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCCDB7FF.toInt()
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        },
        box = layout.author,
        maxSize = layout.authorSize,
        minSize = 18f,
        maxLines = 2,
        align = Paint.Align.CENTER,
        centerVertically = true
    )
}

// ---- text fitting ---------------------------------------------------------------------

/** A wrapped block plus the type size and line height it was measured at. */
private data class FittedParagraph(
    val lines: List<String>,
    val size: Float,
    val lineHeight: Float
) {
    val blockHeight: Float get() = lines.size * lineHeight
}

/**
 * Wraps [text] to [maxWidth] and steps the type size down until the block fits [maxHeight].
 *
 * Returns the wrapped lines and the size they were measured at; the caller draws with the same
 * [Paint] it passed in, which still carries that size. If even [minSize] does not fit, the block
 * is capped at the lines that do fit and the last one is ellipsized, so text always ends inside
 * the box instead of running past it.
 */
private fun fitParagraph(
    text: String,
    paint: Paint,
    maxWidth: Float,
    maxHeight: Float,
    maxSize: Float,
    minSize: Float,
    maxLines: Int,
    lineFactor: Float = 1.36f
): FittedParagraph {
    var size = maxSize
    while (size >= minSize) {
        paint.textSize = size
        val wrapped = wrapText(text, paint, maxWidth)
        if (wrapped.size <= maxLines && wrapped.size * size * lineFactor <= maxHeight) {
            return FittedParagraph(wrapped, size, size * lineFactor)
        }
        size -= 2f
    }
    paint.textSize = minSize
    val wrapped = wrapText(text, paint, maxWidth)
    val fitting = (maxHeight / (minSize * lineFactor)).toInt().coerceAtLeast(1)
    val keep = minOf(maxLines, fitting, wrapped.size)
    val lines = if (wrapped.size <= keep) {
        wrapped
    } else {
        val kept = wrapped.take(keep).toMutableList()
        kept[kept.lastIndex] = ellipsizeForPaint(kept.last() + "…", paint, maxWidth)
        kept
    }
    return FittedParagraph(lines, minSize, minSize * lineFactor)
}

/**
 * Draws an authored chapter title inside [box] without ever cutting it.
 *
 * [drawFittedParagraph] ellipsizes when even its minimum size does not fit, which is acceptable
 * for a book title but not for a chapter title: the requirement is zero truncation. This keeps
 * wrapping and steps the type down until every line fits, so the last line is never replaced by
 * an ellipsis. The floor is deliberately low because a publisher can name a chapter anything.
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

/**
 * Draws [text] inside [box] at the largest size that fits, optionally centred vertically.
 *
 * Used for the review body, which is the other place where the source text has no length limit:
 * the reader can write a paragraph. It shrinks to fit before it is ever cut.
 */
private fun drawFittedParagraph(
    canvas: Canvas,
    text: String,
    paint: Paint,
    box: StoryBox,
    maxSize: Float,
    minSize: Float,
    maxLines: Int,
    align: Paint.Align,
    centerVertically: Boolean
) {
    val clean = normaliseStoryText(text).ifEmpty { " " }
    val fitted = fitParagraph(
        text = clean,
        paint = paint,
        maxWidth = box.width,
        maxHeight = box.height,
        maxSize = maxSize,
        minSize = minSize,
        maxLines = maxLines
    )
    paint.textAlign = align
    val x = when (align) {
        Paint.Align.CENTER -> box.centerX
        Paint.Align.RIGHT -> box.right
        else -> box.left
    }
    val top = if (centerVertically) {
        box.top + (box.height - fitted.blockHeight) / 2f
    } else {
        box.top
    }
    var baseline = top + fitted.size
    fitted.lines.forEach { line ->
        canvas.drawText(line, x, baseline, paint)
        baseline += fitted.lineHeight
    }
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

// ---- review sizing --------------------------------------------------------------------

/** How much room a review gets before the card reaches its safe bottom. */
internal val ReviewAvailableHeight: Float = storyLayout(StoryCardKind.Finished).body?.height ?: 0f

/** Classification used to pick a review's starting type size and spacing. */
internal enum class ReviewLength { Short, Medium, Long }

/**
 * The starting type size for a review, shared by the canvas renderer and the Compose preview.
 *
 * Only the type decisions live here. The space around the review, including the gap under its
 * label, belongs to [StoryLayout]: it is fixed geometry, not something the text can negotiate.
 */
internal data class ReviewLayout(
    val length: ReviewLength,
    val textSize: Float,
    val lineHeight: Float,
    val maxLines: Int,
    val estimatedLines: Int
)

/**
 * Chooses a review size from its word count and the height the card can spare.
 *
 * Short reviews stay large and compact, medium ones step down, and long ones start small enough
 * to keep the whole paragraph inside the card. The renderer still measures the real wrapped text
 * afterwards, so this is a starting plan rather than a substitute for font metrics.
 */
internal fun reviewLayout(
    wordCount: Int,
    availableHeight: Float = ReviewAvailableHeight,
    columnWidth: Float = 840f
): ReviewLayout {
    val count = wordCount.coerceAtLeast(0)
    val length = when {
        count <= 18 -> ReviewLength.Short
        count <= 70 -> ReviewLength.Medium
        else -> ReviewLength.Long
    }
    var size = when (length) {
        ReviewLength.Short -> 44f
        ReviewLength.Medium -> 36f
        ReviewLength.Long -> 26f
    }
    val lineFactor = 1.36f
    fun linesAt(textSize: Float): Int {
        val charsPerLine = maxOf(6f, columnWidth / (textSize * 0.52f))
        return maxOf(1, ceil(count / charsPerLine).toInt())
    }
    var lines = linesAt(size)
    while (size > 24f && (lines * size * lineFactor > availableHeight.coerceAtLeast(1f) || lines > 16)) {
        size -= 2f
        lines = linesAt(size)
    }
    val fitting = maxOf(1, (availableHeight / (size * lineFactor)).toInt())
    return ReviewLayout(
        length = length,
        textSize = size,
        lineHeight = size * lineFactor,
        maxLines = 16,
        estimatedLines = minOf(lines, fitting)
    )
}

/** Word count of a review after the same whitespace normalisation the renderer uses. */
internal fun reviewWordCount(review: String?): Int {
    val clean = normaliseStoryText(review.orEmpty())
    if (clean.isEmpty()) return 0
    return clean.split(' ').count { it.isNotEmpty() }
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

private fun ellipsizeForPaint(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    val ellipsis = "…"
    var end = text.length
    while (end > 1 && paint.measureText(text.substring(0, end).trimEnd() + ellipsis) > maxWidth) end--
    return text.substring(0, end).trimEnd() + ellipsis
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

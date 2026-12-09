package id.gerry.gbook.ui.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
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
import id.gerry.gbook.shareFinished
import java.io.File
import kotlin.math.ceil
import kotlin.math.min
import kotlin.random.Random

/**
 * Story-format sharing: renders a polished 1080x1920 social image inspired by Luke's concept.
 * The book cover drives the whole scene: a soft full-bleed echo background, a large G-Book
 * header, and a black rounded progress card with the cover on the left and reading stats on the
 * right. The primary book art stays unobstructed while progress/chapter data remains clear.
 *
 * The in-app preview ([ShareCard.kt]) mirrors this arrangement.
 */
private const val ACCENT = 0xFFCDB7FF.toInt()
private const val ACCENT_2 = 0xFFE7B8FF.toInt()
private const val WIDTH = 1080
private const val HEIGHT = 1920

/** Shared story geometry for the quote, progress and finished cards. */
internal const val ShareCanvasWidth = 1080
internal const val ShareCanvasHeight = 1920

/** Side margin of every story card. Wider cards, still clear of the story UI's edges. */
internal const val ShareCardMargin = 48f

/** Bottom edge no card may cross, leaving a 64px safe margin on the 1920px canvas. */
internal const val ShareCardBottomLimit = 1856f

/** Where the progress/finished card and the quote card start. */
internal const val ShareProgressCardTop = 320f
internal const val ShareQuoteCardTop = 264f

/** Inner padding and cover size, shared by the canvas renderer and the Compose preview. */
internal const val ShareCardPad = 64f
internal const val ShareCoverWidth = 320f
internal const val ShareCoverHeight = 464f
internal const val ShareTitleSize = 52f
internal const val SharePercentSize = 128f

/** Quote card geometry. The card starts higher and can use almost the whole safe height. */
internal const val ShareQuoteHeaderHeight = 520f
internal const val ShareQuoteMinCardBottom = 1420f
internal const val ShareQuoteMaxSize = 66f
internal const val ShareQuoteMinSize = 32f

/** How a story card occupies the 9:16 canvas. All three kinds use the same side margins. */
internal enum class StoryCardKind { Quote, Progress, Finished }

/** One measured card boundary, shared by the renderer and the preview. */
internal data class StoryCardFrame(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottomLimit: Float,
    val width: Float
)

/** Card frame for [kind]. Finished and progress share a renderer, quote has its own top inset. */
internal fun storyCardFrame(kind: StoryCardKind): StoryCardFrame {
    val left = ShareCardMargin
    val right = ShareCanvasWidth - ShareCardMargin
    return StoryCardFrame(
        left = left,
        right = right,
        top = if (kind == StoryCardKind.Quote) ShareQuoteCardTop else ShareProgressCardTop,
        bottomLimit = ShareCardBottomLimit,
        width = right - left
    )
}

internal fun renderShareImage(context: Context, book: Book, review: String? = null): File? = runCatching {
    val targetDir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(targetDir, "gbook-${book.id}.png")

    // The caller already holds the latest in-memory book. A fresh GBookStore read here used to
    // race with SharedPreferences.apply() and return an older snapshot (0%, not finished), so
    // every share surface now uses the same passed-in book and the same readingProgress().
    val source = book
    val progress = readingProgress(source)
    val finished = shareFinished(source, progress)

    val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cover = CoverImageLoader.load(source.coverPath, 900)

    drawBackdrop(canvas, cover)
    drawBrandHeader(context, canvas)
    drawProgressPanel(canvas, cover, source, progress, finished, review)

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
    val cover = CoverImageLoader.load(source.coverPath, 900)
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

// ---- drawing ---------------------------------------------------------------------------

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
        // scrim below and the solid card panels keep the reading text the focal point.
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

/** How much room a review gets before the card reaches its safe bottom. */
internal const val ReviewAvailableHeight = 620f

/** Classification used to pick a review's starting type size and spacing. */
internal enum class ReviewLength { Short, Medium, Long }

/** Pure review block layout, shared by the canvas renderer and the Compose preview. */
internal data class ReviewLayout(
    val length: ReviewLength,
    val textSize: Float,
    val lineHeight: Float,
    val maxLines: Int,
    val labelGap: Float,
    val labelToBody: Float,
    val floor: Float,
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
        ReviewLength.Short -> 46f
        ReviewLength.Medium -> 38f
        ReviewLength.Long -> 24f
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
        labelGap = when (length) {
            ReviewLength.Short -> 44f
            ReviewLength.Medium -> 50f
            ReviewLength.Long -> 56f
        },
        labelToBody = when (length) {
            ReviewLength.Short -> 32f
            ReviewLength.Medium -> 36f
            ReviewLength.Long -> 40f
        },
        floor = 12f,
        estimatedLines = minOf(lines, fitting)
    )
}

/** Word count of a review after the same whitespace normalisation the renderer uses. */
internal fun reviewWordCount(review: String?): Int {
    val trimmed = review.orEmpty().trim()
    if (trimmed.isEmpty()) return 0
    return trimmed.split(Regex("\\s+")).count { it.isNotEmpty() }
}

/**
 * Space between the logo tile and the wordmark, in canvas pixels.
 *
 * Zero, matching HouseBrandRow in MainActivity. The tile already draws the "G" and the wordmark
 * starts at the hyphen, whose own left side bearing supplies the small optical space. Any extra
 * gap made the logo and wordmark read as two separate elements.
 */
internal const val brandLockupGap = 0f

/** Baseline every share card draws the lockup on, so all three formats line up. */
internal const val brandBaseline = 268f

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
    baseline: Float,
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
 * Centred G-Book lockup: app icon plus wordmark, sitting above the card.
 *
 * Shared by renderShareImage (in-progress and finished cards) and renderQuoteImage, so the quote
 * card cannot drift away from the other two.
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
    val baseline = brandBaseline

    val logo = decodeResourceSampled(context, R.drawable.ic_logo, 240, 240)
    // Centre the icon on the wordmark's cap band. The old bottom-aligned frame put its visual
    // centre above the dash and capital B, which read as a raised icon rather than one lockup.
    val iconTop = brandIconTop(baseline, iconSize)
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
    canvas.drawText("-Book", brandWordX(startX = startX, iconSize = iconSize), baseline, word)
}

/**
 * The main story card.
 *
 * The layout is *measured before it is drawn*: the title, author and review are wrapped first,
 * their heights summed, and only then is the card rectangle sized and painted. That is what
 * makes it impossible for the review to be clipped by, or overlap, the book identity block —
 * the failure the old fixed-height card had.
 *
 * The review is drawn whenever one exists, independently of whether the book is flagged
 * finished. Previously the review block was nested inside the "finished" branch, so any book
 * sitting in the Finished category without the finished flag silently lost the text the user
 * had just typed.
 */
private fun drawProgressPanel(
    canvas: Canvas,
    cover: Bitmap?,
    book: Book,
    progress: ReadingProgress,
    finished: Boolean,
    review: String? = null
) {
    val frame = storyCardFrame(if (finished) StoryCardKind.Finished else StoryCardKind.Progress)
    val pad = ShareCardPad
    val cardLeft = frame.left
    val cardRight = frame.right
    val cardTop = frame.top
    val contentLeft = cardLeft + pad
    val contentRight = cardRight - pad
    val contentWidth = contentRight - contentLeft

    val coverWidth = ShareCoverWidth
    val coverHeight = ShareCoverHeight
    val coverRect = RectF(contentLeft, cardTop + pad, contentLeft + coverWidth, cardTop + pad + coverHeight)
    val metaLeft = coverRect.right + 46f
    val metaRight = contentRight

    // ---- measure: title ----------------------------------------------------------
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 52f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    val titleLines = layoutLines(book.title.ifBlank { "Untitled" }, titlePaint, contentWidth, 2)
    val titleLineHeight = titlePaint.textSize * 1.24f

    val authorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCCDB7FF.toInt()
        textSize = 34f
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    }

    // ---- vertical rhythm (declared before measuring: the review's height budget depends on it)
    val dividerGap = 46f
    val titleGap = 64f
    val authorGap = 44f

    // ---- measure: review ---------------------------------------------------------
    // Word count picks the starting size and spacing; real font metrics decide the final wrap.
    // A short note stays bold, a long one shrinks and the card grows instead of clipping it.
    val hasReview = !review.isNullOrBlank()
    val reviewBody = review.orEmpty().replace(Regex("\\s+"), " ").trim()
    val reviewPlan = reviewLayout(reviewWordCount(review))
    val reviewLabelGap = reviewPlan.labelGap
    val reviewLabelToBody = reviewPlan.labelToBody
    val reviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF3EDF7.toInt()
        typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
    }
    val reviewColumnWidth = contentWidth - 34f
    val reviewBlockFloor = reviewPlan.floor
    // The block starts below title + author; everything from there to the safe-area limit is
    // available. `wrapText` is measured with the same paint used to draw.
    val reviewTopOffset = coverHeight + dividerGap + titleGap +
        titleLines.size * titleLineHeight + authorGap +
        reviewLabelGap + reviewLabelToBody
    val maxReviewHeight = (ShareCardBottomLimit - (cardTop + pad + reviewTopOffset + reviewBlockFloor))
        .coerceAtLeast(0f)

    val maxReviewSize = reviewPlan.textSize
    val minReviewSize = 24f
    val reviewLineFactor = 1.36f
    val maxReviewLines = reviewPlan.maxLines

    var reviewSize = maxReviewSize
    var reviewLines: List<String> = emptyList()
    if (hasReview) {
        while (reviewSize >= minReviewSize) {
            reviewPaint.textSize = reviewSize
            val wrapped = wrapText(reviewBody, reviewPaint, reviewColumnWidth)
            if (wrapped.size <= maxReviewLines &&
                wrapped.size * reviewSize * reviewLineFactor <= maxReviewHeight
            ) {
                reviewLines = wrapped
                break
            }
            reviewSize -= 2f
        }
        if (reviewLines.isEmpty()) {
            // Still too long at the smallest readable size: hold that size and ellipsize, so the
            // text always ends inside the card instead of running past it.
            reviewSize = minReviewSize
            reviewPaint.textSize = reviewSize
            val wrapped = wrapText(reviewBody, reviewPaint, reviewColumnWidth)
            val fitting = (maxReviewHeight / (reviewSize * reviewLineFactor)).toInt().coerceAtLeast(1)
            val keep = minOf(maxReviewLines, fitting, wrapped.size)
            reviewLines = if (wrapped.size <= keep) {
                wrapped
            } else {
                val kept = wrapped.take(keep).toMutableList()
                kept[kept.lastIndex] = ellipsizeForPaint(kept.last() + "…", reviewPaint, reviewColumnWidth)
                kept
            }
        }
    }
    val reviewLineHeight = reviewSize * reviewLineFactor

    val reviewBlockHeight = if (hasReview) {
        reviewLabelGap + reviewLines.size * reviewLineHeight + reviewBlockFloor
    } else 0f

    val contentHeight = coverHeight + dividerGap + titleGap +
        titleLines.size * titleLineHeight + authorGap + reviewBlockHeight
    // Never taller than the safe area allows, even if a pathological review slipped through the
    // sizing loop above.
    val cardBottom = (cardTop + pad + contentHeight + pad).coerceAtMost(ShareCardBottomLimit)
    val card = RectF(cardLeft, cardTop, cardRight, cardBottom)
    val radius = 56f

    // ---- card shell --------------------------------------------------------------
    canvas.drawRoundRect(card, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF20B0910.toInt()
    })
    canvas.drawRoundRect(card, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0x66CDB7FF
    })

    // ---- cover -------------------------------------------------------------------
    if (cover != null) {
        drawRoundedBitmap(canvas, cover, coverRect, 14f)
    } else {
        drawNoCover(canvas, coverRect)
    }
    canvas.drawRoundRect(coverRect, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x59CDB7FF
    })

    // ---- stats column ------------------------------------------------------------
    // The stats block is centred against the cover rather than pinned to its top, so the column
    // does not leave a dead gap under the chapter line on tall covers.
    val metaBlockHeight = 342f
    val metaTop = coverRect.top + (coverHeight - metaBlockHeight) / 2f
    val metaCenter = (metaLeft + metaRight) / 2f
    val percentText = if (finished) "100%" else "${progress.percent}%"
    drawCenteredText(
        canvas = canvas,
        text = percentText,
        color = ACCENT,
        size = SharePercentSize,
        baselineY = metaTop + 132f,
        style = Typeface.NORMAL,
        centerX = metaCenter
    )
    drawCenteredText(
        canvas = canvas,
        text = if (finished) "COMPLETE" else "READ",
        color = 0xFFE9DCFF.toInt(),
        size = 32f,
        baselineY = metaTop + 186f,
        style = Typeface.BOLD,
        centerX = metaCenter
    )
    drawProgressBar(
        canvas = canvas,
        rect = RectF(metaLeft, metaTop + 222f, metaRight, metaTop + 262f),
        fraction = if (finished) 1f else progress.fraction,
        showBookmark = !finished
    )
    val infoText = if (finished) {
        "All chapters read"
    } else {
        progress.chapterTitle
    }
    drawFittedChapterTitle(
        canvas = canvas,
        text = infoText,
        color = 0xFFF7EBDD.toInt(),
        anchorX = metaRight,
        topY = metaTop + 288f,
        maxWidth = metaRight - metaLeft,
        maxHeight = 92f,
        baseSize = 34f,
        typeface = Typeface.SERIF,
        alignment = Paint.Align.RIGHT
    )

    // ---- divider under the cover row ---------------------------------------------
    var y = coverRect.bottom + dividerGap
    canvas.drawLine(contentLeft, y, contentRight, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33CDB7FF
        strokeWidth = 2f
    })

    // ---- title + author ----------------------------------------------------------
    y += titleGap
    titleLines.forEach { line ->
        canvas.drawText(line, contentLeft, y, titlePaint)
        y += titleLineHeight
    }
    y += authorGap - titleLineHeight
    canvas.drawText(
        ellipsizeForPaint(book.author.ifBlank { "Unknown author" }, authorPaint, contentWidth),
        contentLeft,
        y,
        authorPaint
    )

    // ---- review (drawn whenever the reader wrote one) ----------------------------
    if (hasReview) {
        y += reviewLabelGap

        // Accent bar marking the review block, plus a small "MY REVIEW" caption.
        canvas.drawRoundRect(
            RectF(contentLeft, y - 30f, contentLeft + 6f, y + reviewLines.size * reviewLineHeight - 26f),
            3f, 3f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT }
        )
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("MY REVIEW", contentLeft + 30f, y - 6f, labelPaint)

        y += reviewLabelToBody
        reviewLines.forEach { line ->
            canvas.drawText(line, contentLeft + 30f, y, reviewPaint)
            y += reviewLineHeight
        }
    }
}

/**
 * Wraps [text] to [maxWidth] and returns at most [maxLines] lines, ellipsizing the last one.
 * Measuring before drawing is what lets the card size itself to its content.
 */
private fun layoutLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
    val wrapped = wrapText(text, paint, maxWidth)
    if (wrapped.size <= maxLines) return wrapped
    val kept = wrapped.take(maxLines).toMutableList()
    kept[kept.lastIndex] = ellipsizeForPaint(kept.last() + "…", paint, maxWidth)
    return kept
}

/** Slim rounded progress bar with an optional bookmark tab at the far end. */
private fun drawProgressBar(canvas: Canvas, rect: RectF, fraction: Float, showBookmark: Boolean) {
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

/**
 * Quote story card.
 *
 * v0.7.5 fix: the quote is *fitted*, not assumed. The old version probed a handful of fixed
 * sizes against a fixed 1100px budget, then clamped the card to 1750px — so a long passage either
 * overflowed the card or crammed against its edges. Here the type size is searched downward from
 * the display size until the wrapped block genuinely fits the space the card can offer, and the
 * card then grows to exactly that block plus fixed padding. Only if even the smallest readable
 * size cannot fit does the text get ellipsized, and the card never exceeds the safe story area.
 */
private fun drawQuotePanel(
    canvas: Canvas,
    book: Book,
    cover: Bitmap?,
    quote: String,
    progress: ReadingProgress
) {
    val cleanQuote = quote.replace(Regex("\\s+"), " ").trim()
    val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF8F0FF.toInt()
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
        setShadowLayer(6f, 0f, 2f, 0x88000000.toInt())
    }

    val frame = storyCardFrame(StoryCardKind.Quote)
    val cardTop = frame.top
    val cardLeft = frame.left
    val cardRight = frame.right
    val cardRadius = 58f
    val headerDividerY = cardTop + ShareQuoteHeaderHeight
    val quoteLeft = cardLeft + 88f
    val quoteWidth = cardRight - 88f - quoteLeft

    // Vertical budget: everything below the header, minus the attribution block and padding.
    val attributionHeight = 160f
    val quoteTopGap = 56f
    val quoteBottomGap = 40f
    // Keeps short one- and two-line quotes from hugging the divider: the card stays tall
    // enough that the centred quote always has real breathing room above and below.
    val minCardBottom = ShareQuoteMinCardBottom
    val maxCardBottom = ShareCardBottomLimit
    val maxQuoteHeight = maxCardBottom - attributionHeight - quoteBottomGap - headerDividerY - quoteTopGap

    val maxSize = ShareQuoteMaxSize
    val minSize = ShareQuoteMinSize
    val lineFactor = 1.36f
    // A story card is not a page: past a dozen lines the type stops reading as a quote and starts
    // reading as a wall of text, which is exactly what "cramped" looked like. Beyond this the
    // selection is ellipsized rather than allowed to fill the card edge to edge.
    val maxLines = 12

    var size = maxSize
    var lines: List<String> = emptyList()
    while (size >= minSize) {
        quotePaint.textSize = size
        val wrapped = wrapText(cleanQuote, quotePaint, quoteWidth)
        if (wrapped.size <= maxLines && wrapped.size * size * lineFactor <= maxQuoteHeight) {
            lines = wrapped
            break
        }
        size -= 2f
    }
    if (lines.isEmpty()) {
        // Even the smallest readable size needs more room than the card can offer: hold that size
        // and ellipsize, so the text always ends inside the card instead of running past it.
        size = minSize
        quotePaint.textSize = size
        val wrapped = wrapText(cleanQuote, quotePaint, quoteWidth)
        val fitting = (maxQuoteHeight / (size * lineFactor)).toInt().coerceAtLeast(1)
        val keep = minOf(maxLines, fitting, wrapped.size)
        lines = if (wrapped.size <= keep) {
            wrapped
        } else {
            val kept = wrapped.take(keep).toMutableList()
            kept[kept.lastIndex] = ellipsizeForPaint(kept.last() + "…", quotePaint, quoteWidth)
            kept
        }
    }

    val lineHeight = size * lineFactor
    val blockHeight = lines.size * lineHeight
    val cardBottom = (headerDividerY + quoteTopGap + blockHeight + quoteBottomGap + attributionHeight)
        .coerceIn(minCardBottom, maxCardBottom)
    val card = RectF(cardLeft, cardTop, cardRight, cardBottom)

    canvas.drawRoundRect(card, cardRadius, cardRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF50B0910.toInt()
    })
    canvas.drawRoundRect(card, cardRadius, cardRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0x66CDB7FF
    })

    // ---- book context header (fixed height, so the quote area always starts at the same y) ----
    val coverRect = RectF(card.left + 64f, card.top + 64f, card.left + 364f, card.top + 484f)
    if (cover != null) {
        drawRoundedBitmap(canvas, cover, coverRect, 18f)
    } else {
        canvas.drawRoundRect(coverRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                coverRect.left, coverRect.top, coverRect.right, coverRect.bottom,
                0xFF2A173D.toInt(), 0xFF0B0710.toInt(), Shader.TileMode.CLAMP
            )
        })
        drawCenteredText(canvas, "G", ACCENT, 118f, coverRect.centerY() + 40f, Typeface.BOLD, coverRect.centerX())
    }
    canvas.drawRoundRect(coverRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = 0x59CDB7FF
    })

    val metaLeft = coverRect.right + 46f
    val metaRight = card.right - 64f
    val metaCenter = (metaLeft + metaRight) / 2f
    val finished = shareFinished(book, progress)

    // Same top-to-bottom order as the Share Reading Progress card: percentage, READ/COMPLETE,
    // bar, then the current chapter. The chapter used to sit above the bar.
    drawCenteredText(
        canvas,
        if (finished) "100%" else "${progress.percent}%",
        ACCENT, 112f, card.top + 156f, Typeface.NORMAL, metaCenter
    )
    drawCenteredText(
        canvas,
        if (finished) "COMPLETE" else "READ",
        0xFFE9DCFF.toInt(), 30f, card.top + 210f, Typeface.BOLD, metaCenter
    )
    drawConceptProgressBar(
        canvas,
        RectF(metaLeft, card.top + 240f, metaRight, card.top + 296f),
        if (finished) 1f else progress.fraction,
        showBookmark = !finished
    )
    val chapterTop = card.top + 322f
    drawFittedChapterTitle(
        canvas = canvas,
        text = progress.chapterTitle,
        color = 0xDDF8F0FF.toInt(),
        anchorX = metaRight,
        topY = chapterTop,
        maxWidth = metaRight - metaLeft,
        maxHeight = (headerDividerY - chapterTop - 14f).coerceAtLeast(48f),
        baseSize = 32f,
        typeface = Typeface.SERIF,
        alignment = Paint.Align.RIGHT
    )

    canvas.drawLine(
        card.left + 42f, headerDividerY, card.right - 42f, headerDividerY,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33CDB7FF; strokeWidth = 2f }
    )

    // ---- the quote itself, centred in whatever room the card ended up with ----
    val quoteAreaTop = headerDividerY + quoteTopGap
    val attributionTop = card.bottom - attributionHeight
    val centerY = (quoteAreaTop + attributionTop) / 2f
    quotePaint.textSize = size
    var y = centerY - blockHeight / 2f + lineHeight * 0.76f

    // Decorative opening mark, tucked into the card margin so it never touches the text.
    canvas.drawText(
        "\u201C",
        quoteLeft - 40f,
        y - lineHeight * 0.42f,
        Paint(quotePaint).apply {
            color = ACCENT
            textSize = size * 1.25f
        }
    )
    lines.forEach { line ->
        canvas.drawText(line, quoteLeft, y, quotePaint)
        y += lineHeight
    }

    // ---- attribution ----
    // The old divider above the attribution read as the footer's top rule and is gone.
    val dividerY = attributionTop
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xE6FFFFFF.toInt()
        textSize = 34f
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    val authorPaint = Paint(titlePaint).apply { color = 0xCCCDB7FF.toInt(); textSize = 28f }
    canvas.drawText(
        ellipsizeForPaint(book.title.ifBlank { "Untitled" }, titlePaint, card.width() - 120f),
        card.centerX(), dividerY + 62f, titlePaint
    )
    canvas.drawText(
        ellipsizeForPaint(book.author.ifBlank { "Unknown author" }, authorPaint, card.width() - 160f),
        card.centerX(), dividerY + 106f, authorPaint
    )
}

private fun drawConceptProgressBar(canvas: Canvas, rect: RectF, fraction: Float, showBookmark: Boolean) {
    val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ACCENT
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    canvas.drawRoundRect(rect, 31f, 31f, outline)

    val inner = RectF(rect.left + 9f, rect.top + 9f, rect.right - 52f, rect.bottom - 9f)
    val fillRight = inner.left + inner.width() * fraction.coerceIn(0f, 1f)
    if (fillRight > inner.left) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(inner.left, inner.top, inner.right, inner.bottom, ACCENT, ACCENT_2, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(RectF(inner.left, inner.top, fillRight, inner.bottom), 20f, 20f, fill)
    }

    if (showBookmark) {
        // Bookmark tab only appears on in-progress shares; finished shares use a clean full bar.
        val tab = Path().apply {
            moveTo(rect.right - 36f, rect.top + 13f)
            lineTo(rect.right - 16f, rect.top + 13f)
            lineTo(rect.right - 16f, rect.bottom - 12f)
            lineTo(rect.right - 26f, rect.bottom - 22f)
            lineTo(rect.right - 36f, rect.bottom - 12f)
            close()
        }
        canvas.drawPath(tab, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT })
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

private fun drawNoCover(canvas: Canvas, rect: RectF) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, 0xFF2A173D.toInt(), 0xFF0B0710.toInt(), Shader.TileMode.CLAMP)
    }
    canvas.drawRoundRect(rect, 9f, 9f, paint)
    drawCenteredText(canvas, "G", ACCENT, 118f, rect.centerY() + 38f, Typeface.BOLD, rect.centerX())
}

// ---- helpers ----------------------------------------------------------------------------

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


/**
 * Draws a chapter name with wrapping and dynamic font scaling instead of a single-line ellipsis.
 * The chapter line is the one piece of text publishers make arbitrarily long ("Chapter Nineteen:
 * Alicia Berenson's Diary, Part Two"), so it needs more room than the fixed-size metadata rows.
 */
private fun drawFittedChapterTitle(
    canvas: Canvas,
    text: String,
    color: Int,
    anchorX: Float,
    topY: Float,
    maxWidth: Float,
    maxHeight: Float,
    baseSize: Float,
    typeface: Typeface,
    alignment: Paint.Align = Paint.Align.CENTER,
    lineSpacing: Float = 1.18f
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.typeface = typeface
        textAlign = alignment
    }
    val clean = text.replace(Regex("\\s+"), " ").trim().ifEmpty { " " }
    var lines = listOf(clean)
    var size = baseSize
    while (size >= 12f) {
        paint.textSize = size
        lines = wrapText(clean, paint, maxWidth)
        if (lines.size * size * lineSpacing <= maxHeight) break
        size -= 2f
    }
    if (size < 12f) {
        paint.textSize = 12f
        lines = wrapText(clean, paint, maxWidth)
    }
    val lineHeight = paint.textSize * lineSpacing
    var baseline = topY + paint.textSize
    lines.forEach { line ->
        canvas.drawText(line, anchorX, baseline, paint)
        baseline += lineHeight
    }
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
    centerX: Float = WIDTH / 2f
) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, style)
        setShadowLayer(6f, 0f, 2f, 0x66000000)
    }
    canvas.drawText(text, centerX, baselineY, p)
}

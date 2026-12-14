package id.gerry.gbook.ui.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.gerry.gbook.Book
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.R
import id.gerry.gbook.readingProgress
import id.gerry.gbook.bookIsComplete
import id.gerry.gbook.ratingCardScore
import id.gerry.gbook.ui.theme.GBookColors
import id.gerry.gbook.ui.theme.RatingStarEmpty
import id.gerry.gbook.ui.theme.RatingStarGold
import id.gerry.gbook.ui.theme.drawStar

/**
 * In-app preview of the story graphic produced by [renderReviewCards].
 *
 * Every rectangle comes from [storyLayout] and every text line from [planShareCards], the same two
 * functions the Canvas exporter uses. Only the font rasteriser differs (Compose here, Paint in
 * the PNG), so the words, wraps, page breaks and page badges are identical. On a paginated review,
 * tapping the card cycles through the slides; sharing always sends every slide together.
 */
internal const val SHARE_ASPECT = ShareCanvasWidth.toFloat() / ShareCanvasHeight.toFloat()

/**
 * Preview height in dp. 380dp is the tallest story card that fits inside the share dialog without
 * pushing the buttons off a short phone screen, and it keeps the 9:16 frame honest at 214dp wide.
 */
private val PreviewHeight = 380.dp

private const val PREVIEW_SCALE = 380f / ShareCanvasHeight

private fun p(value: Float): Dp = (value * PREVIEW_SCALE).dp

@Composable
internal fun ShareProgressCard(book: Book, review: String? = null) {
    val accent = GBookColors.Accent
    val bmp = CoverImageLoader.load(book.coverPath, 512)
    val progress = readingProgress(book)
    val finished = bookIsComplete(book, progress)
    // Same helper as the Canvas exporter, so the preview cannot show stars the PNG omits.
    val rating = finishedStoryRating(book)
    val chapterTitle = storyChapterTitle(book, progress)
    val reviewBody = (review?.takeIf { it.isNotBlank() } ?: book.review.orEmpty()).trim()
    val plan = remember(finished, reviewBody, rating) {
        if (finished && reviewBody.isNotEmpty()) {
            planForBody(StoryCardKind.Finished, reviewBody, rating != null)
        } else null
    }
    var page by remember(reviewBody) { mutableStateOf(0) }
    val slide = plan?.slides?.getOrNull(page.coerceIn(0, plan.slides.lastIndex))
    val kind = if (finished) StoryCardKind.Finished else StoryCardKind.Progress
    val layout = remember(finished, rating, chapterTitle, plan?.tier, plan?.isPaginated) {
        storyLayout(
            kind = kind,
            rated = rating != null,
            chapter = chapterTitle != null,
            tier = plan?.tier ?: ShareSlideTier.Short,
            paginated = plan?.isPaginated ?: false
        )
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Box(
        Modifier
            .height(PreviewHeight)
            .aspectRatio(SHARE_ASPECT)
            .clip(RoundedCornerShape(p(56f)))
            .background(
                Brush.verticalGradient(
                    listOf(GBookColors.BackdropTop, Color(0xFF1A1226), GBookColors.BackdropBottom)
                )
            )
            .then(
                if (plan?.isPaginated == true) {
                    Modifier.clickable { page = (page + 1) % plan.slides.size }
                } else Modifier
            )
    ) {
        // Full-bleed background: the wash and the scrim run edge to edge, exactly like the PNG.
        if (bmp != null) {
            Image(
                bmp.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.52f },
                contentScale = ContentScale.Crop
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.59f),
                        Color.Black.copy(alpha = 0.22f),
                        Color.Black.copy(alpha = 0.44f),
                        Color.Black.copy(alpha = 0.85f)
                    )
                )
            )
        )

        BrandLockup()

        Box(
            Modifier
                .offset(x = p(layout.card.left), y = p(layout.card.top))
                .size(p(layout.card.width), p(layout.card.height))
                .clip(RoundedCornerShape(p(56f)))
                .background(Color(0xF20B0910))
                .border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(p(56f)))
        )

        HeroCover(bmp, layout.cover, layout.coverRadius, book.title, accent)

        when (layout.kind) {
            StoryCardKind.Progress -> {
                layout.percent?.let {
                    StoryText(
                        box = it,
                        text = "${progress.percent}%",
                        size = layout.percentSize,
                        color = accent,
                        weight = FontWeight.Normal
                    )
                }
                layout.status?.let {
                    StoryText(
                        box = it,
                        text = storyStatusLabel(false),
                        size = layout.statusSize,
                        color = Color(0xFFE9DCFF),
                        weight = FontWeight.Bold
                    )
                }
                layout.bar?.let { ConceptProgressBar(it, progress.fraction, accent, showBookmark = true) }
                if (chapterTitle != null) {
                    layout.chapter?.let { StoryChapterTitle(it, chapterTitle) }
                }
                StoryIdentity(book, layout)
            }

            StoryCardKind.Finished -> {
                layout.badge?.let { badge ->
                    Box(
                        Modifier
                            .offset(x = p(badge.left), y = p(badge.top))
                            .size(p(badge.width), p(badge.height))
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.18f))
                            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(50)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            StoryCopy.FinishedBadge,
                            color = accent,
                            fontSize = (28f * PREVIEW_SCALE).sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                layout.rating?.let { box -> StoryStars(box, rating) }
                StoryIdentity(book, layout)
                plan?.let { currentPlan ->
                    slide?.let { currentSlide ->
                        layout.page?.let { StoryPageBadge(it, currentSlide.badge, layout.pageSize) }
                        val body = layout.body
                        val textHeight = shareSlideContentHeight(currentSlide, currentPlan.typography)
                        val textTop = if (body != null) shareCenteredTop(body, textHeight) else 0f
                        layout.reviewLabel?.let { label ->
                            // The rail runs from the label to the last line, not an arbitrary
                            // two-line height. The PNG renderer uses the same two measurements.
                            Box(
                                Modifier
                                    .offset(x = p(label.left), y = p(label.top))
                                    .size(p(6f), p((textTop + textHeight - label.top).coerceAtLeast(label.height)))
                                    .background(accent, RoundedCornerShape(p(3f)))
                            )
                            StoryText(
                                box = label,
                                text = StoryCopy.ReviewLabel,
                                size = 28f,
                                color = accent,
                                weight = FontWeight.Bold,
                                align = TextAlign.Start,
                                insetStart = 30f
                            )
                        }
                        body?.let { box ->
                            StoryPlannedLines(
                                box = StoryBox(box.left + 30f, box.top, box.right, box.bottom),
                                blocks = currentSlide.blocks,
                                typography = currentPlan.typography,
                                top = textTop
                            )
                        }
                    }
                }
            }

            StoryCardKind.Quote -> Unit // Quote cards are shared straight from the reader.
        }
    }
    }
}

/** Page pill matching the Canvas exporter's [drawPageBadge] position and wording. */
@Composable
private fun StoryPageBadge(box: StoryBox, text: String, size: Float) {
    Box(
        Modifier
            .offset(x = p(box.left), y = p(box.top))
            .size(p(box.width), p(box.height))
            .clip(RoundedCornerShape(50))
            .background(GBookColors.Accent.copy(alpha = 0.18f))
            .border(1.dp, GBookColors.Accent.copy(alpha = 0.5f), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = GBookColors.Accent, fontSize = (size * PREVIEW_SCALE).sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Compose twin of the Canvas line renderer.
 *
 * One [Text] per pre-wrapped line with wrapping disabled. Compose cannot re-wrap or ellipsize a
 * line here, so the preview cannot accidentally invent a different paragraph break from the PNG.
 */
@Composable
private fun StoryPlannedLines(
    box: StoryBox,
    blocks: List<ShareTextBlock>,
    typography: ShareTypography,
    top: Float
) {
    Box(
        Modifier
            .offset(x = p(box.left), y = p(top))
            .size(p(box.width), p(box.bottom - top))
            .clipToBounds()
    ) {
        Column {
            blocks.forEachIndexed { index, block ->
                if (index > 0 && block.gapBefore) Spacer(Modifier.height(p(typography.paragraphGap)))
                block.lines.forEach { line ->
                    Text(
                        text = line,
                        color = Color(0xFFF3EDF7),
                        fontSize = (typography.textSize * PREVIEW_SCALE).sp,
                        lineHeight = (typography.lineHeight * PREVIEW_SCALE).sp,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * The finished card's star row. Drawn from the same [StoryLayout] box as the PNG, so half-star
 * fills and the numeric score land in the same place in the preview and in the exported image.
 */
@Composable
private fun StoryStars(box: StoryBox, rating: Float?) {
    val value = rating ?: return
    Row(
        modifier = Modifier
            .offset(x = p(box.left), y = p(box.top))
            .size(p(box.width), p(box.height)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(p(46f * 5f + 12f * 4f), p(52f))) {
            val radius = p(23f).toPx()
            val cell = p(46f + 12f).toPx()
            for (index in 0 until 5) {
                drawStar(
                    centerX = cell * index + radius,
                    centerY = size.height / 2f,
                    radius = radius,
                    fill = (value - index).coerceIn(0f, 1f),
                    filled = RatingStarGold,
                    empty = RatingStarEmpty,
                    outlineWidth = p(2f).toPx()
                )
            }
        }
        Spacer(Modifier.width(p(20f)))
        Text(
            text = ratingCardScore(value).orEmpty(),
            color = RatingStarGold,
            fontSize = (42f * PREVIEW_SCALE).sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * The G-Book lockup: icon plus wordmark, flush, centred on the canvas.
 *
 * The icon is nudged by [brandIconVerticalShift] so the preview shows the same cap-height
 * alignment the exported PNG has. Without it the preview showed a level lockup while the PNG
 * showed the icon sitting above the dash.
 */
@Composable
private fun BoxScope.BrandLockup() {
    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset(y = p(brandIconTop() + brandIconVerticalShift())),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookLogoBadge(p(BrandIconSize))
        Spacer(Modifier.width(brandLockupGap.dp))
        Text(
            "-Book",
            color = GBookColors.Accent,
            fontSize = (BrandWordmarkSize * PREVIEW_SCALE).sp,
            fontFamily = FontFamily.Serif
        )
    }
}

/** Rounded hero cover at [box], with the same soft shadow offset the canvas renderer uses. */
@Composable
private fun HeroCover(
    bmp: android.graphics.Bitmap?,
    box: StoryBox,
    radius: Float,
    title: String,
    accent: Color
) {
    Box(
        Modifier
            .offset(x = p(box.left), y = p(box.top))
            .size(p(box.width), p(box.height))
            .clip(RoundedCornerShape(p(radius)))
            .background(Color(0xFF3A2B55))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(p(radius))),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bmp.asImageBitmap(),
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text("G", color = accent, fontSize = (90f * PREVIEW_SCALE).sp, fontFamily = FontFamily.Serif)
        }
    }
}

/** Book title and author, in the layout's identity boxes. */
@Composable
private fun StoryIdentity(book: Book, layout: StoryLayout) {
    StoryText(
        box = layout.title,
        text = book.title.ifBlank { "Untitled" },
        size = layout.titleSize,
        color = Color.White,
        weight = FontWeight.Bold,
        maxLines = 2
    )
    StoryText(
        box = layout.author,
        text = cleanShareAuthor(book.author).ifBlank { "Unknown author" },
        size = layout.authorSize,
        color = GBookColors.Accent.copy(alpha = 0.80f),
        weight = FontWeight.Normal,
        maxLines = 2
    )
}

/**
 * The chapter title on the progress preview.
 *
 * Unlike the fixed-size blocks, this one measures the wrapped text and steps the type down until
 * it fits the chapter band. It never sets `maxLines`, so a long title wraps onto as many lines as
 * it needs instead of being ellipsized. That mirrors the Canvas renderer, which uses the same
 * fit-then-draw approach for chapter titles.
 */
@Composable
private fun StoryChapterTitle(box: StoryBox, text: String) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widthPx = with(density) { p(box.width).toPx() }
    val heightPx = with(density) { p(box.height).toPx() }
    val size = remember(text, widthPx, heightPx, measurer) {
        var candidate = 30f
        while (candidate > 10f) {
            val measured = measurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(
                    fontSize = (candidate * PREVIEW_SCALE).sp,
                    lineHeight = (candidate * PREVIEW_SCALE * 1.36f).sp,
                    fontFamily = FontFamily.Serif
                ),
                constraints = Constraints(maxWidth = widthPx.toInt().coerceAtLeast(1))
            )
            if (measured.size.height <= heightPx) break
            candidate -= 1f
        }
        candidate
    }
    Box(
        Modifier
            .offset(x = p(box.left), y = p(box.top))
            .size(p(box.width), p(box.height)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = Color(0xDDF8F0FF),
            fontSize = (size * PREVIEW_SCALE).sp,
            lineHeight = (size * PREVIEW_SCALE * 1.36f).sp,
            fontFamily = FontFamily.Serif,
            textAlign = TextAlign.Center,
            softWrap = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * One text block placed in its layout rectangle.
 *
 * Every story block goes through this so a block can only ever be as large as its box: the
 * preview cannot show text spilling outside the safe zone even if the real string is long.
 */
@Composable
private fun StoryText(
    box: StoryBox,
    text: String,
    size: Float,
    color: Color,
    weight: FontWeight,
    align: TextAlign = TextAlign.Center,
    maxLines: Int = 1,
    italic: Boolean = false,
    insetStart: Float = 0f
) {
    Box(
        Modifier
            .offset(x = p(box.left), y = p(box.top))
            .size(p(box.width), p(box.height))
            .padding(start = p(insetStart)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = color,
            fontSize = (size * PREVIEW_SCALE).sp,
            lineHeight = (size * PREVIEW_SCALE * 1.36f).sp,
            fontWeight = weight,
            fontFamily = FontFamily.Serif,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textAlign = align,
            maxLines = maxLines,
            softWrap = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Slim rounded progress bar with an optional bookmark tab at the far end. */
@Composable
private fun ConceptProgressBar(box: StoryBox, frac: Float, accent: Color, showBookmark: Boolean) {
    Box(
        Modifier
            .offset(x = p(box.left), y = p(box.top))
            .size(p(box.width), p(box.height))
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF221A2E))
    ) {
        Box(
            Modifier
                .fillMaxWidth(frac.coerceIn(0f, 1f))
                .height(p(box.height))
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(listOf(accent, GBookColors.AccentGlow)))
        )
        if (showBookmark) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = p(14f))
                    .width(p(14f))
                    .height(p(20f))
                    .clip(RoundedCornerShape(p(3f)))
                    .background(accent)
            )
        }
    }
}

@Composable
internal fun BookLogoBadge(size: Dp) {
    Image(
        painter = painterResource(R.drawable.ic_logo),
        contentDescription = "G-Book logo",
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 4))
    )
}

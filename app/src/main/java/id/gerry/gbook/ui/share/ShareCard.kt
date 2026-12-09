package id.gerry.gbook.ui.share

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.gerry.gbook.Book
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.R
import id.gerry.gbook.readingProgress
import id.gerry.gbook.shareFinished
import id.gerry.gbook.ui.theme.GBookColors

/**
 * In-app preview of the story graphic produced by [renderShareImage].
 *
 * This is a *proportional* mirror of the 1080x1920 PNG, not a pixel-exact one: every offset
 * below is the PNG's coordinate multiplied by [PREVIEW_SCALE], so the composition (and therefore
 * the thing the reader is judging) matches. Keep the two in step when either changes.
 */
internal const val SHARE_ASPECT = 0.5625f // 1080x1920 story

private const val PREVIEW_SCALE = 0.3125f // 600dp preview of a 1920px canvas

/**
 * Target width for the cover used as the share card's background wash.
 *
 * The card is rasterised at 1080x1920, but the cover is drawn behind a dark scrim and cropped,
 * so it never needs more than about a third of that width to look sharp. Sampling to
 * 512 px instead of decoding the original (often 1600x2400, ~15 MB) keeps the card generation
 * fast and the footprint small.
 */
private const val SHARE_COVER_TARGET_PX = 512

private fun p(value: Float) = (value * PREVIEW_SCALE).dp
private fun fs(value: Float) = (value * PREVIEW_SCALE).sp

@Composable
internal fun ShareProgressCard(book: Book, review: String? = null) {
    val accent = GBookColors.Accent
    val bmp = CoverImageLoader.load(book.coverPath, SHARE_COVER_TARGET_PX)
    val progress = readingProgress(book)
    val finished = shareFinished(book, progress)
    val hasReview = !review.isNullOrBlank()
    val frame = storyCardFrame(if (finished) StoryCardKind.Finished else StoryCardKind.Progress)
    val reviewPlan = reviewLayout(reviewWordCount(review))

    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = p(ShareCanvasHeight.toFloat()))
            .clip(RoundedCornerShape(p(56f)))
            .background(
                Brush.verticalGradient(
                    listOf(GBookColors.BackdropTop, Color(0xFF1A1226), GBookColors.BackdropBottom)
                )
            )
    ) {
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

        // Header lockup.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = p(206f)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Same cap-height correction as drawBrandHeader. Without it the preview showed a
            // level lockup while the exported PNG showed the icon sitting above the dash.
            Box(Modifier.offset(y = p(brandIconVerticalShift()))) {
                BookLogoBadge(p(BrandIconSize))
            }
            // Flush lockup, driven by the same brandLockupGap the canvas renderer uses, so the
            // preview and the exported PNG cannot drift apart. HouseBrandRow in MainActivity is
            // the reference: the tile draws the "G", the hyphen carries its own left bearing, and
            // any explicit gap reads as a broken word.
            Spacer(Modifier.width(brandLockupGap.dp))
            Text("-Book", color = accent, fontSize = fs(BrandWordmarkSize), fontFamily = FontFamily.Serif)
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = p(frame.top))
                .fillMaxWidth(frame.width / ShareCanvasWidth)
                .clip(RoundedCornerShape(p(56f)))
                .background(Color(0xF20B0910))
                .border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(p(56f)))
                .padding(p(ShareCardPad))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(p(ShareCoverWidth))
                        .height(p(ShareCoverHeight))
                        .clip(RoundedCornerShape(p(14f)))
                        .background(Color(0xFF3A2B55)),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Image(
                            bmp.asImageBitmap(),
                            contentDescription = book.title,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text("G", color = accent, fontSize = fs(90f), fontFamily = FontFamily.Serif)
                    }
                }
                Spacer(Modifier.width(p(46f)))
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (finished) "100%" else "${progress.percent}%",
                        color = accent,
                        fontSize = fs(SharePercentSize),
                        fontFamily = FontFamily.Serif,
                        lineHeight = fs(SharePercentSize * 1.1f)
                    )
                    Text(
                        if (finished) "COMPLETE" else "READ",
                        color = Color(0xFFE9DCFF),
                        fontSize = fs(30f),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(p(36f)))
                    ConceptProgressBar(if (finished) 1f else progress.fraction, accent, showBookmark = !finished)
                    Spacer(Modifier.height(p(62f)))
                    Text(
                        if (finished) "All chapters read"
                        else progress.chapterTitle,
                        color = Color(0xFFF7EBDD),
                        fontSize = fs(28f),
                        lineHeight = fs(36f),
                        fontFamily = FontFamily.Serif,
                        textAlign = TextAlign.End,
                        // Long authored titles wrap here instead of being cut mid-word. The
                        // rendered PNG uses drawFittedChapterTitle with the same rule.
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(p(46f)))
            Box(Modifier.fillMaxWidth().height(1.dp).background(accent.copy(alpha = 0.20f)))
            Spacer(Modifier.height(p(64f)))

            Text(
                book.title.ifBlank { "Untitled" },
                color = Color.White,
                fontSize = fs(ShareTitleSize),
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(p(34f)))
            Text(
                book.author.ifBlank { "Unknown author" },
                color = accent.copy(alpha = 0.80f),
                fontSize = fs(34f),
                fontFamily = FontFamily.Serif,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (hasReview) {
                // No divider above the review block: the old rule read as a footer separator.
                // Spacing, type size and the accent bar all follow the same review plan the
                // exported PNG uses, so a long review no longer clips in the preview.
                Spacer(Modifier.height(p(reviewPlan.labelGap)))
                Text(
                    "MY REVIEW",
                    color = accent,
                    fontSize = fs(28f),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(p(reviewPlan.labelToBody)))
                Row {
                    Box(
                        Modifier
                            .width(p(6f))
                            .height(p(reviewPlan.lineHeight * minOf(reviewPlan.estimatedLines, 4)))
                            .background(accent, RoundedCornerShape(p(3f)))
                    )
                    Spacer(Modifier.width(p(30f)))
                    Text(
                        review.orEmpty().trim(),
                        color = Color(0xFFF3EDF7),
                        fontSize = fs(reviewPlan.textSize),
                        lineHeight = fs(reviewPlan.lineHeight),
                        fontFamily = FontFamily.Serif,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        maxLines = reviewPlan.maxLines,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ConceptProgressBar(frac: Float, accent: Color, showBookmark: Boolean) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(p(36f))
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF221A2E))
    ) {
        Box(
            Modifier
                .fillMaxWidth(frac.coerceIn(0f, 1f))
                .height(p(36f))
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
internal fun BookLogoBadge(size: androidx.compose.ui.unit.Dp) {
    Image(
        painter = painterResource(R.drawable.ic_logo),
        contentDescription = "G-Book logo",
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 4))
    )
}


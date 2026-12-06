package id.gerry.gbook.ui.share

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import id.gerry.gbook.BookCategory
import id.gerry.gbook.CoverImageLoader
import id.gerry.gbook.R
import id.gerry.gbook.readingProgress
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
 * The card is rasterised at 1080x1920, but the cover is drawn behind a 70% black gradient and
 * cropped, so it never needs more than about a third of that width to look sharp. Sampling to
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
    val finished = book.finished || book.category == BookCategory.Finished
    val hasReview = !review.isNullOrBlank()

    Box(
        Modifier
            .fillMaxWidth()
            .height(p(1920f))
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
                    .graphicsLayer { alpha = 0.34f },
                contentScale = ContentScale.Crop
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.70f),
                        Color.Black.copy(alpha = 0.30f),
                        Color.Black.copy(alpha = 0.62f),
                        Color.Black.copy(alpha = 0.92f)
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
            BookLogoBadge(p(62f))
            Spacer(Modifier.width(p(22f)))
            Text("G-Book", color = accent, fontSize = fs(72f), fontFamily = FontFamily.Serif)
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = p(384f))
                .fillMaxWidth(0.867f)
                .clip(RoundedCornerShape(p(56f)))
                .background(Color(0xF20B0910))
                .border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(p(56f)))
                .padding(p(56f))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(p(296f))
                        .height(p(424f))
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
                        fontSize = fs(116f),
                        fontFamily = FontFamily.Serif,
                        lineHeight = fs(126f)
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
                        textAlign = TextAlign.Center,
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
                fontSize = fs(46f),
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
                Spacer(Modifier.height(p(40f)))
                Box(Modifier.fillMaxWidth().height(1.dp).background(accent.copy(alpha = 0.20f)))
                Spacer(Modifier.height(p(48f)))
                Text(
                    "MY REVIEW",
                    color = accent,
                    fontSize = fs(26f),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(p(34f)))
                Row {
                    Box(
                        Modifier
                            .width(p(6f))
                            .height(p(110f))
                            .background(accent, RoundedCornerShape(p(3f)))
                    )
                    Spacer(Modifier.width(p(26f)))
                    Text(
                        review.orEmpty().trim(),
                        color = Color(0xFFF3EDF7),
                        fontSize = fs(40f),
                        lineHeight = fs(56f),
                        fontFamily = FontFamily.Serif,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                        maxLines = 6,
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

/** Brand lockup for other branded surfaces. */
@Composable
internal fun GBrandFooter() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BookLogoBadge(48.dp)
        Spacer(Modifier.width(10.dp))
        Text("G-Book", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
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


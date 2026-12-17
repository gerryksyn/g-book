package id.gerry.gbook.ui.share

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.gerry.gbook.Book
import id.gerry.gbook.bookIsComplete
import id.gerry.gbook.readingProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * In-app preview of the story graphic produced by [renderReviewCards].
 *
 * v1.4.0 renders the preview through the exact same [renderStoryPreviewBitmap] pipeline as the
 * exported 1080x1920 PNG: the same layout, the same Paint, the same wrapped lines and the same
 * pixels, scaled down. The Compose preview no longer draws its own copy of the card, so it
 * cannot drift from what gets shared. On a paginated review, tapping the card cycles through
 * the slides; sharing always sends every slide together.
 */
internal const val SHARE_ASPECT = ShareCanvasWidth.toFloat() / ShareCanvasHeight.toFloat()

/**
 * Preview height in dp. 380dp is the tallest story card that fits inside the share dialog without
 * pushing the buttons off a short phone screen, and it keeps the 9:16 frame honest at 214dp wide.
 */
private val PreviewHeight = 380.dp

@Composable
internal fun ShareProgressCard(book: Book, review: String? = null) {
    val context = LocalContext.current
    val progress = readingProgress(book)
    val finished = bookIsComplete(book, progress)
    // Same helper as the Canvas exporter, so the preview cannot show stars the PNG omits.
    val rating = finishedStoryRating(book)
    val reviewBody = (review?.takeIf { it.isNotBlank() } ?: book.review.orEmpty()).trim()
    val plan = remember(finished, reviewBody, rating, book.title, book.author) {
        if (finished && reviewBody.isNotEmpty()) {
            planForBody(
                kind = StoryCardKind.Finished,
                text = reviewBody,
                rated = rating != null,
                title = book.title,
                author = book.author,
                measurer = AndroidTextMeasurer
            )
        } else null
    }
    var page by remember(reviewBody) { mutableStateOf(0) }
    // A plan with no slides is legitimate while a very short review is being measured. Never
    // coerce against lastIndex here: an empty list makes it -1 and throws on the preview frame.
    val slides = plan?.slides.orEmpty()
    val slide = slides.getOrNull(page.coerceIn(0, slides.lastIndex.coerceAtLeast(0)))
    val preview by produceState<Bitmap?>(
        initialValue = null,
        finished,
        plan,
        slide,
        book.id,
        book.title,
        book.author,
        book.coverPath,
        progress.percent,
        progress.fraction
    ) {
        value = withContext(Dispatchers.Default) {
            renderStoryPreviewBitmap(
                context = context.applicationContext,
                book = book,
                progress = progress,
                plan = plan,
                slide = slide
            )
        }
    }

    // A preview bitmap is owned by the composition that draws it. Recycling it in the effect
    // for the *previous* bitmap happens only after that Image has left the screen, so Compose
    // cannot still be drawing a recycled canvas. Without this, every character typed in the
    // review sheet allocated another 1080x1920 preview that was never released.
    DisposableEffect(preview) {
        onDispose { preview?.recycle() }
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .height(PreviewHeight)
                .aspectRatio(SHARE_ASPECT)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B0910))
                .then(
                    if (plan?.isPaginated == true) {
                        Modifier.clickable { page = (page + 1) % plan.slides.size }
                    } else Modifier
                )
        ) {
            preview?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Share card preview",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
            }
        }
    }
}

package id.gerry.gbook.ui.share

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.gerry.gbook.Book
import id.gerry.gbook.readingProgress
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.theme.GBookDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Preview + share dialog for a selected quote.
 *
 * The preview is rendered by the same [renderStoryPreviewBitmap] pipeline that produces the
 * exported 1080x1920 PNG, so what the reader sees is the exact card that gets shared. Long
 * selections paginate into numbered cards (1 / 2, 2 / 2 ...); tapping the preview flips pages,
 * while Share always sends every slide together.
 */
@Composable
internal fun QuoteShareDialog(
    context: Context,
    book: Book,
    quote: String,
    paragraph: Int,
    paragraphCount: Int,
    onDismiss: () -> Unit
) {
    val clean = remember(quote) { normalizeShareBody(quote) }
    val progress = remember(book.id, paragraph, paragraphCount, book.finished) {
        readingProgress(
            book = book,
            currentParagraph = paragraph,
            paragraphCount = paragraphCount,
            finished = book.finished
        )
    }
    val chapter = remember(book, progress) { storyChapterTitle(book, progress) != null }
    val plan = remember(clean, chapter, book.title, book.author) {
        if (clean.isBlank()) {
            null
        } else {
            planForBody(
                kind = StoryCardKind.Quote,
                text = clean,
                chapter = chapter,
                title = book.title,
                author = book.author,
                measurer = AndroidTextMeasurer
            )
        }
    }
    var page by remember(clean) { mutableIntStateOf(0) }
    val slide = plan?.slides?.getOrNull(page.coerceIn(0, (plan?.slides?.size ?: 1) - 1))
    val preview by produceState<Bitmap?>(
        initialValue = null,
        clean,
        plan,
        slide,
        book.id,
        book.title,
        book.author,
        book.coverPath
    ) {
        if (clean.isBlank() || plan == null) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            renderStoryPreviewBitmap(
                context = context.applicationContext,
                book = book,
                progress = progress,
                plan = plan,
                slide = slide,
                kind = StoryCardKind.Quote
            )
        }
    }
    // Each preview bitmap is recycled once its Image has left composition, so flipping through
    // slides never accumulates full-resolution story frames.
    DisposableEffect(preview) {
        onDispose { preview?.recycle() }
    }

    GBookDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Share quote",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    plan?.statusLabel ?: "Nothing selected",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .height(380.dp)
                            .aspectRatio(SHARE_ASPECT)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0B0910))
                            .then(
                                if (plan?.isPaginated == true) {
                                    Modifier.clickable {
                                        page = (page + 1) % (plan.slides.size.coerceAtLeast(1))
                                    }
                                } else Modifier
                            )
                    ) {
                        preview?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Quote share card preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.FillBounds
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                val slideText = if (plan?.isPaginated == true) {
                    "Card ${page.coerceIn(0, plan.slides.lastIndex) + 1} of ${plan.slides.size}. Tap the card to flip. "
                } else {
                    ""
                }
                Text(
                    "${slideText}Share sends a 1080×1920 story card with the quote and ${book.title}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = rememberLightHapticAction {
                    onDismiss()
                    shareQuote(context, book, clean, paragraph, paragraphCount)
                },
                enabled = clean.isNotBlank()
            ) { Text("Share…", color = MaterialTheme.colorScheme.primary) }
        },
        dismissButton = {
            TextButton(onClick = rememberLightHapticAction(onDismiss)) {
                Text("Done", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

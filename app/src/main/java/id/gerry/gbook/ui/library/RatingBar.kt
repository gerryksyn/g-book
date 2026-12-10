package id.gerry.gbook.ui.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.gerry.gbook.ratingReadout
import id.gerry.gbook.snapRating
import id.gerry.gbook.ui.theme.GBookColors
import id.gerry.gbook.ui.theme.drawStar
import kotlin.math.floor

/**
 * Maps a horizontal position in the star row to a half-star rating.
 *
 * The row is five equal cells. The left half of cell one is 0.5, the right half is 1.0, and so on.
 * Tapping past the right edge stays at 5.0; tapping before the left edge stays at 0.5, so a tap
 * can never silently clear a rating. Clearing is the explicit Clear action's job.
 */
internal fun ratingFromOffset(offsetX: Float, starRowWidth: Float): Float? {
    if (starRowWidth <= 0f) return null
    val cell = (offsetX / (starRowWidth / 5f)).coerceIn(0f, 5f)
    val whole = floor(cell)
    val value = if (cell - whole < 0.5f) whole + 0.5f else whole + 1f
    return snapRating(value.coerceAtMost(5f))
}

/**
 * Interactive five-star control used in the review dialog.
 *
 * Tap a half of any star or drag across the row to set 0.5-star increments. Both gestures write
 * through [onChange] on every frame of the drag, so the numeric readout and the stars can never
 * disagree. The row has a fixed width, which keeps the hit cells aligned with the drawn stars.
 */
@Composable
internal fun RatingBar(
    rating: Float?,
    onChange: (Float?) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = GBookColors.Accent
    val track = Color(0xFF554A60)
    var starRowWidth by remember { mutableStateOf(0f) }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(260.dp)
                    .height(52.dp)
                    .onSizeChanged { starRowWidth = it.width.toFloat() }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            onChange(ratingFromOffset(offset.x, starRowWidth))
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                onChange(ratingFromOffset(change.position.x, starRowWidth))
                            }
                        )
                    }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val radius = size.height * 0.40f
                    val cell = size.width / 5f
                    for (index in 0 until 5) {
                        val fill = ((rating ?: 0f) - index).coerceIn(0f, 1f)
                        drawStar(
                            centerX = cell * (index + 0.5f),
                            centerY = size.height / 2f,
                            radius = radius,
                            fill = fill,
                            filled = accent,
                            empty = track,
                            outlineWidth = 1.5.dp
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = ratingReadout(rating) ?: "Not rated",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (rating == null) MaterialTheme.colorScheme.onSurfaceVariant else accent
            )
        }
        TextButton(onClick = { onChange(null) }) {
            Text("Clear rating")
        }
    }
}


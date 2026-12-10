package id.gerry.gbook.ui.library

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.gerry.gbook.ratingReadout
import id.gerry.gbook.snapRating
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.theme.RatingStarEmpty
import id.gerry.gbook.ui.theme.RatingStarGold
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
 * Returns [candidate] only when it differs from the last value we reacted to.
 *
 * The pointer callback runs on every frame of a drag. This one comparison is what stops a haptic
 * pulse from firing repeatedly while the finger stays inside the same half-star cell.
 */
internal fun ratingChange(previous: Float?, candidate: Float?): Float? =
    candidate.takeIf { it != previous }

/**
 * Interactive five-star control for the Rate & review sheet.
 *
 * One stable [pointerInput] block handles both tap and horizontal drag. The row has a fixed height
 * and a fixed width, and the readout sits in its own fixed-height row, so changing the rating can
 * never resize the sheet and shake it under the reader's finger.
 */
@Composable
internal fun RatingBar(
    rating: Float?,
    onChange: (Float?) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val currentOnChange = rememberUpdatedState(onChange)
    var starRowWidth by remember { mutableStateOf(0f) }
    var lastHapticValue by remember { mutableStateOf(rating) }

    fun applyAt(offsetX: Float) {
        val candidate = ratingFromOffset(offsetX, starRowWidth)
        val changed = ratingChange(lastHapticValue, candidate) ?: return
        lastHapticValue = changed
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        currentOnChange.value(changed)
    }

    val clear = rememberLightHapticAction {
        lastHapticValue = null
        onChange(null)
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .width(StarRowWidth)
                .height(StarRowHeight)
                .onSizeChanged { starRowWidth = it.width.toFloat() }
                // Keyed on Unit: neither a value change nor a recomposition may tear down the
                // gesture coroutine mid-drag.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // A tap is a single-value gesture; a drag is the same loop with more
                        // positions. Both paths go through applyAt, so dedupe is shared.
                        applyAt(down.position.x)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            applyAt(change.position.x)
                            change.consume()
                            if (!change.pressed) break
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.height * 0.34f
                val cell = size.width / 5f
                for (index in 0 until 5) {
                    drawStar(
                        centerX = cell * (index + 0.5f),
                        centerY = size.height / 2f,
                        radius = radius,
                        fill = (rating ?: 0f) - index,
                        filled = RatingStarGold,
                        empty = RatingStarEmpty,
                        outlineWidth = 1.5.dp
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                // A hard height clipped the Clear label at larger text sizes. A minimum lets the
                // row grow with the type while keeping the star row above completely fixed.
                .defaultMinSize(minHeight = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = ratingReadout(rating) ?: "Tap or slide to rate",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (rating == null) MaterialTheme.colorScheme.onSurfaceVariant else RatingStarGold,
                softWrap = true
            )
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = clear,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                Text("Clear", maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Fixed geometry: the sheet must not grow or shrink while a finger slides across the stars. */
private val StarRowWidth = 300.dp
private val StarRowHeight = 56.dp

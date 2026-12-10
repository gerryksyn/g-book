package id.gerry.gbook.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import kotlin.math.cos
import kotlin.math.sin

/** Warm muted gold used for filled and half-filled stars in the sheet and on the story card. */
internal val RatingStarGold = Color(0xFFF5C451)

/** Muted charcoal used for the stars that are not part of the rating. */
internal val RatingStarEmpty = Color(0xFF3E3A47)

/** Canvas-side spelling of [RatingStarGold], for the exported PNG. */
internal const val RatingStarGoldArgb = 0xFFF5C451.toInt()

/** Canvas-side spelling of [RatingStarEmpty], for the exported PNG. */
internal const val RatingStarEmptyArgb = 0xFF3E3A47.toInt()

/**
 * Star geometry shared by the rating control and the story-card preview.
 *
 * A half star is a clipped fill of the same path as the outline, so the two cannot disagree at the
 * midpoint. Keeping the path here means the interactive stars and the preview stars are literally
 * the same shape.
 */
internal fun starPath(centerX: Float, centerY: Float, radius: Float): Path = Path().apply {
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

/** Draws one outlined star with its left [fill] fraction painted in [filled]. */
internal fun DrawScope.drawStar(
    centerX: Float,
    centerY: Float,
    radius: Float,
    fill: Float,
    filled: Color,
    empty: Color,
    outlineWidth: Float
) {
    val star = starPath(centerX, centerY, radius)
    drawPath(star, empty)
    if (fill > 0f) {
        clipPath(star) {
            drawRect(
                color = filled,
                topLeft = Offset(centerX - radius, centerY - radius),
                size = Size(radius * 2f * fill, radius * 2f)
            )
        }
    }
    drawPath(star, filled.copy(alpha = 0.55f), style = Stroke(width = outlineWidth))
}

/** Convenience overload for controls that think in dp rather than raw pixels. */
internal fun DrawScope.drawStar(
    centerX: Float,
    centerY: Float,
    radius: Float,
    fill: Float,
    filled: Color,
    empty: Color,
    outlineWidth: Dp
) = drawStar(centerX, centerY, radius, fill, filled, empty, outlineWidth.toPx())

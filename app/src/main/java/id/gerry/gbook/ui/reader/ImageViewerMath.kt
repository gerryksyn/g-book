package id.gerry.gbook.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure zoom and pan maths for the fullscreen illustration viewer.
 *
 * The viewer runs one `pointerInput` loop at frame rate. Nothing in here allocates: [Offset] and
 * [IntSize] are inline classes over a single Long, so passing them around is free, and every
 * function either returns a primitive or an [Offset]. That matters at 120 Hz, where a per-frame
 * list or pair would turn a smooth pinch into visible stutter.
 *
 * Keeping the maths out of Compose also makes the bug that motivated v1.3.2 testable on the JVM:
 * a first pinch used to be rejected because the dialog's initial bounds were `IntSize.Zero`.
 * [clampOffset] deliberately leaves the offset untouched until real bounds exist, so the first
 * gesture is never clamped away.
 */
internal object ImageViewerMath {

    /** A zoom below this is the fit view, where a tap dismisses the dialog. */
    const val MIN_SCALE = 1f

    /** Upper bound handed to the pinch handler. */
    const val MAX_SCALE = 5f

    /** Scale reached by a double tap. */
    const val DOUBLE_TAP_SCALE = 2.5f

    /** Two taps closer than this in time and space are a double tap, not two dismisses. */
    const val DOUBLE_TAP_TIMEOUT_MS = 300L
    const val DOUBLE_TAP_SLOP_PX = 48f

    /** Movement past this during one pointer gesture means pan, not tap. */
    const val TAP_SLOP_PX = 10f

    /** Clamps a zoom scale, treating NaN as the fit view rather than letting it poison a frame. */
    fun clampScale(
        value: Float,
        minScale: Float = MIN_SCALE,
        maxScale: Float = MAX_SCALE
    ): Float = when {
        value.isNaN() -> minScale
        value < minScale -> minScale
        value > maxScale -> maxScale
        else -> value
    }

    /** Midpoint of two pointers. Returns a value class, so there is no allocation. */
    fun centroid(a: Offset, b: Offset): Offset =
        Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)

    /** Distance between two pointers, guarded against overflow from huge coordinates. */
    fun distance(a: Offset, b: Offset): Float {
        val dx = (a.x - b.x).toDouble()
        val dy = (a.y - b.y).toDouble()
        return sqrt(dx * dx + dy * dy).toFloat()
    }

    /**
     * The scale `ContentScale.Inside` uses to fit [image] in [container]. Unmeasured views return
     * 1f so no caller divides by zero on the first frame.
     */
    fun fitScale(container: IntSize, image: IntSize): Float {
        if (container.width <= 0 || container.height <= 0 ||
            image.width <= 0 || image.height <= 0
        ) return 1f
        return minOf(
            1f,
            minOf(container.width.toFloat() / image.width, container.height.toFloat() / image.height)
        )
    }

    /**
     * Clamps the horizontal pan offset so the scaled image cannot be dragged entirely out of
     * view. At fit scale the only legal offset is zero. When either bound is still unmeasured the
     * incoming value is returned unchanged: clamping an unmeasured first frame is exactly what
     * used to make the very first pinch do nothing.
     */
    fun clampOffsetX(value: Float, scale: Float, container: IntSize, image: IntSize): Float =
        clampAxis(value, scale, container.width, image.width, container, image)

    /** The vertical counterpart of [clampOffsetX]. */
    fun clampOffsetY(value: Float, scale: Float, container: IntSize, image: IntSize): Float =
        clampAxis(value, scale, container.height, image.height, container, image)

    private fun clampAxis(
        value: Float,
        scale: Float,
        containerExtent: Int,
        imageExtent: Int,
        container: IntSize,
        image: IntSize
    ): Float {
        if (value.isNaN()) return 0f
        // Unmeasured first frame: never clamp or zero the gesture, or the first pinch is lost.
        if (containerExtent <= 0 || imageExtent <= 0) return value
        if (scale <= MIN_SCALE) return 0f
        val fitted = imageExtent * fitScale(container, image)
        val displayed = fitted * scale
        val limit = max(0f, (displayed - containerExtent) * 0.5f)
        return value.coerceIn(-limit, limit)
    }

    /**
     * Offset that keeps a point under the fingers while the zoom changes from [beforeScale] to
     * [afterScale]. [pivot] is the container's centre in the same coordinate space as the focal
     * points; the graphics layer scales around that centre.
     */
    fun zoomedOffset(
        focalBefore: Float,
        focalAfter: Float,
        pivot: Float,
        beforeScale: Float,
        afterScale: Float,
        previousOffset: Float
    ): Float {
        val ratio = if (beforeScale > 0f && beforeScale.isFinite()) afterScale / beforeScale else 1f
        return focalAfter - pivot - ratio * (focalBefore - pivot - previousOffset)
    }

    /** True once a gesture has seen two fingers, which is what arms multi-touch zoom. */
    fun isMultiTouch(pointerCount: Int): Boolean = pointerCount >= 2

    /**
     * Fold one pointer-count sample into the gesture's zoom state. [entered] is sticky for the
     * lifetime of one gesture: a second finger that arrives 30-200 ms after the first still arms
     * zoom, and lifting to one finger to pan does not silently switch the gesture back to a tap.
     */
    fun armZoom(entered: Boolean, pointerCount: Int): Boolean = entered || isMultiTouch(pointerCount)

    /**
     * Whether a one-finger gesture that travelled [distance] before [elapsedMs] was a tap. Used so
     * a tiny wobble cannot dismiss the viewer and so a drag cannot be mistaken for a double tap.
     */
    fun isTap(distance: Float, elapsedMs: Long): Boolean =
        distance <= TAP_SLOP_PX && elapsedMs in 0..DOUBLE_TAP_TIMEOUT_MS

    /** Signed distance between two points on one axis. */
    fun delta(from: Float, to: Float): Float = to - from
}

package id.gerry.gbook

/**
 * Pure sizing decisions shared by import-time downsampling and reader-time decoding.
 *
 * Both paths used to invent their own power-of-two sample size. Keeping the arithmetic here
 * makes it testable on the JVM and ensures a stored plate and the bitmap drawn from it agree on
 * how much detail is worth keeping.
 */
internal object ImageSampling {

    /** Longest edge kept in storage, comfortably above a phone screen at 3x density. */
    const val MAX_STORED_EDGE = 1600

    /** Below this an image is a rule, a bullet glyph or a tracking pixel. */
    const val MIN_STORED_EDGE = 64

    /** Neutral aspect ratio used only when an old book has no recorded dimensions. */
    const val FALLBACK_RATIO = 1.5f

    /** Smallest ratio accepted as real; a wider strip still renders, but not as a thin line. */
    private const val MIN_RATIO = 0.05f

    /** Tallest a portrait illustration may be drawn in the reading flow, as a share of the viewport. */
    const val MAX_PORTRAIT_VIEWPORT_FRACTION = 0.70f

    /** Power-of-two sample size that leaves [source] at or just above [target]. */
    fun sampleSizeFor(source: Int, target: Int): Int {
        if (source <= 0 || target <= 0 || source <= target) return 1
        var sample = 1
        while (source / (sample * 2) >= target) sample *= 2
        return sample
    }

    /** Sample size for a stored image whose longest edge must not exceed [maxEdge]. */
    fun sampleSizeForEdges(width: Int, height: Int, maxEdge: Int = MAX_STORED_EDGE): Int =
        maxOf(sampleSizeFor(width, maxEdge), sampleSizeFor(height, maxEdge))

    /**
     * Width and height for one inline illustration, in dp, at its natural aspect ratio.
     *
     * The rules, in order:
     *  - a wide banner fills the column width and keeps its natural ratio, so it is never cropped;
     *  - a small ornament (a divider, a vignette) stops at its intrinsic width instead of being
     *    stretched to the column and blown up pixelated; [intrinsicWidthDp] of 0 means "unknown",
     *    which falls back to the column width for old records without dimensions;
     *  - only an extreme portrait plate is bounded, by [maxHeight], and its width shrinks with it
     *    so the whole image still fits inside its box with nothing cut off.
     *
     * The returned size is always positive, so a lazy row never collapses while a bitmap decodes.
     */
    fun fitInline(
        ratio: Float,
        maxWidth: Float,
        maxHeight: Float,
        intrinsicWidthDp: Float = 0f
    ): Pair<Float, Float> {
        val safeRatio = if (ratio.isFinite() && ratio > MIN_RATIO) ratio else FALLBACK_RATIO
        val widthLimit = maxWidth.coerceAtLeast(1f)
        val heightLimit = maxHeight.coerceAtLeast(1f)
        val naturalWidth = if (intrinsicWidthDp.isFinite() && intrinsicWidthDp > 0f) {
            minOf(widthLimit, intrinsicWidthDp)
        } else {
            widthLimit
        }
        var width = naturalWidth
        var height = width / safeRatio
        if (height > heightLimit) {
            height = heightLimit
            width = height * safeRatio
        }
        return width.coerceAtLeast(1f) to height.coerceAtLeast(1f)
    }

    /** Height cap for an inline illustration on a viewport of [viewportHeightDp]. */
    fun inlineHeightCap(viewportHeightDp: Float): Float =
        (viewportHeightDp.coerceAtLeast(1f) * MAX_PORTRAIT_VIEWPORT_FRACTION).coerceAtLeast(1f)
}

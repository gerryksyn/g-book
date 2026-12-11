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

    /** Width and height for one illustration, bounded so a lazy row can never collapse. */
    fun fitWithin(ratio: Float, maxWidth: Float, maxHeight: Float): Pair<Float, Float> {
        val safeRatio = if (ratio.isFinite() && ratio > MIN_RATIO) ratio else FALLBACK_RATIO
        val height = (maxWidth / safeRatio)
            .coerceAtLeast(1f)
            .coerceAtMost(maxHeight.coerceAtLeast(1f))
        val width = (height * safeRatio)
            .coerceAtMost(maxWidth.coerceAtLeast(1f))
            .coerceAtLeast(1f)
        return width to height
    }
}

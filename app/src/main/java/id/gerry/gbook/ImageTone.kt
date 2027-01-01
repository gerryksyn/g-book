package id.gerry.gbook

import android.graphics.Bitmap

/**
 * Measures an illustration's tone from a small sample grid.
 *
 * Used only to choose a dark-mode presentation (see [IllustrationPalette.treatment]). Sampling at
 * most 24x24 points keeps the cost negligible even for a 1600 px plate, and runs once per decoded
 * bitmap rather than per frame.
 */
internal object ImageToneMeter {

    private const val GRID = 24

    fun measure(bitmap: Bitmap?): ImageTone {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) return ImageTone.UNKNOWN
        val width = bitmap.width
        val height = bitmap.height
        val cols = minOf(GRID, width)
        val rows = minOf(GRID, height)
        var samples = 0
        var opaque = 0
        var sum = 0f
        var white = 0
        for (row in 0 until rows) {
            val y = ((row + 0.5f) * height / rows).toInt().coerceIn(0, height - 1)
            for (col in 0 until cols) {
                val x = ((col + 0.5f) * width / cols).toInt().coerceIn(0, width - 1)
                samples++
                val pixel = bitmap.getPixel(x, y)
                val alpha = (pixel ushr 24) and 0xFF
                if (alpha < 128) continue
                opaque++
                val luminance = IllustrationPalette.luminance(0xFF000000L or (pixel.toLong() and 0xFFFFFFL))
                sum += luminance.toFloat()
                if (luminance >= IllustrationPalette.NEAR_WHITE_LUMINANCE) white++
            }
        }
        if (opaque == 0 || samples == 0) return ImageTone.UNKNOWN
        return ImageTone(
            meanLuminance = sum / opaque,
            whiteShare = white.toFloat() / opaque,
            coverage = opaque.toFloat() / samples
        )
    }
}

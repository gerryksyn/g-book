package id.gerry.gbook

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** A saved illustration: absolute path plus the pixel size it was saved at. */
internal data class SavedImageFile(val path: String, val width: Int, val height: Int)

/**
 * Shared decode and save path for illustrations extracted from EPUB and PDF.
 *
 * Both importers face the same two problems, and neither is optional:
 *
 *  - **Size.** A publisher's illustration is often 3000 px wide. Storing it untouched makes the
 *    library enormous, and decoding it into the reader costs tens of megabytes per image. Every
 *    image is therefore decoded with a power-of-two sample size and scaled to at most
 *    [MAX_EDGE] on its longest edge. That is still comfortably above a phone screen at 3x.
 *  - **Transparency.** Diagrams and logos are usually PNG with an alpha channel. Re-encoding those
 *    as JPEG would turn every transparent pixel black, so the format is chosen from the bitmap
 *    itself rather than from the source file extension.
 */
internal object ImageFiles {

    /** Longest edge kept for a stored illustration. */
    const val MAX_EDGE = 1600

    /** Below this the "illustration" is a rule, a bullet glyph or a tracking pixel. */
    const val MIN_EDGE = 64

    /** Power-of-two sample size that lands the decode at or just above [maxEdge]. */
    fun sampleSizeFor(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Int {
        val longest = maxOf(width, height)
        if (longest <= maxEdge || maxEdge <= 0) return 1
        var sample = 1
        while (longest / (sample * 2) >= maxEdge) sample *= 2
        return sample
    }

    /** Scales [source] down to [maxEdge]; returns [source] itself when it already fits. */
    fun downscale(source: Bitmap, maxEdge: Int = MAX_EDGE): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxEdge) return source
        val scale = maxEdge.toFloat() / longest
        return Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    /**
     * Writes [bitmap] beside [base], choosing PNG when the image has transparency.
     *
     * @param base target path without an extension
     */
    fun write(bitmap: Bitmap, base: File): SavedImageFile? {
        val hasAlpha = bitmap.hasAlpha()
        val target = File(base.parentFile, base.name + if (hasAlpha) ".png" else ".jpg")
        val written = runCatching {
            target.outputStream().use { out ->
                bitmap.compress(
                    if (hasAlpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                    86,
                    out
                )
            }
        }.isSuccess
        if (!written || !target.exists() || target.length() == 0L) {
            runCatching { target.delete() }
            return null
        }
        return SavedImageFile(target.absolutePath, bitmap.width, bitmap.height)
    }

    /**
     * Decodes [bytes] with sampling, scales it, and saves it beside [base].
     *
     * Returns null for anything unreadable or too small to be an illustration, so a broken image
     * in a book never fails the import.
     */
    fun decodeAndSave(
        bytes: ByteArray,
        base: File,
        minEdge: Int = MIN_EDGE,
        maxEdge: Int = MAX_EDGE
    ): SavedImageFile? {
        if (bytes.size < 512) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth < minEdge || bounds.outHeight < minEdge) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxEdge)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }
            .getOrNull() ?: return null
        return try {
            val scaled = downscale(bitmap, maxEdge)
            val saved = write(scaled, base)
            if (scaled !== bitmap) scaled.recycle()
            saved
        } finally {
            bitmap.recycle()
        }
    }
}

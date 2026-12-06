package id.gerry.gbook

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache

/**
 * Shared cover-image loader: downsampled decoding plus a bounded cache.
 *
 * ## Why this exists
 *
 * Covers used to be decoded with a bare `BitmapFactory.decodeFile(path)` in three separate
 * places — the library tile, the share card, and the playback notification. That has two costs:
 *
 *  1. **Memory.** An EPUB cover is typically 1600x2400 or larger. At ARGB_8888 that is
 *     ~15 MB *per cover*. The library grid holds every tile's bitmap alive at once (the
 *     `remember(book.coverPath)` in [id.gerry.gbook.ui.library.Cover]), so scrolling a shelf of
 *     books could hold well over 100 MB of bitmap data for images that are displayed at
 *     roughly a tenth of that size. This is the app's single largest memory consumer, and it is
 *     also the one that never shrinks on its own.
 *  2. **Speed.** Decoding a full-resolution PNG/JPEG on the UI thread is slow enough to be
 *     visible as a stutter when a tile scrolls into view, and it was happening on the main
 *     thread inside a composition.
 *
 * ## The fix
 *
 * - **Downsample at decode time.** `inSampleSize` is computed from the requested target size, so
 *   a tile asks for a ~256 px bitmap and gets one, instead of a 1600 px original. The saving is
 *   roughly linear in each dimension: a 6x downsample is ~36x less memory.
 * - **Cache by (path, target size).** An [LruCache] keyed on both, so the same cover at two
 *   different sizes (a grid tile and a share card) does not collide, and the cache is bounded by
 *   *bytes* rather than by entry count.
 *
 * The cache size is a fraction of the app's available heap, capped so a low-memory device is not
 * squeezed.
 */
internal object CoverImageLoader {

    /**
     * Bound on the bitmap cache, as a fraction of the app's heap.
     *
     * Covers are the biggest thing this app holds, but they are also fully reconstructible from
     * disk, so the cache is allowed to be generous. One eighth of the heap is a good balance:
     * enough to keep a whole shelf of covers resident (no re-decode while scrolling), small
     * enough to leave the heap room for the book text and the TTS engine.
     */
    private const val CACHE_FRACTION = 8

    /** Fallback when the heap size cannot be read. 32 MB is a safe floor for any modern phone. */
    private const val FALLBACK_CACHE_BYTES = 32L * 1024 * 1024

    /** Upper bound on the cache, so a large-heap device cannot balloon the footprint. */
    private const val MAX_CACHE_BYTES = 64L * 1024 * 1024

    /**
     * The decoded-bitmap cache.
     *
     * Keyed on "path|targetWidth" so the same cover can coexist at two sizes. The value is
     * `Bitmap` and the size is measured in bytes, so an eviction actually frees the pixels.
     */
    private val cache: LruCache<String, Bitmap> by lazy {
        val maxKb = runCatching {
            val heapBytes = Runtime.getRuntime().maxMemory()
            (heapBytes / CACHE_FRACTION).coerceIn(1L, MAX_CACHE_BYTES) / 1024L
        }.getOrDefault(FALLBACK_CACHE_BYTES / 1024L)
        object : LruCache<String, Bitmap>(maxKb.toInt()) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    /**
     * Loads a cover, downsampled to roughly [targetWidth] px wide.
     *
     * @param path cover file path, or null
     * @param targetWidth the width the bitmap will actually be drawn at, in pixels. Pass 0 for
     *   "full size" — used by the share card, which rasterises at 1080 px.
     * @return the decoded bitmap, or null if there is no cover or it cannot be decoded
     */
    fun load(path: String?, targetWidth: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        val key = "$path|$targetWidth"
        cache.get(key)?.let { return it }

        val decoded = runCatching { decodeSampled(path, targetWidth) }.getOrNull() ?: return null
        cache.put(key, decoded)
        return decoded
    }

    /**
     * Decodes the file at a sample size that brings it close to [targetWidth] px wide.
     *
     * `inSampleSize` must be a power of two, so the requested width is halved until the decoded
     * image is within 2x of the target. That overshoot is intentional: sampling to exactly the
     * target would make the image look soft on a high-density screen.
     */
    private fun decodeSampled(path: String, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        if (targetWidth > 0) {
            while (bounds.outWidth / (sampleSize * 2) >= targetWidth) {
                sampleSize *= 2
            }
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            // Covers are opaque artwork; RGB_565 halves the memory again but would band the
            // gradients that dominate most covers, so ARGB_8888 is kept.
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    /** Drops every cached cover. Called when the system reports memory pressure. */
    fun clear() = cache.evictAll()
}

package id.gerry.gbook

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache

/**
 * Downsampled bitmap loading with a byte-bounded cache.
 *
 * Covers and inline illustrations have the same two problems, and they used to have separate,
 * slightly different answers. Decoding at full resolution is both slow and dangerous: an EPUB
 * cover is typically 1600x2400 (~15 MB at ARGB_8888) and a scanned plate can be larger still,
 * while both are drawn at a fraction of that size. A shelf of books or a chapter of plates could
 * therefore hold well over 100 MB of bitmap data for images the user sees at phone width.
 *
 * The fix is one class used twice:
 *
 *  - **downsample at decode time**, from the requested target width, so a tile asking for 256 px
 *    never materialises a 1600 px bitmap;
 *  - **cache by (path, target width)** in an [LruCache] measured in bytes, so eviction actually
 *    frees pixels and the same file can coexist at two sizes;
 *  - **bound the cache as a fraction of the heap**, so a low-memory device is not squeezed and a
 *    large-heap device cannot balloon.
 *
 * Two instances exist because the two workloads have different lifetimes: covers stay resident
 * for a whole library scroll, while illustrations are only needed around the visible page.
 */
internal class SampledBitmapLoader(
    private val cacheFraction: Int,
    private val maxCacheBytes: Long,
    private val fallbackCacheBytes: Long
) {
    private val cache: LruCache<String, Bitmap> by lazy {
        val maxKb = runCatching {
            val heapBytes = Runtime.getRuntime().maxMemory()
            (heapBytes / cacheFraction).coerceIn(1L, maxCacheBytes) / 1024L
        }.getOrDefault(fallbackCacheBytes / 1024L)
        object : LruCache<String, Bitmap>(maxKb.toInt()) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    /**
     * Loads a bitmap, downsampled to roughly [targetWidth] px wide.
     *
     * @param targetWidth the width the bitmap will actually be drawn at, in pixels. Pass 0 for
     *   "full size" — used by the share card, which rasterises at 1080 px.
     */
    fun load(path: String?, targetWidth: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        val key = "$path|$targetWidth"
        cache.get(key)?.let { return it }
        val decoded = runCatching { decodeSampled(path, targetWidth) }.getOrNull() ?: return null
        cache.put(key, decoded)
        return decoded
    }

    /** True when the bitmap is already resident, so a caller can avoid a background hop. */
    fun cached(path: String?, targetWidth: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        return cache.get("$path|$targetWidth")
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

        val sampleSize = ImageSampling.sampleSizeFor(bounds.outWidth, targetWidth)

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            // Artwork is opaque most of the time, but diagrams often carry transparency, so the
            // higher-fidelity configuration is kept rather than trading banding for memory.
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    fun clear() = cache.evictAll()
}

/** Covers: the library grid, the share cards and the playback notification. */
internal object CoverImageLoader {
    private val loader = SampledBitmapLoader(
        cacheFraction = 8,
        maxCacheBytes = 64L * 1024 * 1024,
        fallbackCacheBytes = 32L * 1024 * 1024
    )

    fun load(path: String?, targetWidth: Int): Bitmap? = loader.load(path, targetWidth)

    /** Returns an already-decoded cover without touching disk, for the first foreground notification. */
    fun cached(path: String?, targetWidth: Int): Bitmap? = loader.cached(path, targetWidth)

    fun clear() = loader.clear()
}

/**
 * Illustrations inside the reading flow.
 *
 * Deliberately a smaller cache than covers: a reader shows a handful of images at a time and the
 * page is what matters, so this must never compete with the text and the TTS engine for heap.
 */
internal object InlineImageLoader {
    private val loader = SampledBitmapLoader(
        cacheFraction = 10,
        maxCacheBytes = 48L * 1024 * 1024,
        fallbackCacheBytes = 24L * 1024 * 1024
    )

    fun load(path: String?, targetWidth: Int): Bitmap? = loader.load(path, targetWidth)

    fun cached(path: String?, targetWidth: Int): Bitmap? = loader.cached(path, targetWidth)

    fun clear() = loader.clear()
}

package id.gerry.gbook

/**
 * Character weights for the paragraphs of one book.
 *
 * Reading used to divide the book by the number of table-of-contents entries, so a long
 * Introduction stayed at `tocIndex / tocCount` for the whole time it was being read. The
 * weight of a paragraph is the number of characters actually extracted from it, which is the
 * only measure that treats a cover line and a fifty thousand character chapter honestly.
 *
 * The weights are computed once per book (at import, or in the one-time library pass) and
 * stored as a compact comma-separated list on [Book.charWeights]. Nothing in the scrolling
 * path reads a file, parses a document or allocates a collection: [fractionAt] is two array
 * reads and one division.
 *
 * A book with no extractable characters is not an error. Every paragraph then gets one
 * equal weight, so an image-only book still advances smoothly and never produces NaN.
 */
internal class ReadingWeights private constructor(
    val counts: IntArray,
    private val cumulative: LongArray,
    val total: Long
) {
    /** Cumulative characters read at [paragraph], plus the scrolled part of that paragraph. */
    fun fractionAt(paragraph: Int, scrollFraction: Float = 0f): Float {
        if (counts.isEmpty()) return 0f
        val index = paragraph.coerceIn(0, counts.lastIndex)
        val inside = scrollFraction.coerceIn(0f, 1f)
        if (total <= 0L) {
            // Image-only or whitespace-only books: equal spine blocks, no divide by zero.
            val step = 1f / counts.size
            return ((index + inside) * step).coerceIn(0f, 1f)
        }
        val read = cumulative[index] + (counts[index] * inside).toLong()
        return (read.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        val EMPTY: ReadingWeights = fromCounts(IntArray(0))

        /** Builds weights from the same paragraph split the reader displays. */
        fun fromText(text: String): ReadingWeights {
            val ranges = paragraphRanges(text)
            if (ranges.isEmpty()) return EMPTY
            return fromCounts(IntArray(ranges.size) { index ->
                val range = ranges[index]
                (range.last - range.first + 1).coerceAtLeast(0)
            })
        }

        fun fromCounts(values: IntArray): ReadingWeights {
            val cumulative = LongArray(values.size + 1)
            var running = 0L
            values.forEachIndexed { index, value ->
                cumulative[index] = running
                running += value.coerceAtLeast(0).toLong()
            }
            cumulative[values.size] = running
            return ReadingWeights(values, cumulative, running)
        }

        fun encode(weights: ReadingWeights): String =
            weights.counts.joinToString(",")

        /**
         * Decodes a saved weight string once per (string instance, paragraph count).
         *
         * The reader recomputes progress on every scroll frame, and progress needs these weights.
         * Splitting a several-thousand-entry CSV and allocating two arrays on each of those frames
         * was a measurable 120 Hz cost. [Book] copies keep the same String reference, so identity
         * is a safe, O(1) cache key; a changed value or a different book misses and recomputes.
         */
        private class DecodeKey(val encoded: String, val paragraphCount: Int) {
            override fun equals(other: Any?): Boolean =
                other is DecodeKey && encoded === other.encoded && paragraphCount == other.paragraphCount

            override fun hashCode(): Int = 31 * System.identityHashCode(encoded) + paragraphCount
        }

        private val decodeCache = object : java.util.LinkedHashMap<DecodeKey, Any>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<DecodeKey, Any>): Boolean =
                size > 8
        }

        /** Returns null for legacy or corrupt values; the caller then falls back safely. */
        fun decode(encoded: String?, paragraphCount: Int): ReadingWeights? {
            if (encoded.isNullOrBlank() || paragraphCount <= 0) return null
            val key = DecodeKey(encoded, paragraphCount)
            synchronized(decodeCache) {
                decodeCache[key]?.let { return it as? ReadingWeights }
            }
            val parts = encoded.split(',')
            val decoded = if (parts.size != paragraphCount) {
                null
            } else {
                val values = IntArray(paragraphCount)
                var valid = true
                for (index in parts.indices) {
                    val value = parts[index].trim().toIntOrNull()
                    if (value == null) {
                        valid = false
                        break
                    }
                    values[index] = value.coerceAtLeast(0)
                }
                if (valid) fromCounts(values) else null
            }
            synchronized(decodeCache) {
                decodeCache[key] = decoded ?: INVALID
            }
            return decoded
        }

        /** Sentinel so a corrupt weight string is not re-parsed on every frame either. */
        private val INVALID = Any()
    }
}

/** Cached weights for this book, or null when an old/book-less record needs a fallback. */
internal fun Book.readingWeights(paragraphCount: Int = bookParagraphCount()): ReadingWeights? =
    ReadingWeights.decode(charWeights, paragraphCount)

private fun Book.bookParagraphCount(): Int = paragraphCount

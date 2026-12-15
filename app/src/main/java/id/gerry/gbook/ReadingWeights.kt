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

        /** Returns null for legacy or corrupt values; the caller then falls back safely. */
        fun decode(encoded: String?, paragraphCount: Int): ReadingWeights? {
            if (encoded.isNullOrBlank() || paragraphCount <= 0) return null
            val parts = encoded.split(',')
            if (parts.size != paragraphCount) return null
            val values = IntArray(paragraphCount)
            for (index in parts.indices) {
                values[index] = parts[index].trim().toIntOrNull()?.coerceAtLeast(0) ?: return null
            }
            return fromCounts(values)
        }
    }
}

/** Cached weights for this book, or null when an old/book-less record needs a fallback. */
internal fun Book.readingWeights(paragraphCount: Int = bookParagraphCount()): ReadingWeights? =
    ReadingWeights.decode(charWeights, paragraphCount)

private fun Book.bookParagraphCount(): Int = paragraphCount

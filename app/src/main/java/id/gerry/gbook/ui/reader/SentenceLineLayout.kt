package id.gerry.gbook.ui.reader

/**
 * One paragraph rendered as one sentence per line.
 *
 * The reading page used to draw a paragraph as a single flowing block, so the TTS highlight could
 * begin in the middle of a line, or even at the right edge, whenever a sentence followed another
 * one inline. That made the highlight look arbitrary and made it hard to follow with the voice.
 * Here every sentence starts on its own line instead, so the spoken sentence always begins at the
 * left margin no matter which font size, weight or spacing is selected.
 *
 * The paragraph text itself is never rewritten. This class holds the *display* string (the same
 * characters with a hard line break between sentences) plus both offset mappings, because every
 * other part of the reader — TTS sentence ranges, free-form selection, share quotes, the progress
 * model — addresses characters in the original paragraph. Keeping the mapping here means those
 * parts do not need to know that a line break was inserted.
 *
 * Offsets inside a sentence map one to one (the sentence's characters are copied verbatim). The
 * whitespace between two sentences is dropped from the display string; it maps to the end of the
 * sentence before it, and the inserted line break maps back to the start of the sentence after it.
 */
internal class SentenceLineLayout private constructor(
    /** The text actually handed to Compose: sentences separated by hard line breaks. */
    val text: String,
    private val originalToDisplay: IntArray,
    private val displayToOriginal: IntArray
) {
    val length: Int get() = text.length

    /** Display offset for a character in the original paragraph. */
    fun displayOffset(original: Int): Int =
        originalToDisplay[original.coerceIn(0, originalToDisplay.lastIndex)]

    /** Original paragraph offset for a character in the display text. */
    fun originalOffset(display: Int): Int =
        displayToOriginal[display.coerceIn(0, displayToOriginal.lastIndex)]

    /**
     * The display range covering the original range [start, endExclusive).
     *
     * Returns null for an empty range, which is what a caller should treat as "nothing to style".
     */
    fun displayRange(start: Int, endExclusive: Int): IntRange? {
        val from = displayOffset(start)
        val to = displayOffset(endExclusive.coerceAtLeast(start))
        return if (to > from) from until to else null
    }

    companion object {
        /**
         * Builds the one-sentence-per-line view of [paragraph].
         *
         * [sentences] are the paragraph's sentence ranges in the original text, in order. When a
         * paragraph has no sentences (a heading with no terminal punctuation, a fragment) the text
         * is returned unchanged, so nothing is ever lost from the page.
         */
        fun of(paragraph: String, sentences: List<IntRange>): SentenceLineLayout {
            if (paragraph.isEmpty() || sentences.isEmpty()) return plain(paragraph)

            val builder = StringBuilder(paragraph.length + sentences.size)
            val toDisplay = IntArray(paragraph.length + 1)
            val toOriginal = ArrayList<Int>(paragraph.length + sentences.size)
            var cursor = 0
            var emitted = false

            for (range in sentences) {
                val start = range.first.coerceIn(cursor, paragraph.length)
                val end = (range.last + 1).coerceIn(start, paragraph.length)
                if (end <= start) continue

                if (!emitted) {
                    // Anything before the first sentence is kept verbatim so no character of the
                    // paragraph can disappear from the page.
                    for (offset in 0 until start) {
                        toDisplay[offset] = builder.length
                        toOriginal.add(offset)
                        builder.append(paragraph[offset])
                    }
                } else {
                    // The whitespace between two sentences becomes the line break. It has no
                    // display position of its own, so it maps to the end of the previous line.
                    for (offset in cursor until start) toDisplay[offset] = builder.length
                    toOriginal.add(start)
                    builder.append('\n')
                }

                for (offset in start until end) {
                    toDisplay[offset] = builder.length
                    toOriginal.add(offset)
                    builder.append(paragraph[offset])
                }
                cursor = end
                emitted = true
            }

            for (offset in cursor..paragraph.length) toDisplay[offset] = builder.length
            toOriginal.add(paragraph.length)

            return SentenceLineLayout(builder.toString(), toDisplay, toOriginal.toIntArray())
        }

        private fun plain(paragraph: String): SentenceLineLayout {
            val identity = IntArray(paragraph.length + 1) { it }
            return SentenceLineLayout(paragraph, identity, identity.copyOf())
        }
    }
}

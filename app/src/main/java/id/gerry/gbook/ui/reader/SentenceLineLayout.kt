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
 * Offsets inside a sentence map one to one (the sentence's characters are copied verbatim, except
 * for whitespace runs, see below). The whitespace between two sentences is dropped from the
 * display string; it maps to the end of the sentence before it, and the inserted line break maps
 * back to the start of the sentence after it.
 *
 * Line breaks that arrive *inside* a sentence are a different case. TXT and EPUB files are often
 * hard-wrapped at a fixed column, and some exporters leave the source newline in the text. If that
 * newline were copied into the display string, the page would break the line exactly where the
 * file happened to wrap. `Mrs.\nMacauley` is the visible symptom: the tokenizer correctly keeps it
 * as one sentence, yet the page still shows `Mrs.` alone on a line. Every whitespace run inside a
 * sentence therefore collapses to one ordinary space, so the paragraph reads as continuous prose
 * and only wraps where the screen runs out of width.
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
         * is laid out as one flowing block, so nothing is ever lost from the page.
         */
        fun of(paragraph: String, sentences: List<IntRange>): SentenceLineLayout {
            if (paragraph.isEmpty()) return plain(paragraph)
            if (sentences.isEmpty()) return plain(paragraph)

            val builder = StringBuilder(paragraph.length + sentences.size)
            val toDisplay = IntArray(paragraph.length + 1)
            val toOriginal = ArrayList<Int>(paragraph.length + sentences.size)
            var cursor = 0
            var emitted = false

            for (range in sentences) {
                val start = range.first.coerceIn(cursor, paragraph.length)
                val end = (range.last + 1).coerceIn(start, paragraph.length)
                if (end <= start) continue

                if (emitted) {
                    // The whitespace between two sentences becomes the line break. It has no
                    // display position of its own, so it maps to the end of the previous line.
                    for (offset in cursor until start) toDisplay[offset] = builder.length
                    toOriginal.add(start)
                    builder.append('\n')
                }

                // Anything before the first sentence is kept so no character of the paragraph can
                // disappear from the page. Prefix and sentence body both flow as running text.
                appendFlow(
                    paragraph = paragraph,
                    from = if (emitted) start else 0,
                    toExclusive = end,
                    builder = builder,
                    toDisplay = toDisplay,
                    toOriginal = toOriginal
                )
                cursor = end
                emitted = true
            }

            for (offset in cursor..paragraph.length) toDisplay[offset] = builder.length
            toOriginal.add(paragraph.length)

            return SentenceLineLayout(builder.toString(), toDisplay, toOriginal.toIntArray())
        }

        /**
         * Appends `paragraph[from, toExclusive)` to [builder], collapsing every whitespace run into
         * a single space and recording the offset mapping as it goes.
         *
         * Non-whitespace characters are copied exactly, so the page still shows the author's
         * punctuation and case. A run that starts the string is an indent and is dropped, which
         * keeps a line from opening with a stray space.
         */
        private fun appendFlow(
            paragraph: String,
            from: Int,
            toExclusive: Int,
            builder: StringBuilder,
            toDisplay: IntArray,
            toOriginal: MutableList<Int>
        ) {
            var index = from
            while (index < toExclusive) {
                val char = paragraph[index]
                if (!TextSentences.isSoftWhitespace(char)) {
                    toDisplay[index] = builder.length
                    toOriginal.add(index)
                    builder.append(char)
                    index++
                    continue
                }
                var next = index
                while (next < toExclusive && TextSentences.isSoftWhitespace(paragraph[next])) next++
                val spaceAt = builder.length
                for (offset in index until next) toDisplay[offset] = spaceAt
                if (spaceAt > 0) {
                    toOriginal.add(index)
                    builder.append(' ')
                }
                index = next
            }
        }

        /** One flowing block with no sentence structure to enforce. */
        private fun plain(paragraph: String): SentenceLineLayout {
            if (paragraph.isEmpty()) {
                return SentenceLineLayout("", intArrayOf(0), intArrayOf(0))
            }
            val builder = StringBuilder(paragraph.length)
            val toDisplay = IntArray(paragraph.length + 1)
            val toOriginal = ArrayList<Int>(paragraph.length + 1)
            appendFlow(paragraph, 0, paragraph.length, builder, toDisplay, toOriginal)
            toDisplay[paragraph.length] = builder.length
            toOriginal.add(paragraph.length)
            return SentenceLineLayout(builder.toString(), toDisplay, toOriginal.toIntArray())
        }
    }
}

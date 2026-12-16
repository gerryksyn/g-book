package id.gerry.gbook.ui.reader

/**
 * Sentence-level quote selection (v1.4.5).
 *
 * A quote is a contiguous range of global sentence indexes from [SentenceIndex], the same list
 * the one-sentence-per-line page and the TTS reader use. There are no cursors and no character
 * offsets: a long-press selects one sentence, and every later tap on a sentence expands, trims
 * or shrinks the range with one rule. Because the page lays every sentence out on its own line,
 * the highlight always covers whole lines.
 *
 * The range is normalised on construction ([start] is never after [end]), so the highlighter,
 * the live word count, Copy and Share all read the same value and can never disagree.
 *
 * Everything in this file is pure Kotlin so the state machine is exercised by JVM unit tests.
 */

/** A contiguous quote over global sentence indexes, inclusive on both ends. */
internal data class SentenceSelection(val start: Int, val end: Int) {
    init {
        require(start >= 0 && end >= start) { "Invalid sentence selection $start..$end" }
    }

    val isValid: Boolean get() = start >= 0 && end >= start

    /** Inclusive range, ready for a direct loop. */
    val range: IntRange get() = start..end

    val sentenceCount: Int get() = end - start + 1

    /** The only selected sentence: a tap on it leaves quote mode. */
    val isSingle: Boolean get() = start == end
}

internal object SentenceSelectionMath {

    /**
     * Resolves a sentence tap against the current selection. Returns the next selection, or null
     * when quote mode should close.
     *
     *  - tapping the single selected sentence closes quote mode; tapping a different sentence
     *    while only one is selected extends the range to include it;
     *  - tapping after [current].end expands the end to that sentence;
     *  - tapping before [current].start expands the start to that sentence;
     *  - tapping [current].start (or [current].end) while the range spans more than one sentence
     *    shrinks that boundary by one;
     *  - tapping strictly inside the range moves the nearer boundary to that sentence.
     */
    fun tap(current: SentenceSelection, tapped: Int): SentenceSelection? {
        if (!current.isValid) return null
        if (tapped < 0) return current
        if (current.start == current.end) {
            if (tapped == current.start) return null
            // A single selected sentence is still a range: tapping beyond either end extends it
            // instead of starting a brand-new selection somewhere else.
            return if (tapped < current.start) {
                SentenceSelection(tapped, current.end)
            } else {
                SentenceSelection(current.start, tapped)
            }
        }
        return when {
            tapped > current.end -> SentenceSelection(current.start, tapped)
            tapped < current.start -> SentenceSelection(tapped, current.end)
            tapped == current.start -> SentenceSelection(current.start + 1, current.end)
            tapped == current.end -> SentenceSelection(current.start, current.end - 1)
            else -> {
                val startDistance = tapped - current.start
                val endDistance = current.end - tapped
                if (startDistance <= endDistance) SentenceSelection(tapped, current.end)
                else SentenceSelection(current.start, tapped)
            }
        }
    }

    /** Only the sentences of [selection] that belong to paragraph [paragraphSentenceRange]. */
    fun paragraphRange(selection: SentenceSelection, paragraphSentenceRange: IntRange): IntRange? {
        if (!selection.isValid || paragraphSentenceRange.isEmpty()) return null
        val from = maxOf(selection.start, paragraphSentenceRange.first)
        val to = minOf(selection.end, paragraphSentenceRange.last)
        return if (from <= to) from..to else null
    }

    /**
     * Quote text for [selection], or an empty string when the selection no longer addresses the
     * sentence index (for example after the reader moved to another book).
     *
     * Sentences inside one paragraph are joined with a single space; a sentence that starts a
     * different paragraph is separated by a blank line (`\n\n`). Scene breaks are not in the
     * sentence index, so they never appear and never break the paragraph rule.
     */
    fun quote(selection: SentenceSelection, sentences: SentenceIndex): String {
        if (!selection.isValid || sentences.size == 0) return ""
        // A selection made in another book (or before the text was replaced) must not silently
        // address a sentence at the same index in the new index.
        if (selection.start !in 0 until sentences.size ||
            selection.end !in selection.start until sentences.size
        ) return ""
        val from = selection.start
        val to = selection.end
        val builder = StringBuilder()
        var lastParagraph = -1
        for (index in from..to) {
            val sentence = sentences.sentences[index]
            val clean = sentence.text.trim()
            if (clean.isEmpty()) continue
            if (lastParagraph >= 0) {
                builder.append(if (sentence.paraIndex == lastParagraph) ' ' else '\n')
                if (sentence.paraIndex != lastParagraph) builder.append('\n')
            }
            builder.append(clean)
            lastParagraph = sentence.paraIndex
        }
        return builder.toString()
    }

    /** Exact word count of a quote, with no regex or collection allocation. */
    fun countWords(text: String): Int {
        var count = 0
        var inWord = false
        var index = 0
        while (index < text.length) {
            val whitespace = TextSentences.isSoftWhitespace(text[index])
            if (whitespace && inWord) {
                count++
                inWord = false
            } else if (!whitespace) {
                inWord = true
            }
            index++
        }
        if (inWord) count++
        return count
    }
}

/** Convenience entry points matching the names used across the reader and tests. */
internal fun sentenceQuote(selection: SentenceSelection, sentences: SentenceIndex): String =
    SentenceSelectionMath.quote(selection, sentences)

internal fun countWords(text: String): Int = SentenceSelectionMath.countWords(text)

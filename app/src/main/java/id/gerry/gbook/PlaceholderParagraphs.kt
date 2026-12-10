package id.gerry.gbook

/**
 * Placeholder text that an EPUB converter leaves behind where a decorative image used to be.
 *
 * ## Where the literal "Unknown" came from
 *
 * Two converter habits produced it, and both ended up as ordinary body paragraphs:
 *
 *  1. A decorative divider or ornament carries no description, so the converter writes
 *     `<img alt="Unknown" src="Images/divider.png"/>`. Anything that reads `alt` as content
 *     (a caption pass, a text-only renderer, an older extraction path) then emits the word.
 *  2. The same divider is wrapped in SVG, and the wrapper carries `<title>Unknown</title>` or
 *     `<desc>Unknown</desc>`. Those elements are not inside `<head>`, so the HTML-to-text pass
 *     rendered them as a paragraph sitting directly above or below the chapter heading, which
 *     is exactly where the reader and TTS reported it.
 *
 * The HTML pass now drops `<title>` and `<desc>` everywhere (see `prepareHtml`), and image alt
 * text is sanitised on the way in (see [EpubImages]). This object is the second net: it decides
 * whether a paragraph carries no readable information at all, so extraction can skip it and a
 * library imported before the fix can be cleaned in place.
 *
 * ## Why the match is deliberately narrow
 *
 * Only a paragraph that is *entirely* placeholder text is dropped. "The unknown soldier" and
 * "Unknown to me, she left" are real prose and stay. The word has to stand alone, optionally
 * wrapped in brackets or trailing punctuation, optionally with a placeholder noun next to it
 * ("Unknown image"), or be nothing but an image filename.
 */
internal object PlaceholderParagraphs {

    /**
     * Words a converter writes when it has no description to offer. Compared case-insensitively
     * against a whole paragraph, or against every word of a short paragraph.
     */
    private val PLACEHOLDER_WORDS = setOf(
        "unknown", "undefined", "null",
        "image", "img", "picture", "photo", "photograph", "illustration",
        "figure", "fig", "graphic", "artwork", "untitled",
        "no image", "image not available", "missing image", "image unavailable",
        "decorative image", "no description"
    )

    /** A bare filename such as `divider.png`, which is a path rather than a sentence. */
    private val IMAGE_FILE = Regex(
        "^\\S+\\.(?:jpe?g|png|gif|webp|bmp|svg|tiff?)$",
        RegexOption.IGNORE_CASE
    )

    /** Brackets and quotes a converter wraps a placeholder in: `[Unknown]`, “Unknown”. */
    private const val EDGES = " \t\u00A0[](){}<>\"'“”‘’«».,;:!?*_"
    private const val WORD_EDGES = ".,;:!?*_-"

    /** Length of the longest entry in [PLACEHOLDER_WORDS], plus room for punctuation. */
    private val LONGEST_PLACEHOLDER = PLACEHOLDER_WORDS.maxOf { it.length } + 4

    /**
     * True when [value] is nothing but placeholder text.
     *
     * A blank string is not a placeholder: blank paragraphs never reach the text pipeline, and
     * callers that ask about an empty description want to keep it empty rather than "fix" it.
     */
    fun isPlaceholder(value: String?): Boolean {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val text = raw.trim { it in EDGES }.lowercase()
        if (text.isEmpty()) return false
        if (text in PLACEHOLDER_WORDS) return true
        if (IMAGE_FILE.matches(text)) return true
        // Fast path: a fallback is a short stack of words. Checking the length first keeps a
        // whole library import from splitting every real paragraph into words to answer no.
        if (text.length > LONGEST_PLACEHOLDER) return false
        // "Unknown image", "image unknown", "Illustration." — short stacks of placeholder words.
        val words = text.split(WHITESPACE)
        if (words.size > 3) return false
        return words.all { it.trim { char -> char in WORD_EDGES } in PLACEHOLDER_WORDS }
    }

    /** A description safe to store and to announce: the authored one, or nothing at all. */
    fun sanitizeAlt(value: String?): String {
        val raw = value?.trim().orEmpty()
        return if (isPlaceholder(raw)) "" else raw
    }

    /**
     * The result of [clean]: rewritten text plus a map from every old paragraph index onto the
     * paragraph that took its place, so chapter boundaries, illustrations and the saved reading
     * position keep pointing at the same words.
     */
    internal class CleanedText(
        val text: String,
        private val indexMap: IntArray,
        /** How many paragraphs were dropped. Zero means the text was left untouched. */
        val removed: Int
    ) {
        /** Paragraph count before the cleanup, which is the index space of [index]'s argument. */
        val paragraphs: Int get() = indexMap.size

        /** New index for an old paragraph index, clamped into the surviving range. */
        fun index(old: Int): Int {
            if (indexMap.isEmpty()) return 0
            return indexMap.getOrElse(old) { indexMap.last() }.coerceIn(0, indexMap.last())
        }
    }

    /**
     * Rebuilds [rawText] without its placeholder paragraphs.
     *
     * Paragraphs are rejoined with a blank line, which is how the importer already wrote them,
     * so the surviving paragraphs keep their own internal line wrapping and no two neighbours
     * merge into one. When nothing is a placeholder the original string is returned unchanged
     * and every index maps onto itself, which makes a repeated migration a no-op.
     */
    fun clean(rawText: String): CleanedText {
        val ranges = paragraphRanges(rawText)
        if (ranges.isEmpty()) return CleanedText(rawText, IntArray(0), 0)
        val paragraphs = ranges.map { rawText.substring(it) }
        val keep = ArrayList<Int>(paragraphs.size)
        paragraphs.forEachIndexed { index, paragraph ->
            if (!isPlaceholder(paragraph)) keep += index
        }
        val removed = paragraphs.size - keep.size
        // Dropping everything would leave a book with no text at all; leave it alone instead.
        if (removed == 0 || keep.isEmpty()) {
            return CleanedText(rawText, IntArray(paragraphs.size) { it }, 0)
        }
        val indexMap = IntArray(paragraphs.size)
        var next = 0
        for (index in paragraphs.indices) {
            if (next < keep.size && keep[next] == index) {
                indexMap[index] = next
                next++
            } else {
                // A dropped paragraph points at the paragraph that follows it, which is where
                // the decoration sat.
                indexMap[index] = next.coerceAtMost(keep.lastIndex)
            }
        }
        val text = keep.joinToString("\n\n") { paragraphs[it] }
        return CleanedText(text, indexMap, removed)
    }

    private val WHITESPACE = Regex("\\s+")
}

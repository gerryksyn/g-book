package id.gerry.gbook

/**
 * Repairs the stored text of a book imported by an older extractor.
 *
 * Two things survived that the current importer no longer produces:
 *
 *  1. **Object replacement characters.** The old markup pass handed XHTML to `Html.fromHtml`,
 *     which writes U+FFFC wherever an `<img>` had no text. The character is invisible in the
 *     reader but it is a character all the same: it lands in a sentence, splits it oddly for TTS
 *     and shows up as a box in some fonts.
 *  2. **A heading printed twice.** Standard Ebooks front matter emits its section title twice, so
 *     "Imprint" appeared as two consecutive paragraphs.
 *
 * Both are removed here, and the map that is returned lets the caller keep the reading position,
 * the chapter boundaries and the illustration anchors pointing at the words they pointed at
 * before. A book with nothing to repair comes back unchanged, which also makes an interrupted
 * migration safe to repeat.
 */
internal object TextCleanup {

    /**
     * Cleans [rawText], treating every index in [sectionStarts] as the beginning of a section.
     *
     * The section starts matter for the duplicate heading rule: a repeated title is only dropped
     * near the top of a section, so a line of dialogue that happens to repeat is left alone.
     */
    /**
     * Cleans [rawText], treating every index in [sectionStarts] as the beginning of a section.
     *
     * The section starts matter for the duplicate heading rule: a repeated title is only dropped
     * near the top of a section, so a line of dialogue that happens to repeat is left alone.
     */
    fun clean(rawText: String, sectionStarts: Set<Int>): RemappedText {
        val hadObjects = rawText.indexOf(EpubText.OBJECT_REPLACEMENT) >= 0
        // Paragraphs are measured on the text as it stands, because that is the index space the
        // saved reading position and the chapter boundaries were written in. Measuring after the
        // characters were removed would shift every index behind them.
        val ranges = paragraphRanges(rawText)
        if (ranges.isEmpty()) return RemappedText.unchanged(rawText, 0)

        val paragraphs = ranges.map { range ->
            val paragraph = rawText.substring(range)
            if (hadObjects) EpubText.stripObjectReplacement(paragraph).trim() else paragraph
        }

        val dropped = HashSet<Int>(4)
        paragraphs.forEachIndexed { index, paragraph -> if (paragraph.isBlank()) dropped += index }
        EpubText.duplicateHeadingIndexes(paragraphs, sectionStarts).forEach { dropped += it }

        val keep = paragraphs.indices.filter { it !in dropped }
        // Dropping everything would leave a book with no text at all; leave it alone instead.
        if (keep.isEmpty()) return RemappedText.unchanged(rawText, paragraphs.size)
        // The characters were removed but no paragraph disappeared, so the text still changed.
        if (dropped.isEmpty() && !hadObjects) return RemappedText.unchanged(rawText, paragraphs.size)

        return RemappedText.keeping(
            text = keep.joinToString(PARAGRAPH_BREAK) { paragraphs[it] },
            oldParagraphs = paragraphs.size,
            kept = keep,
            removed = dropped.size
        )
    }

    private const val PARAGRAPH_BREAK = "\n\n"
}

package id.gerry.gbook

/**
 * Repairs a table of contents that skipped the first roman-numbered chapter.
 *
 * Legacy single-file EPUBs often ship an NCX (or nav) that lists front matter and then starts at
 * "II", even though the body carries an unmistakable "I" heading between the front matter and
 * "II". Because the missing chapter has no nav entry, nothing else can point at it, and the
 * picker jumps straight from the title page to chapter two.
 *
 * The repair is deliberately narrow:
 *  - only runs when the authored TOC has a roman-numbered "II" and no chapter numbered 1;
 *  - only accepts a heading paragraph that is unmistakably the first chapter ("I", "I." or
 *    "Chapter I" / "Chapter 1"), never a stray numeral in prose;
 *  - only looks before "II" and never reuses a paragraph that already starts a chapter;
 *  - keeps the TOC's own depth so the inserted entry indents like its neighbours.
 *
 * Pure JVM code, so the reconciliation is covered by synthetic fixtures without an emulator.
 */
internal object EpubTocReconciliation {

    private val CHAPTER_NUMBER = Regex(
        "^(?:chapter|chap|ch)\\.?\\s*(\\d+|[ivxlcdm]+)\\b",
        RegexOption.IGNORE_CASE
    )
    private val CHAPTER_ONE = Regex("^(?:chapter|chap|ch)\\.?\\s*(?:i|1)$", RegexOption.IGNORE_CASE)

    /** Chapter number a TOC label carries: a bare roman numeral or "Chapter N" / "Chapter IV". */
    fun chapterNumber(title: String): Int? {
        val text = ChapterTitles.clean(title)
        if (text.isEmpty()) return null
        ChapterTitles.romanValueOrNull(text)?.let { return it }
        val match = CHAPTER_NUMBER.find(text) ?: return null
        val token = match.groupValues[1]
        return token.toIntOrNull() ?: ChapterTitles.romanValueOrNull(token)
    }

    /** True for a heading that can only be the opening chapter: "I", "I." or "Chapter I/1". */
    fun isFirstChapterHeading(text: String): Boolean {
        val cleaned = ChapterTitles.clean(text).trimEnd('.', ':', ' ')
        if (cleaned.isEmpty()) return false
        if (ChapterTitles.romanValueOrNull(cleaned) == 1) return true
        return CHAPTER_ONE.matches(cleaned)
    }

    /**
     * Returns [chapters] with a missing Chapter I inserted when the body proves it exists, or the
     * list unchanged when it does not.
     */
    fun reconcile(
        chapters: List<Chapter>,
        paragraphs: List<String>,
        headingIndexes: Collection<Int>
    ): List<Chapter> {
        if (chapters.isEmpty() || paragraphs.isEmpty()) return chapters
        val second = chapters
            .filter { chapterNumber(it.title) == 2 }
            .minByOrNull { it.startParagraph }
            ?: return chapters
        if (chapters.any { chapterNumber(it.title) == 1 }) return chapters

        val starts = chapters.mapTo(HashSet()) { it.startParagraph }
        val headings = headingIndexes.filterTo(HashSet()) { it in paragraphs.indices }
        val candidate = headings
            .filter { it < second.startParagraph && it !in starts && isFirstChapterHeading(paragraphs[it]) }
            .maxOrNull()
            ?: return chapters

        val title = ChapterTitles.clean(paragraphs[candidate]).trimEnd('.', ':', ' ')
        val inserted = Chapter(title, candidate, candidate, second.depth, "reconciled:1")
        val result = ArrayList<Chapter>(chapters.size + 1)
        var added = false
        chapters.forEach { chapter ->
            if (!added && chapter === second) {
                result += inserted
                added = true
            }
            result += chapter
        }
        if (!added) result += inserted
        return result
    }
}

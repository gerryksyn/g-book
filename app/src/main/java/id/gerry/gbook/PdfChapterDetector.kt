package id.gerry.gbook

/**
 * Chapter detection for PDFs that have no usable bookmark outline.
 *
 * A PDF without an outline gives no structural hints at all, so the only evidence left is a
 * paragraph that reads like a heading. This is deliberately conservative: a false chapter puts a
 * wrong name on a real position, which is worse than the reader's single "Beginning" chapter.
 * Only three shapes count:
 *
 *  - `Chapter 4`, `CHAPTER IV`, `Part Two: The Journey`
 *  - `4. The Old House` / `12: A Visit`
 *  - a short all-caps line such as `THE OLD HOUSE`
 *
 * A table of contents page is the trap: every chapter title appears there, in a burst, and none
 * of them is the chapter itself. A candidate is therefore only accepted when the paragraph after
 * it is real prose, which is never true inside a contents list.
 */
internal data class PdfChapterCandidate(
    val title: String,
    val paragraphStart: Int,
    val depth: Int = 0
)

internal object PdfChapterDetector {

    private val NUMBERED_HEADING = Regex(
        "^(?:chapter|chap|ch|part|section|book)\\s*\\.?\\s*(\\d+|[ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\\b[\\s:.-]*(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_NUMBER = Regex("^(\\d{1,3})[.:]\\s+([^\\d].{1,70})$")
    private val ALL_CAPS = Regex("^[A-Z][A-Z\\s:'-]{3,70}$")

    /**
     * Reads a heading out of a single line, or returns null.
     *
     * Shared with [PdfReflow] so the size-based heading test and the text-based one can never
     * disagree about what a chapter title looks like.
     */
    fun headingTitle(line: String): String? {
        val text = line.trim()
        if (text.isEmpty() || text.contains('\n')) return null
        NUMBERED_HEADING.find(text)?.let { match ->
            val number = match.groupValues[1]
            val rest = match.groupValues[2].trim()
            return if (rest.isBlank() || ChapterTitles.isPlaceholder(rest)) {
                "Chapter $number"
            } else {
                "$number: $rest"
            }
        }
        LEADING_NUMBER.find(text)?.let { return "${it.groupValues[1]}: ${it.groupValues[2].trim()}" }
        if (ALL_CAPS.matches(text) && !ChapterTitles.isPlaceholder(text)) return text
        return null
    }

    /**
     * Scans reflowed paragraphs for heading-shaped ones.
     *
     * @param paragraphs the book's paragraphs, in order
     * @return one candidate per distinct title, sorted by position
     */
    fun detect(paragraphs: List<String>): List<PdfChapterCandidate> {
        if (paragraphs.isEmpty()) return emptyList()
        val result = mutableListOf<PdfChapterCandidate>()
        val seen = HashSet<String>()
        for (index in paragraphs.indices) {
            val paragraph = paragraphs[index].trim()
            if (paragraph.length < 4 || paragraph.length > 90) continue
            val title = headingTitle(paragraph) ?: continue
            // Inside a contents list the next paragraphs are more contents entries, so the
            // search stops at the next heading-shaped paragraph. A real chapter reaches prose
            // before that happens, even when a short opening line comes first.
            val untilNextHeading = paragraphs.asSequence()
                .drop(index + 1)
                .filter { it.isNotBlank() }
                .takeWhile { headingTitle(it) == null }
                .take(3)
                .toList()
            if (untilNextHeading.none { it.length >= 120 }) continue
            val normalized = ChapterTitles.normalize(title, result.size)
            if (seen.add(normalized.lowercase())) {
                result += PdfChapterCandidate(normalized, index)
            }
        }
        return result
    }
}

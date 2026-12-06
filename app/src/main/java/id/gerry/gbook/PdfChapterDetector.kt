package id.gerry.gbook

/**
 * Chapter detection for PDFs that have no usable bookmark outline.
 *
 * PDFBox extracts a flat stream of text, so the only evidence of a chapter is a heading line.
 * This is deliberately conservative: a false chapter is worse than falling back to the reader's
 * synthetic map, because it puts a wrong name on a real position. Only three line shapes count:
 *
 *  - `Chapter 4`, `CHAPTER IV`, `Part Two: The Journey`
 *  - `4. The Old House` / `12: A Visit`
 *  - a short all-caps line such as `THE OLD HOUSE`
 *
 * Page boundaries are marked with [PAGE_MARKER] during extraction so a heading can be mapped to
 * the paragraph index the reader and every progress surface use.
 */
internal data class PdfChapterCandidate(
    val title: String,
    val paragraphStart: Int,
    val depth: Int = 0,
    val pageIndex: Int = 0
)

internal object PdfChapterDetector {

    const val PAGE_MARKER: String = "\u0001GBOOK_PAGE_BREAK\u0001"

    private val NUMBERED_HEADING = Regex(
        "^(?:chapter|chap|ch|part|section|book)\\s*\\.?\\s*(\\d+|[ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)\\b[\\s:.-]*(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_NUMBER = Regex("^(\\d{1,3})[.:]\\s+([^\\d].{1,70})$")
    private val ALL_CAPS = Regex("^[A-Z][A-Z\\s:'-]{3,70}$")

    fun splitPages(raw: String): List<String> = raw.split(PAGE_MARKER)

    /** Paragraph index at which each page begins, plus a final sentinel entry. */
    fun paragraphStarts(pages: List<String>): IntArray {
        val starts = IntArray(pages.size + 1)
        var running = 0
        pages.forEachIndexed { index, page ->
            starts[index] = running
            running += splitParagraphs(normalizeText(page)).size
        }
        starts[pages.size] = running
        return starts
    }

    /**
     * Finds one candidate per page at most. A contents page lists every chapter heading, so
     * taking more than one would create a burst of duplicate, zero-length chapters.
     */
    fun detect(pages: List<String>, starts: IntArray): List<PdfChapterCandidate> {
        val result = mutableListOf<PdfChapterCandidate>()
        for ((pageIndex, page) in pages.withIndex()) {
            // The first heading on a page is normally the running chapter head; anything later
            // on the same page is a subheading, which the bookmark path handles when present.
            val heading = page.lineSequence()
                .map { it.trim() }
                .firstOrNull { line -> line.length in 4..90 && titleFrom(line) != null }
                ?: continue
            val title = titleFrom(heading) ?: continue
            val offset = splitParagraphs(normalizeText(page.substring(0, page.indexOf(heading)))).size
            val paragraphStart = starts.getOrElse(pageIndex) { 0 } + offset
            val candidate = PdfChapterCandidate(
                title = ChapterTitles.normalize(title, result.size),
                paragraphStart = paragraphStart,
                pageIndex = pageIndex
            )
            // A repeated running header must not become a chapter of its own.
            if (result.none { it.title.equals(candidate.title, ignoreCase = true) }) {
                result += candidate
            }
        }
        return result
    }

    private fun titleFrom(line: String): String? {
        NUMBERED_HEADING.find(line)?.let { match ->
            val number = match.groupValues[1]
            val rest = match.groupValues[2].trim()
            return if (rest.isBlank() || ChapterTitles.isPlaceholder(rest)) {
                "Chapter $number"
            } else {
                "$number: $rest"
            }
        }
        LEADING_NUMBER.find(line)?.let { return "${it.groupValues[1]}: ${it.groupValues[2].trim()}" }
        if (ALL_CAPS.matches(line) && !ChapterTitles.isPlaceholder(line)) return line
        return null
    }
}

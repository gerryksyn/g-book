package id.gerry.gbook

/**
 * One chapter map shared by the reader, stats, and social sharing surfaces.
 * Real imported chapter boundaries are preferred; books without them use the same stable
 * synthetic 24-part map everywhere.
 */
internal data class ChapterProgress(
    val starts: IntArray,
    val labels: List<String>,
    val depths: IntArray,
    val navigationIds: List<String>
) {
    val count: Int get() = starts.size

    fun indexAt(paragraph: Int): Int {
        val target = paragraph.coerceAtLeast(0)
        var low = 0
        var high = starts.lastIndex
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (starts[middle] <= target) low = middle + 1 else high = middle - 1
        }
        return high.coerceIn(0, starts.lastIndex.coerceAtLeast(0))
    }

    fun numberAt(paragraph: Int): Int = indexAt(paragraph) + 1
    fun start(index: Int): Int = starts.getOrNull(index) ?: -1
    fun title(index: Int): String = labels.getOrElse(index) { "Chapter ${index + 1}" }
    fun depth(index: Int): Int = depths.getOrElse(index) { 0 }
    fun navigationId(index: Int): String = navigationIds.getOrElse(index) { "" }

    /** First later authored entry that advances the text position, or the end of the book. */
    fun endExclusive(index: Int, paragraphCount: Int): Int {
        val start = start(index).coerceAtLeast(0)
        return ((index + 1) until count)
            .firstNotNullOfOrNull { later -> starts[later].takeIf { it > start } }
            ?: paragraphCount.coerceAtLeast(start + 1)
    }
}

/**
 * Complete reading position consumed by every progress/stat surface.
 * Percentage uses the full authored navigation hierarchy. Every selectable main chapter and
 * nested subsection contributes one equal step; movement inside the active entry is interpolated
 * to the next distinct TOC target. This keeps chapter totals, chapter index and overall percentage
 * synchronized everywhere, even when a parent and its first child point at the same paragraph.
 */
internal data class ReadingProgress(
    val paragraph: Int,
    val paragraphCount: Int,
    val fraction: Float,
    val percent: Int,
    val chapterIndex: Int,
    val chapterNumber: Int,
    val chapterCount: Int,
    val chapterTitle: String
)

/**
 * Paragraph count to trust when doing progress maths.
 *
 * `Book.paragraphCount` was added after the first releases, so books imported by those builds
 * carry the default of 1. Feeding 1 into the chapter map collapses the whole book to a single
 * chapter, which is what made Stats and the share cards report "Chapter 1 of 1" for books the
 * reader was clearly partway through. When the recorded count is unusable we fall back to the
 * extent of the chapter map, which the EPUB parser always populated.
 *
 * This is a read-time repair only: nothing is persisted, and a book that genuinely has one
 * paragraph still resolves to 1 because its chapter map is empty or degenerate.
 */
internal fun effectiveParagraphCount(book: Book, declared: Int = book.paragraphCount): Int {
    val safe = declared.coerceAtLeast(1)
    if (safe > 1) return safe
    val fromChapters = book.chapters
        .maxOfOrNull { it.endParagraph.coerceAtLeast(it.startParagraph) + 1 }
        ?: 0
    return maxOf(fromChapters, book.currentParagraph + 1, 1)
}

internal fun readingProgress(
    book: Book,
    currentParagraph: Int = book.currentParagraph,
    paragraphCount: Int = book.paragraphCount,
    finished: Boolean = book.finished
): ReadingProgress {
    val safeCount = effectiveParagraphCount(book, paragraphCount)
    val paragraph = currentParagraph.coerceIn(0, safeCount - 1)
    val chapters = chapterProgress(book, safeCount)
    val preferredChapter = book.currentChapterId
        ?.let { id -> chapters.navigationIds.indexOf(id).takeIf { it >= 0 } }
        ?.takeIf { chapters.start(it) == paragraph }
    val chapterIndex = preferredChapter ?: chapters.indexAt(paragraph)
    val chapterStart = chapters.start(chapterIndex).coerceAtLeast(0)
    val chapterEndExclusive = chapters.endExclusive(chapterIndex, safeCount)
    val localDenominator = (chapterEndExclusive - chapterStart).coerceAtLeast(1)
    val localFraction = ((paragraph - chapterStart).coerceAtLeast(0).toFloat() / localDenominator)
        .coerceIn(0f, 1f)
    val fraction = if (finished) 1f else {
        ((chapterIndex + localFraction) / chapters.count.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    }
    val percent = if (finished) 100 else (fraction * 100f).toInt().coerceIn(0, 99)
    return ReadingProgress(
        paragraph = paragraph,
        paragraphCount = safeCount,
        fraction = fraction,
        percent = percent,
        chapterIndex = chapterIndex,
        chapterNumber = chapterIndex + 1,
        chapterCount = chapters.count,
        chapterTitle = chapters.title(chapterIndex)
    )
}

internal fun chapterProgress(book: Book, paragraphCount: Int = book.paragraphCount): ChapterProgress {
    val safeParagraphCount = effectiveParagraphCount(book, paragraphCount)
    val realChapters = book.chapters
        .asSequence()
        .filter { it.startParagraph in 0 until safeParagraphCount }
        .sortedBy { it.startParagraph }
        .toList()

    if (realChapters.isNotEmpty()) {
        // Filter out front-matter and structural entries that are not real chapters:
        // cover, title page, copyright, dedication, table of contents, introduction,
        // about the author, etc. These inflate chapter numbers and mismatch the printed book.
        // Only depth-0 (top-level) entries that pass the title heuristic are numbered as chapters;
        // deeper entries remain navigable in the picker but don't inflate the chapter count.
        val filtered = filterRealChapters(realChapters)
        val displayChapters = if (filtered.isNotEmpty()) filtered else realChapters
        return ChapterProgress(
            starts = displayChapters.map { it.startParagraph }.toIntArray(),
            labels = displayChapters.mapIndexed { index, chapter ->
                chapter.title.trim().takeIf { it.isNotEmpty() } ?: "Chapter ${index + 1}"
            },
            depths = displayChapters.map { it.depth.coerceAtLeast(0) }.toIntArray(),
            navigationIds = displayChapters.mapIndexed { index, chapter ->
                chapter.navigationId.ifBlank { "legacy:$index" }
            }
        )
    }

    val count = minOf(24, safeParagraphCount)
    val starts = IntArray(count) { index -> index * safeParagraphCount / count }
    val labels = List(count) { index -> if (index == 0) "Beginning" else "Chapter ${index + 1}" }
    return ChapterProgress(starts, labels, IntArray(count), List(count) { "synthetic:$it" })
}

/**
 * Title patterns that identify front-matter or back-matter structural sections rather than
 * numbered chapters of the book itself. Matched case-insensitively against the trimmed title.
 */
private val STRUCTURAL_TITLE_PATTERNS = listOf(
    Regex("^(cover|title\\s*page|copyright|colophon|dedication|acknowledg(e?)ments?|preface|foreword|introduction|prologue|epilogue|about\\s+the\\s+author|author'?s\\s+note|table\\s+of\\s+contents|contents|bibliography|glossary|index|appendix|map|list\\s+of\\s+(illustrations|figures|tables))$", RegexOption.IGNORE_CASE),
    Regex("^\\b(front\\s*matter|back\\s*matter|half\\s*title|bio|imprint|warning|disclaimer)\\b", RegexOption.IGNORE_CASE)
)

/**
 * Heuristic: a chapter title that already starts with a number (e.g. "Chapter 1", "1: The
 * Beginning", "1") is almost certainly a real chapter, not front matter.
 */
private val NUMBERED_CHAPTER_PATTERN = Regex("^\\b(chapter\\s+)?(\\d+|[ivxlcdm]+)\\b", RegexOption.IGNORE_CASE)

/**
 * Returns true when [title] looks like a structural/non-chapter entry that should not be
 * numbered as a chapter of the book.
 */
private fun isStructuralTitle(title: String): Boolean {
    val clean = title.trim()
    if (clean.isEmpty()) return true
    if (NUMBERED_CHAPTER_PATTERN.containsMatchIn(clean)) return false
    return STRUCTURAL_TITLE_PATTERNS.any { it.containsMatchIn(clean) }
}

/**
 * Keep only entries whose titles do not look like structural front/back matter.
 * Preserves nesting depth so subsections remain navigable. If filtering removes
 * everything (e.g. all chapters happen to match structural patterns), fall back
 * to the original list so the book is still navigable.
 */
private fun filterRealChapters(chapters: List<Chapter>): List<Chapter> {
    val real = chapters.filterNot { isStructuralTitle(it.title) }
    return if (real.size >= 2) real else chapters
}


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
    val chapterTitle: String,
    /**
     * True when a real multi-paragraph book has been read to its last paragraph.
     *
     * A single-paragraph book is excluded: older imports default `paragraphCount` to 1 and must
     * not be declared finished just because they were opened.
     */
    val atEnd: Boolean = false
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
    finished: Boolean = book.finished,
    /** How far the visible block has been scrolled, 0 at its top and 1 at its bottom. */
    scrollFraction: Float = 0f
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
    // The Finished category is as authoritative as the flag: books imported straight into
    // Finished may never have had the flag set, and before this every surface except the share
    // card still reported a partial percentage for them.
    val atEnd = safeCount > 1 && paragraph >= safeCount - 1
    val isFinished = finished || book.category == BookCategory.Finished || atEnd
    val fraction = if (isFinished) 1f else {
        val weights = book.readingWeights(safeCount)
        if (weights != null && weights.total > 0L) {
            // Real extracted characters before the visible block, plus the part of the block
            // already scrolled past. A long chapter now advances a little on every paragraph
            // instead of holding the TOC index until the next heading.
            weights.fractionAt(paragraph, scrollFraction)
        } else {
            // Legacy books with no cached weights, and image-only books with no text at all,
            // still interpolate by spine position. This is the zero-character fallback and can
            // never divide by zero.
            ((chapterIndex + localFraction) / chapters.count.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        }
    }
    // The bottom of the last paragraph is a real 100% even before the finished flag is
    // written by the debounced position save, so short final chapters still complete cleanly.
    val percent = if (isFinished || fraction >= 0.999f) 100 else (fraction * 100f).toInt().coerceIn(0, 99)
    return ReadingProgress(
        paragraph = paragraph,
        paragraphCount = safeCount,
        fraction = fraction,
        percent = percent,
        chapterIndex = chapterIndex,
        chapterNumber = chapterIndex + 1,
        chapterCount = chapters.count,
        chapterTitle = chapters.title(chapterIndex),
        atEnd = atEnd
    )
}

/**
 * The one completion decision behind the library tile, Book Details, Stats, the reader, the
 * notification and every share card. A book is complete when it is explicitly finished, sits in
 * the Finished tab, or has reached the last paragraph of a multi-paragraph book.
 */
internal fun bookIsComplete(book: Book, progress: ReadingProgress = readingProgress(book)): Boolean =
    book.finished || book.category == BookCategory.Finished || progress.atEnd || progress.percent >= 100

/** The status shown on a library tile and in Book Details, from the same completion decision. */
internal fun progressStatusLabel(book: Book): String =
    if (bookIsComplete(book)) "Finished" else "${book.progressPercent}% complete"

/**
 * The chapter line used on Stats, the share cards and the media notification.
 *
 * It shows the authored title plus the authoritative chapter count — never a sequential index,
 * which was wrong as soon as the source TOC contained front matter.
 */
internal fun chapterSummary(title: String, count: Int): String =
    if (count <= 1) title else "$title · $count chapters"

/**
 * The single entry point for chapter data. All counting, filtering and deduplication lives in
 * [ChapterCatalog]; nothing here builds a second, competing chapter list.
 */
internal fun chapterProgress(book: Book, paragraphCount: Int = book.paragraphCount): ChapterProgress =
    ChapterCatalog.build(book.chapters, effectiveParagraphCount(book, paragraphCount))


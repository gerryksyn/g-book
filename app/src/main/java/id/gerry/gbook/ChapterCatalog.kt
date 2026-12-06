package id.gerry.gbook

/**
 * The one place where a book's chapter list becomes the chapter list every feature uses.
 *
 * Imports previously produced several competing lists: raw EPUB nav points, a spine fallback, a
 * ZIP-order fallback, PDF bookmarks, heading detection, plus a synthetic 24-chapter grid in the
 * progress helper. Overlapping entries from those paths showed up as duplicate chapters, and the
 * synthetic grid made the chapter total wrong. There is now a single pipeline:
 *
 *  1. normalise every authored title (HTML entities, ids, capitals);
 *  2. drop front/back matter that is not a chapter;
 *  3. keep the authored hierarchy (parts and their subsections all count, as before);
 *  4. deduplicate by title and position, so repeated anchors for one chapter stay one chapter;
 *  5. derive boundaries from the surviving entries only.
 *
 * [readingProgress], the picker, Stats, the notification, both share cards and Backup/Restore all
 * consume the result, so a chapter removed here is removed everywhere and the total agrees.
 */
internal object ChapterCatalog {

    private val STRUCTURAL = listOf(
        Regex("^(cover|title\\s*page|copyright|colophon|dedication|acknowledg(e?)ments?|preface|foreword|table\\s+of\\s+contents|contents|bibliography|glossary|index|about\\s+the\\s+author|author'?s\\s+note)$", RegexOption.IGNORE_CASE),
        Regex("^(front\\s*matter|back\\s*matter|half\\s*title|imprint|warning|disclaimer)\\b", RegexOption.IGNORE_CASE)
    )
    private val NUMBERED = Regex("^\\s*(?:chapter|chap|ch)\\s+\\d+\\b|^\\s*\\d+[.:]\\s", RegexOption.IGNORE_CASE)
    private val KEY_NOISE = Regex("[^a-z0-9]+")

    fun build(raw: List<Chapter>, paragraphCount: Int): ChapterProgress {
        val limit = paragraphCount.coerceAtLeast(1)
        val normalised = raw
            .mapIndexed { index, chapter ->
                val title = ChapterTitles.normalize(chapter.title, index)
                val start = chapter.startParagraph.coerceAtLeast(0)
                Chapter(title, start, chapter.endParagraph, chapter.depth.coerceAtLeast(0), chapter.navigationId)
            }
            .filter { it.startParagraph < limit }
            .sortedBy { it.startParagraph }

        if (normalised.isEmpty()) {
            return single("Beginning")
        }

        val authored = normalised.filterNot(::isStructural).ifEmpty { normalised }

        // Nested entries are part of the authored hierarchy and count towards progress, so keep
        // every depth. Only repeated anchors for the same chapter are collapsed below.
        val unique = mutableListOf<Chapter>()
        val seen = HashSet<String>()
        authored.forEach { chapter ->
            val key = keyOf(chapter.title)
            // A repeated nav anchor for the same chapter keeps its first, earliest position.
            // Titles that genuinely repeat in the book (e.g. "Chapter One" in two parts) are
            // indistinguishable to the reader here, and the picker must not show twins.
            if (seen.add(key)) unique += chapter
        }

        val chapters = unique.sortedBy { it.startParagraph }.mapIndexed { index, chapter ->
            val next = unique.drop(index + 1)
                .firstOrNull { it.startParagraph > chapter.startParagraph }
                ?.startParagraph
                ?: (limit + 1)
            Chapter(
                title = chapter.title,
                startParagraph = chapter.startParagraph,
                endParagraph = (next - 1).coerceAtLeast(chapter.startParagraph),
                depth = chapter.depth,
                navigationId = chapter.navigationId.ifBlank { "chapter:$index" }
            )
        }
        return ChapterProgress(
            starts = chapters.map { it.startParagraph }.toIntArray(),
            labels = chapters.map { it.title },
            depths = chapters.map { it.depth }.toIntArray(),
            navigationIds = chapters.map { it.navigationId }
        )
    }

    /** A book with no authored TOC is one continuous chapter, not 24 invented ones. */
    private fun single(title: String): ChapterProgress = ChapterProgress(
        starts = intArrayOf(0),
        labels = listOf(title),
        depths = intArrayOf(0),
        navigationIds = listOf("beginning")
    )

    private fun isStructural(chapter: Chapter): Boolean {
        val title = chapter.title.trim()
        if (title.isEmpty()) return true
        if (NUMBERED.containsMatchIn(title)) return false
        return STRUCTURAL.any { it.matches(title) }
    }

    /** Case, punctuation and spelling of "Twenty-One" vs "Twenty-one" must not create twins. */
    private fun keyOf(title: String): String = KEY_NOISE.replace(title.lowercase(), "")
}

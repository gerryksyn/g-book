package id.gerry.gbook

import java.util.LinkedHashMap

/**
 * The one place where a book's chapter list becomes the chapter list every feature uses.
 *
 * Imports previously produced several competing lists: raw EPUB nav points, a spine fallback, a
 * ZIP-order fallback, heading detection, plus a synthetic 24-chapter grid in the progress helper. Overlapping entries from those paths showed up as duplicate chapters, and the
 * synthetic grid made the chapter total wrong. There is now a single pipeline:
 *
 *  1. normalise every authored title (HTML entities, ids, capitals);
 *  2. drop technical front/back matter, while keeping readable sections the author put in the
 *     contents (Introduction, Preface, Prologue, Epilogue and similar);
 *  3. keep the authored hierarchy (parts and their subsections all count, as before);
 *  4. deduplicate by title and position, so repeated anchors for one chapter stay one chapter;
 *  5. derive boundaries from the surviving entries only.
 *
 * [readingProgress], the picker, Stats, the notification, both share cards and Backup/Restore all
 * consume the result, so a chapter removed here is removed everywhere and the total agrees.
 */
internal object ChapterCatalog {

    /**
     * Pages that exist to produce the book, not to be read as part of it. A readable section is
     * kept even when publishers file it under front or back matter, so only genuinely technical
     * pages are listed here.
     */
    private val TECHNICAL = Regex(
        "^(cover(\\s+page)?|half(\\s+title)?|title(\\s+page)?|copyright(\\s+page)?|" +
            "colophon|dedication|acknowledg(e?)ments?|table\\s+of\\s+contents|contents|" +
            "list\\s+of\\s+(illustrations|figures|tables)|about\\s+(the\\s+)?author|" +
            "bibliography|glossary|index|imprint|warning|disclaimer|" +
            "front\\s*matter|back\\s*matter)$",
        RegexOption.IGNORE_CASE
    )

    /**
     * Authored prose that belongs in the contents even though it does not say "Chapter". The
     * pattern is a prefix match so titled variants such as "Preface to the Second Edition" and
     * "Introduction: A Personal History" survive too.
     */
    private val READABLE = Regex(
        "^(preface|foreword|introduction|prologue|epilogue|afterword|prelude|" +
            "interlude|intermission|coda|postscript|postface|appendix(?:es)?|" +
            "author'?s\\s+note|note\\s+from\\s+the\\s+author)\\b",
        RegexOption.IGNORE_CASE
    )
    private val NUMBERED = Regex("^\\s*(?:chapter|chap|ch)\\s+\\d+\\b|^\\s*\\d+[.:]\\s", RegexOption.IGNORE_CASE)
    private val KEY_NOISE = Regex("[^a-z0-9]+")

    /**
     * A heading that starts a new division of the book: `Part Two`, `Book III`, `Volume 2`,
     * `Act One`. Numbering often restarts inside each of these, so a chapter name only has to be
     * unique *within* its division.
     */
    private val PART_TITLE = Regex(
        "^\\s*(?:part|book|volume|vol|act|section|division|movement|tome)\\b",
        RegexOption.IGNORE_CASE
    )

    /**
     * A scroll frame calls readingProgress() several times. Rebuilding a 200-entry TOC — regex,
     * sort, dedupe and boundary scan — on each of those calls was the scroll jank. The result is
     * immutable and depends only on the chapter list instance and paragraph count, so cache it.
     * Identity (not list equality) is deliberate: two books with equal chapter data are still
     * separate keys, and identity hashing is O(1).
     */
    private class CacheKey(val chapters: List<Chapter>, val paragraphCount: Int) {
        override fun equals(other: Any?): Boolean =
            other is CacheKey && chapters === other.chapters && paragraphCount == other.paragraphCount

        override fun hashCode(): Int = 31 * System.identityHashCode(chapters) + paragraphCount
    }

    private val cache = object : LinkedHashMap<CacheKey, ChapterProgress>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<CacheKey, ChapterProgress>
        ): Boolean = size > 24
    }

    fun build(raw: List<Chapter>, paragraphCount: Int): ChapterProgress {
        val limit = paragraphCount.coerceAtLeast(1)
        val key = CacheKey(raw, limit)
        synchronized(cache) { cache[key]?.let { return it } }
        return compute(raw, limit).also { result ->
            synchronized(cache) { cache[key] = result }
        }
    }

    private fun compute(raw: List<Chapter>, limit: Int): ChapterProgress {
        val normalised = raw
            .mapIndexed { index, chapter ->
                // Authored roman labels are real chapter names ("Book I" ... "Book XII").
                // Re-normalising them here would turn each into "Chapter N" and then dedupe
                // the whole hierarchy into a single entry.
                val title = if (ChapterTitles.isRomanNavLabel(chapter.title)) {
                    ChapterTitles.clean(chapter.title)
                } else {
                    ChapterTitles.normalize(chapter.title, index)
                }
                val start = chapter.startParagraph.coerceAtLeast(0)
                Chapter(title, start, chapter.endParagraph, chapter.depth.coerceAtLeast(0), chapter.navigationId)
            }
            .filter { it.startParagraph < limit }
            .sortedBy { it.startParagraph }

        if (normalised.isEmpty()) {
            return single("Beginning")
        }

        val authored = normalised.filterNot(::isStructural).ifEmpty { normalised }
        val ordered = collapseConsecutiveParts(authored.sortedBy { it.startParagraph })

        // Where each entry sits in the book's division hierarchy.
        //
        // Multi-part books restart their chapter numbering inside every part ("Part One" ->
        // "Chapter One, Chapter Two" then "Part Two" -> "Chapter One, Chapter Two"). Deduplicating
        // chapter names across the whole TOC therefore deleted every part after the first: the
        // picker showed Part One's chapters and silently dropped the rest, even though the text
        // was all there. A chapter name only has to be unique inside its own part.
        val partOf = partKeysOf(ordered)

        // Nested entries are part of the authored hierarchy and count towards progress, so keep
        // every depth. Two more kinds of duplicates remain:
        //  1. several nav anchors pointing at the SAME paragraph/anchor, where one title is a
        //     fuller version of the other ("Chapter Thirteen: Alicia" / "Chapter Thirteen");
        //  2. the same title repeated elsewhere in the TOC.
        val byTarget = mutableListOf<Chapter>()
        val byTargetPart = mutableListOf<String>()
        ordered.forEachIndexed { index, chapter ->
            val part = partOf[index]
            val targetTwin = byTarget.indexOfFirst { existing ->
                existing.startParagraph == chapter.startParagraph &&
                    existing.navigationId.isNotBlank() &&
                    existing.navigationId == chapter.navigationId
            }
            when {
                targetTwin < 0 -> {
                    byTarget += chapter
                    byTargetPart += part
                }
                keyOf(chapter.title).length > keyOf(byTarget[targetTwin].title).length -> {
                    byTarget[targetTwin] = chapter // keep the more descriptive name
                    byTargetPart[targetTwin] = part
                }
                else -> Unit
            }
        }

        // A publisher often emits TOC entries for both the short and the long form of one
        // chapter ("Thirteen" and "Thirteen: Alicia Berenson's Diary") at slightly different
        // anchors. Those anchors need not be identical, so merge prefix-related titles, keeping
        // the earlier position and the more descriptive title. Scoped to one part for the same
        // reason as the exact-title pass below.
        val merged = mutableListOf<Chapter>()
        val mergedParts = mutableListOf<String>()
        byTarget.forEachIndexed { index, chapter ->
            val part = byTargetPart[index]
            val twin = merged.indices.firstOrNull { candidate ->
                mergedParts[candidate] == part && isPrefixTitle(merged[candidate].title, chapter.title)
            }
            when {
                twin == null -> {
                    merged += chapter
                    mergedParts += part
                }
                ChapterTitles.clean(chapter.title).length >
                    ChapterTitles.clean(merged[twin].title).length -> {
                    val earlier = merged[twin]
                    merged[twin] = earlier.copy(
                        title = chapter.title,
                        navigationId = chapter.navigationId
                    )
                }
                else -> Unit
            }
        }

        val unique = mutableListOf<Chapter>()
        val seen = HashSet<String>()
        merged.forEachIndexed { index, chapter ->
            // Part-qualified key: "Chapter One" in Part One and "Chapter One" in Part Two are two
            // different chapters, so both survive.
            val key = mergedParts[index] + "|" + keyOf(chapter.title)
            if (seen.add(key)) unique += chapter
        }

        val sorted = unique.sortedBy { it.startParagraph }
        // Next distinct start, computed backwards in one pass. The old per-entry forward scan
        // made a cold build O(n²) for a long table of contents.
        val nextStarts = IntArray(sorted.size) { limit + 1 }
        for (index in sorted.size - 2 downTo 0) {
            nextStarts[index] = if (sorted[index + 1].startParagraph > sorted[index].startParagraph) {
                sorted[index + 1].startParagraph
            } else {
                nextStarts[index + 1]
            }
        }
        val chapters = sorted.mapIndexed { index, chapter ->
            Chapter(
                title = chapter.title,
                startParagraph = chapter.startParagraph,
                endParagraph = (nextStarts[index] - 1).coerceAtLeast(chapter.startParagraph),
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

    /**
     * A key per chapter describing which division of the book it belongs to.
     *
     * Two signals are combined because real tables of contents use either one:
     *
     *  - nesting depth: an entry's ancestors are every earlier entry with a smaller depth, which
     *    is how EPUB nav lists and NCX tables express "Part Two > Chapter One";
     *  - explicit part headings: `Part Two`, `Book III`, `Volume 2` also mark a boundary in a flat
     *    TOC where every entry sits at depth 0.
     *
     * Entries in the same division share a key, so title deduplication can be scoped to it.
     */
    private fun partKeysOf(chapters: List<Chapter>): List<String> {
        val keys = ArrayList<String>(chapters.size)
        val ancestors = ArrayList<Pair<Int, String>>(4)
        var currentPart = ""
        chapters.forEach { chapter ->
            while (ancestors.isNotEmpty() && ancestors.last().first >= chapter.depth) {
                ancestors.removeAt(ancestors.lastIndex)
            }
            val parentKey = ancestors.joinToString("/") { it.second }
            val key = if (currentPart.isEmpty()) parentKey else "$currentPart|$parentKey"
            keys += key
            // The position is part of the segment so two different "Part One" headings can never
            // share a key, even if a book repeats the name.
            val segment = keyOf(chapter.title) + "@" + chapter.startParagraph
            ancestors += chapter.depth to segment
            if (PART_TITLE.containsMatchIn(chapter.title)) currentPart = segment
        }
        return keys
    }

    /**
     * Some EPUBs wrap a part in a second nav entry with the same name ("Part One" at depth 0,
     * then "Part One" at depth 1) or repeat it at the same depth with a different anchor. Those
     * are two labels for one division, not two parts, so the picker showed the heading twice.
     *
     * Only adjacent part headings are folded. A part name that returns later, after real
     * chapters, is a new division and stays. When the dropped copy was nested one level deeper,
     * its descendants are lifted by that amount so their indentation still matches the TOC.
     */
    private fun collapseConsecutiveParts(chapters: List<Chapter>): List<Chapter> {
        val result = ArrayList<Chapter>(chapters.size)
        var depthShift = 0
        chapters.forEach { chapter ->
            if (isPartHeading(chapter.title)) {
                val previous = result.lastOrNull()
                if (previous != null && isPartHeading(previous.title) && isSamePart(previous.title, chapter.title)) {
                    // A nested copy adds a hierarchy level that no longer exists once it is gone.
                    if (chapter.depth > previous.depth) depthShift += chapter.depth - previous.depth
                    return@forEach
                }
                // A different part starts a fresh hierarchy; accumulated shifts no longer apply.
                depthShift = 0
                result += chapter
            } else {
                result += if (depthShift == 0) {
                    chapter
                } else {
                    chapter.copy(depth = (chapter.depth - depthShift).coerceAtLeast(0))
                }
            }
        }
        return result
    }

    private fun isPartHeading(title: String): Boolean = PART_TITLE.containsMatchIn(title)

    private fun isSamePart(a: String, b: String): Boolean =
        keyOf(a) == keyOf(b) || isPrefixTitle(a, b)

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
        if (READABLE.containsMatchIn(title)) return false
        return TECHNICAL.matches(title)
    }

    /** Case, punctuation and spelling of "Twenty-One" vs "Twenty-one" must not create twins. */
    private fun keyOf(title: String): String = KEY_NOISE.replace(title.lowercase(), "")

    /**
     * True when one title is the other with extra detail, e.g. "Thirteen" / "Thirteen: Alicia".
     * The next character after the shared prefix must be a separator, so "Chapter 1" is NOT
     * treated as a prefix of "Chapter 10" — those are different chapters.
     */
    private fun isPrefixTitle(a: String, b: String): Boolean {
        val first = ChapterTitles.clean(a).lowercase()
        val second = ChapterTitles.clean(b).lowercase()
        if (first.isEmpty() || second.isEmpty()) return false
        if (first == second) return true
        // A bare roman numeral is a complete chapter name. "I" is a prefix of "I Am a Book" or
        // "I, Robot" character-wise, but those are a book title and a different entry, so a roman
        // label only ever pairs with another roman label (or an identical title above).
        if (ChapterTitles.isRomanNavLabel(a) != ChapterTitles.isRomanNavLabel(b)) return false
        if (second.startsWith(first) && first.length < second.length) {
            return !second[first.length].isLetterOrDigit()
        }
        if (first.startsWith(second) && second.length < first.length) {
            return !first[second.length].isLetterOrDigit()
        }
        return false
    }
}

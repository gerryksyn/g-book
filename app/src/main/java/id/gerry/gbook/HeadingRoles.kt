package id.gerry.gbook

/**
 * Universal "Editorial Minimal" heading roles.
 *
 * The stored book text and its [ParagraphStyle] layer are never rewritten by this pass. A role is a
 * display-only decision derived from three things that every book already has on disk: the
 * paragraph text, the block style, and the authored table of contents. That is what lets a book
 * imported by an earlier release pick up the new heading design the moment it is opened again,
 * with no re-import and no change to reading position, sentence indexes, TTS offsets or reviews.
 *
 * The classifier is pure and deterministic: the same paragraphs, styles and chapters always
 * produce the same roles. It recognises the heading shapes real EPUB files use, without being
 * tied to any publisher or title:
 *
 *  - `<h1>`-`<h6>` blocks, single or consecutive;
 *  - `<hgroup>` / `<header>` pairs, where the title paragraph beneath the numeral is promoted
 *    through the table of contents when an older import stored it as body text;
 *  - paired label + title (I + Title, Chapter 1 + Title, Book II + Title, Letter 1 + To ...);
 *  - standalone numerals and labels (I, V, X, Chapter 3, Prologue, Epilogue, Introduction);
 *  - combined single-block headings (Chapter 1: The Beginning, I. Title, 12 - The Final Clue);
 *  - stacked three-level headings (PART I + Chapter 1 + Title);
 *  - mid-chapter `<h3>`-`<h6>` subheadings;
 *  - ordinary prose and short dialogue stay body text.
 */
internal enum class HeadingRole {
    /** Not a heading; draw as normal prose. */
    NONE,
    /** Small lavender label above a title: paired numeral / chapter label. */
    EYEBROW,
    /** Primary chapter title or standalone numeral / label. Gets the single accent hairline. */
    HEADLINE,
    /** Mid-chapter section heading. No hairline. */
    SUBHEADING
}

/**
 * Per-paragraph heading roles for one book. Index-safe: an out-of-range paragraph is [HeadingRole.NONE].
 */
internal class HeadingRoles private constructor(private val roles: ByteArray) {

    val size: Int get() = roles.size

    fun roleAt(index: Int): HeadingRole = when (roles.getOrNull(index) ?: ROLE_NONE) {
        ROLE_EYEBROW -> HeadingRole.EYEBROW
        ROLE_HEADLINE -> HeadingRole.HEADLINE
        ROLE_SUBHEADING -> HeadingRole.SUBHEADING
        else -> HeadingRole.NONE
    }

    /** True when this paragraph is the final heading block of a chapter heading and draws the hairline. */
    fun hasChapterRule(index: Int): Boolean = roleAt(index) == HeadingRole.HEADLINE

    /**
     * Paragraph index that names the chapter this paragraph belongs to.
     *
     * An eyebrow is the top line of the title beneath it, so it belongs to the chapter that starts
     * at its headline rather than to the previous chapter. Progress, chapter lookup and the
     * Contents highlight therefore treat the eyebrow as part of the chapter it introduces.
     */
    fun chapterParagraph(index: Int): Int {
        if (roleAt(index) != HeadingRole.EYEBROW) return index
        var cursor = index
        while (cursor + 1 < roles.size && roleAt(cursor) == HeadingRole.EYEBROW) cursor++
        return cursor
    }

    /**
     * First paragraph of the heading block that contains [index].
     *
     * A chapter jump targets this paragraph, so a paired heading lands above its eyebrow instead
     * of slicing the eyebrow off the top of the page. For body paragraphs and standalone headings
     * this is simply [index].
     */
    fun runStart(index: Int): Int {
        var cursor = index.coerceIn(0, (roles.size - 1).coerceAtLeast(0))
        val heading = roleAt(cursor) == HeadingRole.EYEBROW || roleAt(cursor) == HeadingRole.HEADLINE
        if (!heading) return cursor
        while (cursor > 0 && roleAt(cursor - 1) == HeadingRole.EYEBROW) cursor--
        return cursor
    }

    companion object {
        private const val ROLE_NONE: Byte = 0
        private const val ROLE_EYEBROW: Byte = 1
        private const val ROLE_HEADLINE: Byte = 2
        private const val ROLE_SUBHEADING: Byte = 3

        private const val MAX_TITLE_CHARS = 90
        private const val MAX_TITLE_WORDS = 14
        private const val MAX_LABEL_PREFIX = 40

        val EMPTY = HeadingRoles(ByteArray(0))

        private val WHITESPACE = Regex("\\s+")
        private val NUMBER = Regex("^\\d{1,4}$")
        private val ROMAN = Regex("^[IVXLCDM]+$")
        private val NUMBER_WORD =
            "(?:one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|" +
                "fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|" +
                "seventy|eighty|ninety|hundred|first|second|third|fourth|fifth|sixth|seventh|" +
                "eighth|ninth|tenth|eleventh|twelfth|thirteenth|fourteenth|fifteenth|sixteenth|" +
                "seventeenth|eighteenth|nineteenth|twentieth|thirtieth|fortieth|fiftieth|last|final)"
        private val LABEL_PREFIX = Regex(
            "^(?:chapter|chap\\.?|ch\\.?|part|book|volume|vol\\.?|act|scene|section|canto|stave|" +
                "letter|epistle|fable|tale|story|discourse|essay|lecture|sermon|homily|psalm|hymn|" +
                "ode|sonnet|movement|tome|division|number|no\\.?|episode|installment)\\s+" +
                "(?:\\d{1,4}|[IVXLCDM]+|$NUMBER_WORD(?:[-\\s]$NUMBER_WORD)?)$",
            RegexOption.IGNORE_CASE
        )
        private val LABEL_WORD = Regex(
            "^(?:prologue|epilogue|preface|introduction|foreword|afterword|prelude|interlude|" +
                "intermezzo|postscript|postface|conclusion|coda|envoi|dedication|" +
                "acknowledge?ments?|author'?s\\s+note|translator'?s\\s+note|editor'?s\\s+note|" +
                "dramatis\\s+personae|cast\\s+of\\s+characters|" +
                "appendix(?:\\s+(?:[A-Z0-9]{1,3}|[IVXLCDM]+))?)$",
            RegexOption.IGNORE_CASE
        )
        private val COLON_SPLIT = Regex("^(.{1,$MAX_LABEL_PREFIX}?)\\s*[:：]\\s*(.+)$")
        private val DASH_SPLIT = Regex("^(.{1,$MAX_LABEL_PREFIX}?)\\s+[—–-]\\s+(.+)$")
        private val DOT_SPLIT = Regex("^(.{1,$MAX_LABEL_PREFIX}?)\\.\\s+(.+)$")
        private val DIALOGUE_START = charArrayOf('"', '\'', '“', '‘', '«', '—', '–', '-')
        private val TRAILING_LABEL_PUNCTUATION = charArrayOf('.', ':', '：', '-', '–', '—', ' ')

        private enum class BlockKind { LABEL, COMBINED, TITLE }

        /**
         * Classifies every paragraph of one book.
         *
         * [paragraphs] is the stored text split by paragraph, [styles] the stored block styles
         * (shorter lists are tolerated), and [chapters] the authored TOC with paragraph anchors.
         */
        fun classify(
            paragraphs: List<String>,
            styles: List<ParagraphStyle>,
            chapters: List<Chapter>
        ): HeadingRoles {
            val count = paragraphs.size
            if (count == 0) return EMPTY
            val text = Array(count) { paragraphs[it].trim() }
            val style = Array(count) { styles.getOrNull(it) ?: ParagraphStyle.BODY }
            val isHeading = BooleanArray(count) {
                style[it] == ParagraphStyle.HEADING && text[it].isNotEmpty()
            }

            val toc = chapters.filter { it.startParagraph in 0 until count && it.title.isNotBlank() }
            val hasToc = toc.isNotEmpty()
            val tocStarts = HashSet<Int>()
            toc.forEach { tocStarts += it.startParagraph }
            val firstTocStart = toc.minOfOrNull { it.startParagraph } ?: 0

            fun promotable(index: Int): Boolean =
                index in 0 until count && !isHeading[index] &&
                    style[index] == ParagraphStyle.BODY && plausibleTitle(text[index])

            // Pass 1: TOC-guided promotion of title blocks an older import stored as body text.
            // This is how an existing <hgroup> book gets its title line back without re-importing:
            // the TOC says "I: Title" (or "Title" beneath the numeral), the page has I then Title.
            toc.forEach { chapter ->
                val start = chapter.startParagraph
                val title = ChapterTitles.clean(chapter.title)
                if (title.isEmpty()) return@forEach
                val split = splitLabelTitle(title)
                if (split != null) {
                    val (label, remainder) = split
                    // Label at the TOC anchor, title right beneath it.
                    if (isHeading[start] && matchesLabel(text[start], label) &&
                        promotable(start + 1) && matchesTitle(text[start + 1], remainder)
                    ) {
                        isHeading[start + 1] = true
                    }
                    // Anchor on the title paragraph itself: the label sits just above the anchor.
                    if (start > 0 && isHeading[start - 1] && matchesLabel(text[start - 1], label) &&
                        promotable(start) && matchesTitle(text[start], remainder)
                    ) {
                        isHeading[start] = true
                    }
                }
                // A short block the TOC names directly (hgroup title stored as body text).
                if (promotable(start) && matchesTitle(text[start], title)) {
                    isHeading[start] = true
                }
                // The TOC names only the title, while the page has label then title.
                if (isHeading[start] && isLabelBlock(text[start]) &&
                    promotable(start + 1) && matchesTitle(text[start + 1], title)
                ) {
                    isHeading[start + 1] = true
                }
            }

            // Pass 2: consecutive heading blocks form one heading stack.
            val roles = ByteArray(count)
            var index = 0
            while (index < count) {
                if (!isHeading[index]) {
                    index++
                    continue
                }
                var last = index
                while (last + 1 < count && isHeading[last + 1]) last++
                val blocks = last - index + 1
                if (blocks == 1) {
                    val kind = kindOf(text[index])
                    val midChapter = hasToc && index > firstTocStart && index !in tocStarts
                    // A standalone numeral/label or combined heading is always chapter-level. Only
                    // a plain title that sits inside a chapter, is not in the TOC and is not the
                    // opening block reads as a section subheading.
                    roles[index] = if (midChapter && kind == BlockKind.TITLE) {
                        ROLE_SUBHEADING
                    } else {
                        ROLE_HEADLINE
                    }
                } else {
                    // Every block above the final one is a label line; the final block is the title.
                    for (p in index until last) roles[p] = ROLE_EYEBROW
                    roles[last] = ROLE_HEADLINE
                }
                index = last + 1
            }
            return HeadingRoles(roles)
        }

        private fun kindOf(text: String): BlockKind = when {
            splitLabelTitle(text) != null -> BlockKind.COMBINED
            isLabelBlock(text) -> BlockKind.LABEL
            else -> BlockKind.TITLE
        }

        /** True for a bare roman numeral such as I, V, X, II, IV, XII. */
        private fun isRoman(value: String): Boolean {
            if (!ROMAN.matches(value)) return false
            val parsed = romanValue(value)
            return parsed > 0 && toRoman(parsed) == value
        }

        private fun romanValue(value: String): Int {
            val map = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
            var total = 0
            var previous = 0
            for (char in value.reversed()) {
                val current = map[char] ?: return -1
                if (current < previous) total -= current else total += current
                previous = current
            }
            return total
        }

        private fun toRoman(value: Int): String {
            if (value <= 0 || value > 3999) return ""
            val numerals = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
            val symbols = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
            val out = StringBuilder()
            var remaining = value
            numerals.forEachIndexed { i, n ->
                while (remaining >= n) {
                    out.append(symbols[i])
                    remaining -= n
                }
            }
            return out.toString()
        }

        /** A standalone label block: numeral, number, label word or label + number. */
        private fun isLabelBlock(raw: String): Boolean {
            val value = raw.trim().trimEnd(*TRAILING_LABEL_PUNCTUATION).trim()
            if (value.isEmpty()) return false
            if (isRoman(value)) return true
            if (NUMBER.matches(value)) return true
            if (LABEL_WORD.matches(value)) return true
            return LABEL_PREFIX.matches(value)
        }

        /**
         * Splits "Chapter 1: The Beginning", "I. Title" or "12 - The Final Clue" into its label
         * and title halves. Returns null unless the left half is a real label, so a title that
         * merely contains a colon ("A Tale: A Novel") stays a single title block.
         */
        private fun splitLabelTitle(raw: String): Pair<String, String>? {
            val value = raw.trim()
            for (pattern in arrayOf(COLON_SPLIT, DASH_SPLIT, DOT_SPLIT)) {
                val match = pattern.matchEntire(value) ?: continue
                val label = match.groupValues[1].trim()
                val remainder = match.groupValues[2].trim()
                if (remainder.isEmpty() || remainder.none { it.isLetterOrDigit() }) continue
                if (isLabelBlock(label)) return label to remainder
            }
            return null
        }

        /** A short, unpunctuated block that could be a title line rather than prose. */
        private fun plausibleTitle(raw: String): Boolean {
            val value = raw.trim()
            if (value.isEmpty() || value.length > MAX_TITLE_CHARS) return false
            if (value.split(WHITESPACE).size > MAX_TITLE_WORDS) return false
            if (value.none { it.isLetter() }) return false
            if (value.first() in DIALOGUE_START) return false
            return true
        }

        /** Label comparison: case, spacing and trailing punctuation never matter. */
        private fun matchesLabel(block: String, label: String): Boolean =
            normalizeLabel(block) == normalizeLabel(label) && normalizeLabel(label).isNotEmpty()

        private fun normalizeLabel(raw: String): String =
            raw.trim().trimEnd(*TRAILING_LABEL_PUNCTUATION).replace(WHITESPACE, " ").lowercase()

        /** Title comparison: tolerant of quotes, dashes and a longer TOC form. */
        private fun matchesTitle(block: String, tocTitle: String): Boolean {
            val first = normalizeTitle(block)
            val second = normalizeTitle(tocTitle)
            if (first.isEmpty() || second.isEmpty()) return false
            if (first == second) return true
            // A TOC entry may carry a subtitle ("Title: A Novel") the page prints separately.
            return first.length >= 4 && second.startsWith(first) &&
                second.length > first.length && !second[first.length].isLetterOrDigit()
        }

        private fun normalizeTitle(raw: String): String = raw
            .replace('‘', '\'').replace('’', '\'')
            .replace('“', '"').replace('”', '"')
            .replace('–', '-').replace('—', '-')
            .replace(WHITESPACE, " ")
            .trim()
            .trim('"', '\'', ' ', '.', ':', ';', ',')
            .lowercase()
    }
}

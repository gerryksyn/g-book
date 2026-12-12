package id.gerry.gbook.ui.reader

import java.text.BreakIterator
import java.util.Locale

/**
 * The one sentence tokenizer for the whole app.
 *
 * The reading page draws one sentence per line and the TTS engine speaks one sentence per
 * utterance, so both need the same answer to "where does this sentence end?". Boundary detection
 * is delegated to the platform's Unicode `BreakIterator`, the same proven segmentation engine the
 * SDK uses for text selection. A small abbreviation guard then merges the boundaries it cannot
 * know about, such as titles and initials that happen to end in a period:
 *
 *  - honorifics and titles: `Dr.`, `Mr.`, `Mrs.`, `Ms.`, `Prof.`, `St.`, `Jr.`, `Sr.`, `Rev.`
 *  - common abbreviations: `etc.`, `vs.`, `Fig.`, `Vol.`, `approx.`, `Jan.`
 *  - initials and dotted acronyms: `J. K. Rowling`, `U.S.`, `e.g.`, `i.e.`, `Ph.D.`
 *  - decimals and version-like numbers: `3.14`, `v1.2`
 *
 * Splitting at any of those used to leave a line containing nothing but `Dr.`, which then became
 * its own spoken utterance. `Mrs. Macauley` is the same case: the boundary after `Mrs.` must be
 * ignored so the name stays on one line.
 *
 * Android's ICU `BreakIterator` and the desktop JVM's do not agree on every whitespace shape.
 * EPUB text can carry embedded newlines, non-breaking spaces, `&nbsp;` entities, or inline tags
 * between an abbreviation and the name that follows it. [ranges] therefore builds a temporary
 * segmentation view where all of those become ordinary spaces, runs the boundary detection on
 * that view, and maps every result back to offsets in the *original* paragraph. Nothing the page
 * shows is rewritten. [forSpeech] is the separate, speech-only cleanup.
 */
internal object TextSentences {

    /**
     * Unicode sentence boundaries for the book text. English rules also cover Indonesian prose.
     * One instance per thread is reused: a large book can ask for boundaries thousands of times
     * during import or migration, and creating a fresh ICU breaker each time made that work
     * needlessly slow. `setText` resets the instance, and breakers are never shared across threads.
     */
    private val threadBreaker: ThreadLocal<BreakIterator> = ThreadLocal.withInitial {
        BreakIterator.getSentenceInstance(Locale.ENGLISH)
    }
    private val sentenceBreaker: BreakIterator
        get() = threadBreaker.get()!!

    /**
     * True for every character that should behave as an ordinary space for boundaries and layout.
     *
     * Plain whitespace, non-breaking spaces, narrow and thin spaces, a byte order mark and a zero
     * width space all appear in real EPUB and TXT files where the author meant a word gap. The
     * sentence tokenizer, the paragraph splitter and the line layout all need exactly this set, so
     * it lives in one place instead of three copies drifting apart.
     */
    internal fun isSoftWhitespace(char: Char): Boolean =
        char.isWhitespace() || char == '\u00A0' || char == '\u2007' ||
            char == '\u202F' || char == '\uFEFF' || char == '\u200B'

    /**
     * Words whose trailing period does not end a sentence.
     *
     * Kept as one lowercase set without the trailing dot. Anything that is a single letter, or a
     * dotted acronym such as `U.S.` / `e.g.`, is handled structurally and does not need an entry.
     */
    private val ABBREVIATIONS = hashSetOf(
        // Honorifics and ranks. These are almost always followed by a name.
        "mr", "mrs", "ms", "messrs", "mmes", "mme", "mlle", "dr", "prof", "sr", "jr", "st",
        "rev", "hon", "gen", "col", "maj", "capt", "cmdr", "adm", "gov", "sen", "rep", "pres",
        "fr", "br", "supt", "insp", "det", "atty", "sgt", "lt", "cpl", "pvt", "msgr",
        // Reference and prose abbreviations.
        "etc", "vs", "cf", "al", "ibid", "viz", "approx", "dept", "est", "fig", "figs", "no",
        "nos", "vol", "vols", "ch", "chap", "pp", "ed", "eds", "trans", "comp", "univ", "assn",
        "bros", "inc", "ltd", "co", "corp", "plc", "llc", "mt", "ft", "ave", "blvd", "rd", "sq",
        "pl", "hwy", "ste", "apt", "bldg", "rm", "min", "max", "misc", "esp", "incl", "excl",
        "resp", "seq", "ca", "cont", "orig", "sing", "plur", "def", "ref", "op", "cit", "loc",
        // Months and days, which appear abbreviated in datelines and diary headings.
        "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
        "mon", "tue", "tues", "wed", "thu", "thur", "thurs", "fri", "sat", "sun",
        // Time, era and degree markers.
        "am", "pm", "ad", "bc", "bce", "ce", "phd", "md", "ba", "ma", "bsc", "msc", "mba",
        "llb", "llm", "dds", "dvm", "rn", "cpa", "esq", "jd", "dphil",
        // Places that are abbreviated in running text.
        "usa", "uk", "eu", "ny", "dc", "sf", "la"
    )

    private val ELLIPSIS = Regex("…|\\.{2,}")
    private val WHITESPACE = Regex("\\s+")

    /**
     * A short figure or numbered-section label that introduces text on the same line: `9.`,
     * `(2)`, `1.2.`, `IV.`, `Fig. 2.1:`, `Plate IV.`, `Gambar 1:`.
     *
     * The Unicode breaker reads the period after a number as a full stop. On the reading page
     * that left the label alone on a line above its caption, and TTS spoke it as its own
     * utterance. A label at the start of a paragraph is the opening of the sentence that
     * follows it, never a sentence by itself, so the boundary after it is merged forwards.
     * The same rule covers numbered prose in law, philosophy and poetry; it does not touch a
     * number in the middle of a sentence.
     */
    private val LEADING_FIGURE_LABEL = Regex(
        "^(?:" +
            "\\(?\\d+(?:\\.\\d+)*[A-Za-z]?\\)?[.):]?" +
            "|[ivxlcdm]+[.):]?" +
            "|(?:photograph|illustration|diagram|drawing|exhibit|portrait|picture|figure|plate|graph|chart|image|scheme|gambar|tabla|tabel|tafel|figura|photo|illus|diag|table|img|tab|box|peta|bagan|map|pic|abb|fig|pl|foto)" +
            "\\.?\\s*[-–—.:]?\\s*(?:\\(?\\d+(?:\\.\\d+)*[A-Za-z]?\\)?|[ivxlcdm]+)[.):-]?" +
            ")$",
        RegexOption.IGNORE_CASE
    )

    /** Inline markup left behind by a poorly sanitised EPUB. Only whole tags are treated as gaps. */
    private val HTML_TAG = Regex("</?[A-Za-z][^>]*>")

    /** Whitespace entities that survive HTML stripping on some Android versions. */
    private val SPACE_ENTITY = Regex("&(?:nbsp|#160|#x0*a0);", RegexOption.IGNORE_CASE)

    /**
     * A boundary view of one paragraph.
     *
     * Every character in [normalized] carries the original [start]/[end] span it came from. A run
     * of whitespace, markup or a whitespace entity collapses to a single ordinary space whose span
     * covers the whole run, so sentence boundaries can be found without depending on which
     * whitespace flavour the device's ICU happens to recognise.
     */
    private class SegmentationText private constructor(
        val normalized: String,
        private val start: IntArray,
        private val end: IntArray
    ) {
        companion object {
            fun of(original: String): SegmentationText {
                val normalized = StringBuilder(original.length)
                val starts = ArrayList<Int>(original.length)
                val ends = ArrayList<Int>(original.length)
                val gapEndAt = IntArray(original.length)

                // Mark whole tags/entities first so the main loop stays linear even for a long
                // paragraph containing many markup runs.
                HTML_TAG.findAll(original).forEach { gapEndAt[it.range.first] = it.range.last + 1 }
                SPACE_ENTITY.findAll(original).forEach { match ->
                    val at = match.range.first
                    if (gapEndAt[at] == 0) gapEndAt[at] = match.range.last + 1
                }

                var gapStart = -1
                var gapEnd = -1

                fun flushGap() {
                    if (gapStart < 0) return
                    normalized.append(' ')
                    starts += gapStart
                    ends += gapEnd
                    gapStart = -1
                    gapEnd = -1
                }

                fun includeGap(from: Int, to: Int) {
                    if (gapStart < 0) gapStart = from
                    gapEnd = maxOf(gapEnd, to)
                }

                var index = 0
                while (index < original.length) {
                    val markedEnd = gapEndAt[index]
                    if (markedEnd > index) {
                        includeGap(index, markedEnd)
                        index = markedEnd
                        continue
                    }
                    val char = original[index]
                    if (isSoftWhitespace(char)) {
                        includeGap(index, index + 1)
                        index++
                        continue
                    }
                    flushGap()
                    normalized.append(when (char) {
                        '\u2018', '\u2019' -> '\''
                        '\u201C', '\u201D' -> '"'
                        else -> char
                    })
                    starts += index
                    ends += index + 1
                    index++
                }
                flushGap()
                return SegmentationText(normalized.toString(), starts.toIntArray(), ends.toIntArray())
            }
        }

        /** Maps a view range back to one continuous range in the source paragraph. */
        fun originalRange(range: IntRange): IntRange? {
            if (start.isEmpty()) return null
            val first = range.first.coerceIn(0, start.lastIndex)
            val last = range.last.coerceIn(first, start.lastIndex)
            val from = start[first]
            val to = end[last]
            return if (to > from) from until to else null
        }
    }

    /**
     * Sentence ranges in [text], in order, trimmed of surrounding whitespace.
     *
     * Ranges are non-overlapping and cover every character that carries text; the whitespace
     * between two sentences is deliberately not part of either range, so a caller can render
     * the sentences as separate lines without dragging a stray space along. Offsets always refer
     * to [text], even when a newline, entity or tag was normalised for boundary detection.
     */
    fun ranges(text: String): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val view = SegmentationText.of(text)
        if (view.normalized.isEmpty()) return emptyList()

        val breaker = sentenceBreaker
        breaker.setText(view.normalized)

        val raw = ArrayList<IntRange>(4)
        var start = breaker.first()
        var end = breaker.next()
        while (end != BreakIterator.DONE) {
            trimRange(view.normalized, start, end)?.let(raw::add)
            start = end
            end = breaker.next()
        }
        return mergeProtectedBoundaries(view.normalized, raw)
            .mapNotNull(view::originalRange)
    }

    /**
     * True when the period at [periodIndex] is part of a protected token rather than a real
     * sentence end. Paragraph splitting uses this same abbreviation policy, so `Mrs.\nMacauley`
     * cannot be broken into two paragraphs before this tokenizer ever sees it.
     */
    internal fun isAbbreviationEnd(text: String, periodIndex: Int): Boolean {
        if (periodIndex !in text.indices || text[periodIndex] != '.') return false
        return isAbbreviation(wordBefore(text, periodIndex))
    }

    /**
     * Join boundaries that belong to one sentence: abbreviations, initials, dotted acronyms and
     * an ellipsis followed by a lowercase continuation. A boundary is only ever merged forwards,
     * so the result keeps the original reading order.
     */
    private fun mergeProtectedBoundaries(text: String, raw: List<IntRange>): List<IntRange> {
        if (raw.size < 2) return raw
        val merged = ArrayList<IntRange>(raw.size)
        var index = 0
        while (index < raw.size) {
            var current = raw[index]
            while (index + 1 < raw.size && shouldMerge(text, current, raw[index + 1])) {
                current = current.first until raw[index + 1].last + 1
                index++
            }
            trimRange(text, current.first, current.last + 1)?.let(merged::add)
            index++
        }
        return merged
    }

    private fun shouldMerge(text: String, current: IntRange, next: IntRange): Boolean {
        // A figure/section label at the start of the paragraph belongs to the sentence after it.
        // This is the single place the page and the voice agree on that, so a caption number
        // cannot become a line of its own while storage already holds one merged paragraph.
        if (text.substring(0, current.first).isBlank() &&
            LEADING_FIGURE_LABEL.matches(text.substring(current.first, current.last + 1).trim())
        ) return true
        val end = current.last + 1
        if (end > current.first && text[end - 1] == '.') {
            val token = wordBefore(text, end - 1)
            // "3.14" and "U.S.A" have no whitespace after the period, so BreakIterator already
            // keeps them together. The guard covers the cases where it does not.
            if (isAbbreviation(token)) return true
        }
        val tail = text.substring(current.first, end).trimEnd()
        val isEllipsis = tail.endsWith("…") || tail.endsWith("...")
        if (!isEllipsis) return false
        val firstNext = text.substring(next.first, next.last + 1).trimStart().firstOrNull()
        return firstNext?.isLowerCase() == true
    }

    /** Trim a Unicode boundary down to the characters that actually carry text. */
    private fun trimRange(text: String, start: Int, endExclusive: Int): IntRange? {
        var from = start.coerceAtLeast(0)
        var to = endExclusive.coerceAtMost(text.length)
        while (from < to && text[from].isWhitespace()) from++
        while (to > from && text[to - 1].isWhitespace()) to--
        return if (from < to) from until to else null
    }

    /**
     * The token ending at [period], walking back over letters and inner periods so `U.S.` and
     * `e.g.` are read as one token instead of just `S` or `g`.
     */
    private fun wordBefore(text: String, period: Int): String {
        var start = period
        while (start > 0) {
            val previous = text[start - 1]
            if (previous.isLetter() || previous == '.') start-- else break
        }
        return text.substring(start, period)
    }

    private fun isAbbreviation(token: String): Boolean {
        if (token.isEmpty()) return false
        val bare = token.trimEnd('.')
        if (bare.isEmpty()) return false

        // A single letter is an initial: "J. K. Rowling", "A. A. Milne".
        if (bare.length == 1) return true

        // A dotted acronym: every segment is a single letter ("Ph.D", "U.S", "e.g", "a.k.a").
        if (bare.contains('.')) {
            return bare.split('.').all { it.isEmpty() || (it.length == 1 && it[0].isLetter()) }
        }

        return ABBREVIATIONS.contains(bare.lowercase())
    }

    /**
     * Speech-only cleanup. The page keeps its typography; the engine gets something it reads
     * naturally instead of saying the word "ellipsis" out loud.
     *
     * An ellipsis becomes a comma, which every TTS engine renders as a short pause. Text with no
     * letter or digit left (a scene break like `***`, a lone dash) is unspeakable and returns an
     * empty string, which the engine treats as an instantly finished utterance.
     */
    fun forSpeech(text: String): String {
        if (text.isEmpty()) return text
        // Reuse the same whitespace/markup view so TTS never reads a tag, entity or stray line
        // break aloud, while the page keeps the original characters untouched.
        var spoken = ELLIPSIS.replace(SegmentationText.of(text).normalized, ", ")
        spoken = WHITESPACE.replace(spoken, " ").trim()
        spoken = spoken.trim(',', ';', ':', ' ', '—', '–', '-', '·', '•')
        if (spoken.none { it.isLetterOrDigit() }) return ""
        return spoken
    }
}

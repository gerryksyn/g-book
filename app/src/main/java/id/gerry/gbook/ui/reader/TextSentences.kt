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
 * [ranges] returns offsets into the *original* text, so every caller keeps addressing the source
 * paragraph. [forSpeech] is the separate, speech-only cleanup: it never touches what the page
 * shows.
 */
internal object TextSentences {

    /** Unicode sentence boundaries for the book text. English rules also cover Indonesian prose. */
    private val sentenceBreaker: BreakIterator
        get() = BreakIterator.getSentenceInstance(Locale.ENGLISH)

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
     * Sentence ranges in [text], in order, trimmed of surrounding whitespace.
     *
     * Ranges are non-overlapping and cover every character that carries text; the whitespace
     * between two sentences is deliberately not part of either range, so a caller can render
     * the sentences as separate lines without dragging a stray space along.
     */
    fun ranges(text: String): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val breaker = sentenceBreaker
        breaker.setText(text)

        val raw = ArrayList<IntRange>(4)
        var start = breaker.first()
        var end = breaker.next()
        while (end != BreakIterator.DONE) {
            trimRange(text, start, end)?.let(raw::add)
            start = end
            end = breaker.next()
        }
        return mergeProtectedBoundaries(text, raw)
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
        var spoken = ELLIPSIS.replace(text, ", ")
        spoken = WHITESPACE.replace(spoken, " ").trim()
        spoken = spoken.trim(',', ';', ':', ' ', '—', '–', '-', '·', '•')
        if (spoken.none { it.isLetterOrDigit() }) return ""
        return spoken
    }
}

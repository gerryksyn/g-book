package id.gerry.gbook.ui.reader

/**
 * The one sentence tokenizer for the whole app.
 *
 * The reading page draws one sentence per line and the TTS engine speaks one sentence per
 * utterance, so both need the same answer to "where does this sentence end?". A naive split on
 * every period gets that answer wrong for the text real books are full of:
 *
 *  - honorifics and titles: `Dr.`, `Mr.`, `Mrs.`, `Ms.`, `Prof.`, `St.`, `Jr.`, `Sr.`, `Rev.`
 *  - common abbreviations: `etc.`, `vs.`, `Fig.`, `Vol.`, `approx.`, `Jan.`
 *  - initials and dotted acronyms: `J. K. Rowling`, `U.S.`, `e.g.`, `i.e.`, `Ph.D.`
 *  - decimals and version-like numbers: `3.14`, `v1.2`
 *
 * Splitting at any of those used to leave a line containing nothing but `Dr.`, which then became
 * its own spoken utterance. The rules below are ordered so a period is only a sentence end when
 * nothing else explains it.
 *
 * [ranges] returns offsets into the *original* text, so every caller keeps addressing the source
 * paragraph. [forSpeech] is the separate, speech-only cleanup: it never touches what the page
 * shows.
 */
internal object TextSentences {

    /** Characters that can end a sentence. A run of two or more periods is an ellipsis. */
    private val TERMINATORS = charArrayOf('.', '!', '?', '…')

    /** Closing punctuation that belongs to the sentence it follows. */
    private const val CLOSERS = ")]}»\"”’'"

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
        "usa", "uk", "eu", "ny", "dc", "sf", "la", "uk"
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
        val out = ArrayList<IntRange>(4)
        var start = -1
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (start < 0 && !char.isWhitespace()) start = index
            if (char in TERMINATORS) {
                var end = index + 1
                // A run of periods is one ellipsis, and "?!" belongs to the same sentence.
                while (end < text.length && text[end] in TERMINATORS) end++
                // Closing quotes and brackets belong to the sentence they close.
                while (end < text.length && text[end] in CLOSERS) end++
                if (endsSentence(text, index, end)) {
                    out += start.coerceAtLeast(0) until end
                    start = -1
                }
                index = end
                continue
            }
            index++
        }
        if (start >= 0) {
            var end = text.length
            while (end > start && text[end - 1].isWhitespace()) end--
            if (end > start) out += start until end
        }
        return out
    }

    /**
     * True when the terminator at [terminator] (with [after] pointing past it and any closing
     * punctuation) ends the sentence.
     */
    private fun endsSentence(text: String, terminator: Int, after: Int): Boolean {
        if (after >= text.length) return true
        // "3.14", "U.S.A" and "example.com" continue with a non-space character, so the period
        // cannot be a sentence end.
        if (!text[after].isWhitespace()) return false

        var next = after
        while (next < text.length && text[next].isWhitespace()) next++
        if (next >= text.length) return true

        val char = text[terminator]

        // An ellipsis is a pause, in either form: the single character or a run of periods. It
        // ends the line only when a new thought follows it, which is what a capital, a quote or a
        // number signals; "I waited… then he spoke" stays one sentence so the page never starts a
        // line with a lowercase word.
        val isEllipsis = char == '…' || (terminator + 1 < text.length && text[terminator + 1] == '.')
        if (isEllipsis) return !text[next].isLowerCase()

        // Exclamation marks and question marks always end a sentence.
        if (char != '.') return true

        return !isAbbreviation(wordBefore(text, terminator))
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

        // A dotted acronym: every segment is a single letter or a short word ("Ph.D", "U.S",
        // "e.g", "a.k.a").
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

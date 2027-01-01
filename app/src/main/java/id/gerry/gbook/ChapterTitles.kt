package id.gerry.gbook

/**
 * Shared chapter-label cleanup for every consumer.
 *
 * Real books use astonishingly bad table-of-contents labels. Two cases kept showing up as a
 * bare number or a string of random digits in the reader:
 *
 *  - EPUB navigation anchors whose text is an id (`chapter_01`, `123456`, `2.4.1`);
 *  - NCX `<text>` nodes containing only a page number.
 *
 * The rules live here so the reader, the picker, Stats and the share cards all agree on what a
 * chapter is called. Nothing here changes chapter *boundaries* or navigation ids, only the
 * human-readable label.
 */
internal object ChapterTitles {

    private val WHITESPACE = Regex("\\s+")
    private val TAGS = Regex("<[^>]*>")
    private val ENTITY = Regex("&(?:#(\\d+)|#x([0-9a-fA-F]+)|([A-Za-z]+));")
    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "nbsp" to " ", "mdash" to "—", "ndash" to "–", "hellip" to "…",
        "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "eacute" to "é", "egrave" to "è", "aacute" to "á", "agrave" to "à",
        "ocirc" to "ô", "uuml" to "ü", "ouml" to "ö", "auml" to "ä"
    )
    private val NUMERIC_ONLY = Regex("^[\\d._:\\-/]+$")
    private val ROMAN = Regex("^[ivxlcdm]+$", RegexOption.IGNORE_CASE)
    // Ids only: "chapter_03", "chap04", "ch01". A real "Chapter 3" has a space and MUST NOT
    // match here — that is an authored title, not an id.
    private val CHAPTER_ID = Regex("^(?:chapter_|chap_?|ch_?)(\\d+)$", RegexOption.IGNORE_CASE)
    private val SLUG_WITH_DIGIT = Regex("^[A-Za-z]+[_.-]\\d+[A-Za-z0-9_.-]*$", RegexOption.IGNORE_CASE)
    private val CHAPTER_WORD = Regex("^(?:chapter|chap|ch)\\s*\\.?\\s*(\\d+|[ivxlcdm]+)$", RegexOption.IGNORE_CASE)
    /** Only a leading label word; used by the picker, never by stored titles. */
    private val CHAPTER_PREFIX = Regex("^(?:chapter|chap|ch)\\.?\\s*", RegexOption.IGNORE_CASE)
    private val NUMBER_LEADING = Regex("^(\\d+)\\s*[.:–—-]\\s*", RegexOption.IGNORE_CASE)
    private val LONG_DIGIT_RUN = Regex("\\d{4,}")
    private val SLUG = Regex("^[A-Za-z0-9_.-]+$")
    private val VOWEL = Regex("[aeiou]", RegexOption.IGNORE_CASE)
    private val ALL_CAPS = Regex("^[A-Z][A-Z\\s0-9:'’.,!?-]{2,}$")

    /** Whitespace/tag cleanup shared by all formats. Does not decide whether a label is useful. */
    fun clean(value: String?): String = TAGS.replace(value.orEmpty(), "")
        .let(::decodeEntities)
        .replace(WHITESPACE, " ")
        .trim()
        .trim(':', '-', '–', '—', '.', ' ')

    /**
     * True when [value] is a bare roman numeral such as `I` or `XII`.
     *
     * A bare number in a random slug is an id, but a bare roman numeral in a real table of
     * contents is often the authored chapter label ("I, II, III ... XII"). Such a label must
     * survive as-is: collapsing it to "Chapter N" makes every entry look identical and
     * deduplication then deletes the chapters entirely.
     */
    fun isRomanNavLabel(value: String?): Boolean = ROMAN.matches(clean(value))

    fun isPlaceholder(value: String?): Boolean {
        val text = clean(value)
        if (text.isEmpty()) return true
        if (NUMERIC_ONLY.matches(text) || ROMAN.matches(text)) return true
        if (CHAPTER_ID.matches(text) || SLUG_WITH_DIGIT.matches(text)) return true
        if (!SLUG.matches(text)) return false
        // A slug with no spaces is only useful if it reads like words. A long digit run, or a
        // consonant-only token, is an id rather than a chapter name.
        if (LONG_DIGIT_RUN.containsMatchIn(text)) return true
        if (text.length >= 4 && !VOWEL.containsMatchIn(text)) return true
        val digitCount = text.count { it.isDigit() }
        return digitCount >= 3 && digitCount * 2 >= text.length
    }

    /**
     * Returns a readable label, falling back to `Chapter N` when the authored label is unusable.
     * [index] is zero-based and is used only for the fallback and for normalising a bare number.
     */
    fun normalize(value: String?, index: Int): String {
        val text = clean(value)
        val number = (index + 1).coerceAtLeast(1)
        // An authored roman label is a chapter name, not an id. Rewriting it here would make
        // every entry in a roman-numbered table of contents collapse to "Chapter N".
        if (isRomanNavLabel(text)) return text
        if (isPlaceholder(text)) return "Chapter $number"

        CHAPTER_ID.find(text)?.let { return "Chapter ${it.groupValues[1].toIntOrNull() ?: number}" }
        CHAPTER_WORD.find(text)?.let { return "Chapter ${chapterNumberToken(it.groupValues[1])}" }
        // "4: The Old House" reads better as "Chapter 4: The Old House" everywhere — the picker
        // gets its number from its own column, and the notification strips the word back off.
        NUMBER_LEADING.find(text)?.let {
            return "Chapter ${it.groupValues[1]}: ${clean(text.removeRange(it.range))}"
        }

        // Publishers often set the entire heading in capitals. Title case it so the picker does
        // not look like a string of shouting, while leaving mixed-case titles untouched.
        if (ALL_CAPS.matches(text)) {
            return text.lowercase().split(WHITESPACE).joinToString(" ") { word ->
                word.replaceFirstChar { it.uppercase() }
            }
        }
        return text
    }

    /**
     * Title shown in the chapter picker: the authored name or number with no added "Chapter"
     * prefix. The stored title is untouched — only this display form drops the word — so
     * backup/restore still matches the catalogue by its original label.
     */
    fun menuTitle(label: String, index: Int): String = displayTitle(label, index)

    /**
     * The one rule for the name printed in the Contents sheet and the reader top bar.
     *
     * A bare digit is never a chapter title. It is either a page number, a playOrder value or a
     * fallback that lost its "Chapter" word. Genuine authored labels pass through unchanged,
     * including roman numerals, and an unusable id falls back to a full "Chapter N" instead of
     * the naked index that v1.4.1 printed.
     */
    fun displayTitle(label: String, index: Int): String {
        val text = clean(label)
        val number = (index + 1).coerceAtLeast(1)
        if (text.isEmpty()) return "Chapter $number"
        if (isRomanNavLabel(text)) return text
        val normalized = normalize(text, index)
        val stripped = CHAPTER_PREFIX.replace(normalized, "")
            .trimStart()
            .trimStart(':', '-', '–', '—', '_', '#', ' ', '.')
        return stripped.ifBlank { normalized }
    }

    /**
     * EPUB nav labels are XML text, so publishers leave entities like `&#x2019;` and `&amp;`
     * unexpanded. Android's Html decoder is unavailable to the pure unit tests, so decode the
     * common numeric and named forms here. Unknown entities are left alone rather than dropped.
     */
    private fun decodeEntities(value: String): String = ENTITY.replace(value) { match ->
        when {
            match.groupValues[1].isNotBlank() ->
                runCatching { Char(match.groupValues[1].toInt()) }.getOrNull()?.toString() ?: match.value
            match.groupValues[2].isNotBlank() ->
                runCatching { Char(Integer.parseInt(match.groupValues[2], 16)) }
                    .getOrNull()?.toString() ?: match.value
            else -> NAMED_ENTITIES[match.groupValues[3].lowercase()] ?: match.value
        }
    }

    /**
     * Strict roman numeral value, or null when [raw] is not a well-formed numeral.
     *
     * `mix` or `ic` are made of roman letters but are not numerals; treating them as numbers
     * would let a fragment or heading match the wrong chapter during anchor fallback.
     */
    fun romanValueOrNull(raw: String): Int? {
        val token = raw.trim()
        if (token.isEmpty() || !STRICT_ROMAN.matches(token)) return null
        return romanValue(token).takeIf { it > 0 }
    }

    private val STRICT_ROMAN = Regex(
        "^m{0,4}(cm|cd|d?c{0,3})(xc|xl|l?x{0,3})(ix|iv|v?i{0,3})$",
        RegexOption.IGNORE_CASE
    )

    /** Converts a roman numeral to digits when possible, leaving authored numbers untouched. */
    private fun chapterNumberToken(raw: String): String =
        raw.toIntOrNull()?.toString() ?: romanValue(raw).takeIf { it > 0 }?.toString() ?: raw

    private fun romanValue(value: String): Int {
        val map = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        var total = 0
        var previous = 0
        for (char in value.uppercase().reversed()) {
            val current = map[char] ?: return -1
            if (current < previous) total -= current else total += current
            previous = current
        }
        return total
    }
}

package id.gerry.gbook

import android.text.Html
import id.gerry.gbook.ui.reader.TextSentences

// ---- Parsed import results --------------------------------------------------

/** Generic result of parsing an imported file's content. */
internal sealed class ParsedBook {
    abstract val rawText: String
    abstract val title: String?
    abstract val author: String?
    abstract val coverPath: String?
    open val chapters: List<Chapter> = emptyList()
}

/** Flat file (TXT/HTML) or PDF result. */
internal data class ParsedText(
    override val rawText: String,
    override val title: String? = null,
    override val author: String? = null,
    override val coverPath: String? = null,
    override val chapters: List<Chapter> = emptyList()
) : ParsedBook()

/** Structured EPUB result with metadata + cover. */
internal data class ParsedEbook(
    override val rawText: String,
    override val title: String?,
    override val author: String?,
    override val coverPath: String? = null,
    override val chapters: List<Chapter> = emptyList()
) : ParsedBook()

// ---- shared text utilities ---------------------------------------------------

private val BLANK_LINE = Regex("\\n\\s*\\n")

/** Kept only so existing libraries can be migrated away from the old paragraph boundaries. */
private val LEGACY_PARAGRAPH_BREAK = Regex("\\n\\s*\\n|(?<=[.!?])\\s+(?=[A-Z])")

private val PARAGRAPH_WHITESPACE = setOf('\u00A0', '\u2007', '\u202F', '\uFEFF', '\u200B')

/**
 * Splits running prose into readable paragraphs.
 *
 * A blank line is always a paragraph break. A single newline is a break only when the shared
 * sentence tokenizer also reports a sentence boundary there. That last rule matters on Android:
 * the old regex split after any period followed by whitespace and a capital, which turned
 * `Mrs.\nMacauley` into two paragraphs before the tokenizer could protect the abbreviation.
 */
internal fun splitParagraphs(text: String): List<String> =
    paragraphRanges(text).map { text.substring(it) }

/** Character ranges behind [splitParagraphs], so migrations can remap saved paragraph indexes. */
internal fun paragraphRanges(text: String): List<IntRange> {
    val blocks = ArrayList<IntRange>(4)
    var cursor = 0
    BLANK_LINE.findAll(text).forEach { match ->
        addParagraphRange(blocks, text, cursor, match.range.first)
        cursor = match.range.last + 1
    }
    addParagraphRange(blocks, text, cursor, text.length)

    val result = ArrayList<IntRange>(blocks.size)
    blocks.forEach { block ->
        val relative = splitWrappedBlock(text.substring(block))
        relative.forEach { range ->
            result += (block.first + range.first)..(block.first + range.last)
        }
    }
    return result
}

/** Paragraph ranges produced by the pre-v0.9.1 regex, used only by the one-time migration. */
internal fun legacyParagraphRanges(text: String): List<IntRange> {
    val result = ArrayList<IntRange>(4)
    var cursor = 0
    LEGACY_PARAGRAPH_BREAK.findAll(text).forEach { match ->
        addParagraphRange(result, text, cursor, match.range.first)
        cursor = match.range.last + 1
    }
    addParagraphRange(result, text, cursor, text.length)
    return result
}

/** Maps a paragraph index from the old boundary rules onto the new paragraph list. */
internal fun mapParagraphIndex(
    oldIndex: Int,
    oldRanges: List<IntRange>,
    newRanges: List<IntRange>
): Int {
    if (newRanges.isEmpty()) return 0
    if (oldRanges.isEmpty()) return oldIndex.coerceIn(0, newRanges.lastIndex)
    val anchor = oldRanges.getOrNull(oldIndex)?.first
        ?: return oldIndex.coerceIn(0, newRanges.lastIndex)
    val containing = newRanges.indexOfFirst { anchor in it.first..it.last }
    if (containing >= 0) return containing
    val next = newRanges.indexOfFirst { it.first >= anchor }
    return if (next >= 0) next else newRanges.lastIndex
}

private fun splitWrappedBlock(block: String): List<IntRange> {
    if (block.none { it == '\n' || it == '\r' }) {
        val single = ArrayList<IntRange>(1)
        addParagraphRange(single, block, 0, block.length)
        return single
    }
    val sentences = TextSentences.ranges(block)
    if (sentences.size < 2) {
        val single = ArrayList<IntRange>(1)
        addParagraphRange(single, block, 0, block.length)
        return single
    }

    val result = ArrayList<IntRange>(2)
    var start = 0
    for (index in 1 until sentences.size) {
        val gapStart = sentences[index - 1].last + 1
        val gapEnd = sentences[index].first
        if (gapStart < gapEnd && block.substring(gapStart, gapEnd).any { it == '\n' || it == '\r' }) {
            addParagraphRange(result, block, start, gapStart)
            start = gapEnd
        }
    }
    addParagraphRange(result, block, start, block.length)
    return result
}

private fun addParagraphRange(out: MutableList<IntRange>, text: String, from: Int, toExclusive: Int) {
    var start = from.coerceAtLeast(0)
    var end = toExclusive.coerceAtMost(text.length)
    while (start < end && isParagraphWhitespace(text[start])) start++
    while (end > start && isParagraphWhitespace(text[end - 1])) end--
    if (end - start > 1) out += start until end
}

private fun isParagraphWhitespace(char: Char): Boolean =
    char.isWhitespace() || char in PARAGRAPH_WHITESPACE

internal fun normalizeText(text: String): String = text
    .replace("\u00A0", " ")
    .replace(Regex("[ \\t]+"), " ")
    .replace(Regex("\\n{3,}"), "\n\n")
    .trim()

/** Strips HTML tags/Script/Style down to readable plain text. */
internal fun stripHtml(value: String): String = Html.fromHtml(
    value
        .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("</(p|div|h[1-6]|li|blockquote|br)>", RegexOption.IGNORE_CASE), "$0\n\n"),
    Html.FROM_HTML_MODE_LEGACY
).toString().trim()

internal fun queryName(context: android.content.Context, uri: android.net.Uri): String {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) return it.getString(0) }
    return uri.lastPathSegment ?: "Imported book"
}

internal fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 1 -> "${ms / 1000} sec"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
}

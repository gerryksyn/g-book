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
    /** Illustrations found in the file, already anchored to paragraph indexes. */
    open val images: List<BookImage> = emptyList()
}

/** Structured EPUB result with metadata + cover. */
internal data class ParsedEbook(
    override val rawText: String,
    override val title: String?,
    override val author: String?,
    override val coverPath: String? = null,
    override val chapters: List<Chapter> = emptyList(),
    override val images: List<BookImage> = emptyList()
) : ParsedBook()

// ---- shared text utilities ---------------------------------------------------

/** Candidate sentence break inside one small hard-wrapped block. The abbreviation guard decides. */
private val WRAPPED_SENTENCE_BREAK = Regex("(?<=[.!?])\\s+(?=[A-Z])")

/**
 * Splits running prose into readable paragraphs.
 *
 * A blank line is always a paragraph break. Inside a hard-wrapped block, a newline after a
 * period and before a capital starts a new paragraph only when the shared abbreviation guard
 * says the period really ends a sentence. That last rule matters on Android: the old regex split
 * after any period followed by whitespace and a capital, which turned `Mrs.\nMacauley` into two
 * paragraphs before the tokenizer could protect the abbreviation. This check is linear, so a
 * large library can be remapped without stalling the app.
 */
internal fun splitParagraphs(text: String): List<String> =
    paragraphRanges(text).map { text.substring(it) }

/** Character ranges behind [splitParagraphs], so migrations can remap saved paragraph indexes. */
internal fun paragraphRanges(text: String): List<IntRange> {
    val result = ArrayList<IntRange>(4)
    for (block in blankLineRanges(text)) {
        val relative = splitWrappedBlock(text.substring(block))
        relative.forEach { range ->
            result += (block.first + range.first)..(block.first + range.last)
        }
    }
    return result
}

/**
 * Paragraph ranges produced by the pre-v0.9.1 regex, used only by the one-time migration.
 *
 * This is a linear scan rather than `Regex.findAll` over the whole book. Android's ICU matcher
 * copies its input for every match, which made a 30,000-paragraph migration take minutes.
 */
internal fun legacyParagraphRanges(text: String): List<IntRange> {
    val result = ArrayList<IntRange>(4)
    var cursor = 0
    var index = 0
    while (index < text.length) {
        val blankEnd = blankLineEndAt(text, index)
        if (blankEnd > index) {
            addParagraphRange(result, text, cursor, index)
            cursor = blankEnd + 1
            index = cursor
            continue
        }
        val char = text[index]
        if (char == '.' || char == '!' || char == '?') {
            var after = index + 1
            while (after < text.length && isParagraphWhitespace(text[after])) after++
            if (after < text.length && text[after].isUpperCase()) {
                addParagraphRange(result, text, cursor, index + 1)
                cursor = after
                index = after
                continue
            }
        }
        index++
    }
    addParagraphRange(result, text, cursor, text.length)
    return result
}

/** Blank-line block ranges, found without a whole-book regex scan. */
private fun blankLineRanges(text: String): List<IntRange> {
    val result = ArrayList<IntRange>(4)
    var cursor = 0
    var index = 0
    while (index < text.length) {
        val blankEnd = blankLineEndAt(text, index)
        if (blankEnd > index) {
            addParagraphRange(result, text, cursor, index)
            cursor = blankEnd + 1
            index = cursor
            continue
        }
        index++
    }
    addParagraphRange(result, text, cursor, text.length)
    return result
}

/** End index of the second newline when a blank line starts at [index], otherwise -1. */
private fun blankLineEndAt(text: String, index: Int): Int {
    if (text[index] != '\n') return -1
    var cursor = index + 1
    while (cursor < text.length && text[cursor] != '\n' && isParagraphWhitespace(text[cursor])) cursor++
    return if (cursor < text.length && text[cursor] == '\n') cursor else -1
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

    val result = ArrayList<IntRange>(2)
    var start = 0
    WRAPPED_SENTENCE_BREAK.findAll(block).forEach { match ->
        val gap = block.substring(match.range)
        if (!gap.any { it == '\n' || it == '\r' }) return@forEach
        if (TextSentences.isAbbreviationEnd(block, match.range.first - 1)) return@forEach
        addParagraphRange(result, block, start, match.range.first)
        start = match.range.last + 1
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

private fun isParagraphWhitespace(char: Char): Boolean = TextSentences.isSoftWhitespace(char)

internal fun normalizeText(text: String): String = text
    .replace("\u00A0", " ")
    .replace(Regex("[ \\t]+"), " ")
    .replace(Regex("\\n{3,}"), "\n\n")
    .trim()

/**
 * Strips HTML tags, scripts, styles and document metadata down to readable plain text.
 *
 * `<head>` has to go as well as `<script>` and `<style>`. It holds `<title>`, and `Html.fromHtml`
 * renders that text, so every EPUB chapter used to begin with a duplicate of its own title as a
 * body paragraph.
 *
 * `<title>` and `<desc>` are removed on their own as well, not only inside `<head>`. A decorative
 * divider is often wrapped in inline SVG whose wrapper carries `<title>Unknown</title>`; that
 * element sits in the body, so the head pass never saw it and the converter's placeholder was
 * printed as a paragraph right beside the chapter heading. Neither element ever holds prose.
 */
internal fun stripHtml(value: String): String = Html.fromHtml(
    prepareHtml(value),
    Html.FROM_HTML_MODE_LEGACY
).toString().trim()

/**
 * The markup pass that runs before the platform parser: drops non-readable elements and turns
 * block ends into blank lines. Split out from [stripHtml] so the rules can be tested on the JVM,
 * where Android's `Html` parser is not available.
 */
internal fun prepareHtml(value: String): String = value
    .replace(NON_READABLE_MARKUP, " ")
    .replace(BLOCK_END, "$0\n\n")

/**
 * Elements that never contain readable prose.
 *
 * `<title>` and `<desc>` are listed separately from `<head>` because SVG wrappers put them in the
 * body. A `<head>` block is matched as a whole first so its `<style>` text cannot survive.
 */
private val NON_READABLE_MARKUP = Regex(
    "<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>|<head[\\s\\S]*?</head>|" +
        "<title[^>]*>[\\s\\S]*?</title>|<desc[^>]*>[\\s\\S]*?</desc>",
    RegexOption.IGNORE_CASE
)

private val BLOCK_END = Regex("</(p|div|h[1-6]|li|blockquote|br)>", RegexOption.IGNORE_CASE)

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

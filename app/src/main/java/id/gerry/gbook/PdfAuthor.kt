package id.gerry.gbook

/**
 * Author discovery for PDFs, ordered from authored metadata to careful guesses.
 *
 * PDF exporters frequently leave the Author field empty, and a surprising number write the
 * literal word "Unknown". This file holds the pure rules; [PdfBookParser] supplies the real
 * document information, XMP stream and first-page text, and the store reuses the same rules when
 * it upgrades books that were imported by an older build.
 */

/** Placeholder values that must never be shown as an author. */
private val GENERIC_AUTHORS = setOf(
    "unknown", "unknown author", "author unknown", "n/a", "na", "none", "null",
    "author", "anonymous", "-", "--", "not available", "unspecified"
)

/** True when a stored author is empty or one of the common PDF placeholders. */
internal fun isGenericAuthor(value: String?): Boolean {
    val clean = value?.trim().orEmpty()
    return clean.isEmpty() || clean.lowercase() in GENERIC_AUTHORS
}

private val XML_ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);")

private fun decodeXml(value: String): String = XML_ENTITY.replace(value) { match ->
    when (val token = match.groupValues[1]) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos" -> "'"
        "nbsp" -> " "
        else -> runCatching {
            val code = when {
                token.startsWith("#x") -> token.removePrefix("#x").toInt(16)
                token.startsWith("#") -> token.removePrefix("#").toInt(10)
                else -> return@replace token
            }
            if (code in 0x20..0x10FFFF) String(Character.toChars(code)) else " "
        }.getOrDefault(" ")
    }
}

private fun collapse(value: String): String = decodeXml(value)
    .replace(Regex("<[^>]+>"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()

private val DC_CREATOR = Regex("<dc:creator[^>]*>([\\s\\S]*?)</dc:creator>", RegexOption.IGNORE_CASE)
private val PDF_AUTHOR_ELEMENT = Regex("<pdf:Author[^>]*>([\\s\\S]*?)</pdf:Author>", RegexOption.IGNORE_CASE)
private val PDF_AUTHOR_ATTRIBUTE = Regex("pdf:Author\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
private val RDF_LI = Regex("<rdf:li[^>]*>([\\s\\S]*?)</rdf:li>", RegexOption.IGNORE_CASE)

/** Reads dc:creator or pdf:Author out of a raw XMP packet. */
internal fun authorFromXmp(xmp: String?): String? {
    if (xmp.isNullOrBlank()) return null
    val creators = DC_CREATOR.findAll(xmp).map { match ->
        val inner = match.groupValues[1]
        val items = RDF_LI.findAll(inner).map { collapse(it.groupValues[1]) }.toList()
        items.firstOrNull { it.isNotEmpty() } ?: collapse(inner)
    }.toList()
    creators.firstOrNull { plausibleName(it) }?.let { return it }

    val pdfAuthors = PDF_AUTHOR_ELEMENT.findAll(xmp)
        .map { collapse(it.groupValues[1]) }
        .toList()
    pdfAuthors.firstOrNull { plausibleName(it) }?.let { return it }

    return PDF_AUTHOR_ATTRIBUTE.findAll(xmp)
        .map { collapse(it.groupValues[1]) }
        .firstOrNull { plausibleName(it) }
}

private val NAME_WORD = "[A-ZÀ-Þ][\\p{L}'’.-]*"
private val BY_LINE = Regex("^\\s*by\\s+($NAME_WORD(?:\\s+$NAME_WORD){0,4})\\s*\\.?\\s*$", RegexOption.MULTILINE)
private val COPYRIGHT_BY = Regex(
    "copyright[^\\n]*?\\bby\\s+($NAME_WORD(?:\\s+$NAME_WORD){0,4})",
    RegexOption.IGNORE_CASE
)

private val NON_AUTHOR_WORDS = setOf(
    "all", "rights", "reserved", "press", "books", "publishing", "publisher",
    "edition", "first", "published", "printed", "copyright", "the", "and"
)

/** Conservative check so a heading or a sentence cannot become the author. */
internal fun plausibleName(value: String?): Boolean {
    val clean = value?.trim()?.trim('"', '\'', '.', ',') ?: return false
    if (isGenericAuthor(clean) || clean.length > 90) return false
    val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty() || words.size > 5) return false
    if (words.any { word -> word.lowercase() in NON_AUTHOR_WORDS }) return false
    return words.all { it.any { char -> char.isLetter() } }
}

/**
 * Keeps the longest plausible prefix of a captured name. A copyright regex can otherwise run
 * past the name into "All Rights Reserved", while initials such as J. K. Rowling stay intact.
 */
private fun bestNamePrefix(raw: String): String? {
    val words = collapse(raw).split(Regex("\\s+")).filter { it.isNotEmpty() }
    var best: String? = null
    for (end in 1..words.size) {
        val prefix = words.take(end).joinToString(" ")
        if (plausibleName(prefix)) best = prefix.trimEnd('.')
    }
    return best?.takeIf { plausibleName(it) }
}

/** Looks for "by Name" or "Copyright ... by Name" on the title and copyright pages. */
internal fun authorFromFirstPages(text: String?): String? {
    if (text.isNullOrBlank()) return null
    BY_LINE.findAll(text).mapNotNull { bestNamePrefix(it.groupValues[1]) }.firstOrNull()
        ?.let { return it }
    COPYRIGHT_BY.findAll(text).mapNotNull { bestNamePrefix(it.groupValues[1]) }.firstOrNull()
        ?.let { return it }
    return null
}

/** Handles "Title - Author.pdf" and "Title (Author).pdf" without guessing from a hyphenated title. */
internal fun authorFromFilename(filename: String?): String? {
    if (filename.isNullOrBlank()) return null
    val stem = filename.substringBeforeLast('.', filename).trim()
    val parenthesized = Regex("^(.*?)\\s*\\(([^()]+)\\)\\s*$").find(stem)
    if (parenthesized != null) {
        val candidate = parenthesized.groupValues[2].trim()
        if (plausibleName(candidate) && candidate.split(Regex("\\s+")).size >= 2) return candidate
    }
    val dashed = Regex("^(.*?)\\s+[-–—]\\s+(.+)$").find(stem)
    if (dashed != null) {
        val candidate = dashed.groupValues[2].trim()
        if (plausibleName(candidate) && candidate.split(Regex("\\s+")).size >= 2) return candidate
    }
    return null
}

/** First non-placeholder source wins. */
internal fun pickPdfAuthor(
    documentAuthor: String?,
    xmp: String?,
    firstPages: String?,
    filename: String
): String? {
    if (!isGenericAuthor(documentAuthor)) return documentAuthor?.trim()
    authorFromXmp(xmp)?.let { return it }
    authorFromFirstPages(firstPages)?.let { return it }
    authorFromFilename(filename)?.let { return it }
    return null
}

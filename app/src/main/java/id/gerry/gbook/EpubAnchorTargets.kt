package id.gerry.gbook

/**
 * Maps one authored `#fragment` to the block that carries it.
 *
 * A table-of-contents link can point at an empty `<a id="..."/>`, at the heading itself, or at a
 * span inside a heading. Counting paragraphs in the source text *before the anchor tag* was enough
 * when anchors always preceded their heading text, but `<h2>I<a id="v"/></h2>` then skipped past
 * the visible heading and landed on the first body paragraph. The anchor belongs to the enclosing
 * block, so the cutoff is the start of that block: both shapes now land on the heading the reader
 * can actually see.
 *
 * Pure JVM code only. It runs before any image or chapter state exists, so it cannot shift a saved
 * position or an illustration anchor.
 */
internal object EpubAnchorTargets {

    private val TAG = Regex("<(/?)([A-Za-z][A-Za-z0-9:_-]*)\\b([^>]*)>", RegexOption.IGNORE_CASE)

    /** Block elements that own a paragraph in [EpubText]'s walk. */
    private val BLOCK_TAGS = setOf(
        "address", "article", "aside", "blockquote", "dd", "div", "dl", "dt",
        "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6",
        "header", "hr", "li", "ol", "p", "pre", "section", "table", "tbody",
        "td", "tfoot", "th", "thead", "tr", "ul"
    )

    /**
     * Paragraph index of [fragment] in the text the importer stores, or null when the anchor does
     * not exist in this document. Callers add the document's own paragraph start.
     */
    fun paragraphIndex(source: String, fragment: String): Int? {
        val wanted = fragment.trim().ifEmpty { return null }
        val anchor = TAG.findAll(source).firstOrNull { match ->
            attribute(match.groupValues[3], "id") == wanted ||
                attribute(match.groupValues[3], "name") == wanted
        } ?: return null
        val blockStart = enclosingBlockStart(source, anchor.range.first)
        val before = source.substring(0, blockStart)
        return splitParagraphs(normalizeText(EpubText.toText(before))).size
    }

    /**
     * Start of the block that owns the tag at [tagStart]. If that tag is itself a block, it owns
     * the anchor; otherwise the innermost still-open block does. A self-closing block such as
     * `<hr/>` never becomes an owner.
     */
    private fun enclosingBlockStart(source: String, tagStart: Int): Int {
        val own = TAG.find(source, tagStart)?.takeIf { it.range.first == tagStart }
        if (own != null && own.groupValues[1].isEmpty() &&
            own.groupValues[2].lowercase() in BLOCK_TAGS &&
            !own.groupValues[3].trimEnd().endsWith("/")
        ) return tagStart

        val open = ArrayList<Pair<String, Int>>(4)
        TAG.findAll(source, 0).takeWhile { it.range.first < tagStart }.forEach { match ->
            val closing = match.groupValues[1] == "/"
            val tag = match.groupValues[2].lowercase()
            if (tag !in BLOCK_TAGS) return@forEach
            if (closing) {
                for (i in open.indices.reversed()) {
                    if (open[i].first == tag) {
                        open.subList(i, open.size).clear()
                        break
                    }
                }
            } else if (!match.groupValues[3].trimEnd().endsWith("/")) {
                open += tag to match.range.first
            }
        }
        return open.lastOrNull()?.second ?: tagStart
    }

    /** Attribute by local name, independent of quote style and XML namespace prefixes. */
    private fun attribute(attrs: String, name: String): String? =
        Regex("(?:^|\\s)(?:[A-Za-z0-9_]+:)?${Regex.escape(name)}\\s*=\\s*[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE)
            .find(attrs)?.groupValues?.get(1)?.let(EpubPaths::decode)?.trim()
}

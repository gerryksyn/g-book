package id.gerry.gbook

/**
 * Resolves an authored `#fragment` to the paragraph it points at.
 *
 * Anchors are collected by the extractor itself ([EpubText.annotatedWithAnchors]), so every name
 * maps onto the stored paragraph space directly: an `id`, a legacy `<a name="...">`, an `xml:id`,
 * a marker placed before, inside or after its heading, an empty `<a id="..."/>` / `<span id="...">`
 * or a wrapper such as `<div id>`, `<section id>` or `<hgroup id>` all resolve to the paragraph
 * that actually carries them. Names and fragments are URL-decoded and compared case-insensitively.
 *
 * When a fragment cannot be found at all (a converter renamed it, or it only survives in the NCX),
 * [fallbackIndex] matches it against the heading blocks of the target spine document in monotonic
 * document order, normalising roman numerals, chapter labels and whitespace. A document-order
 * cursor advances with every resolved entry, so a run of broken fragments can never stack several
 * chapters on paragraph 0 and hijack active-chapter detection.
 *
 * Pure JVM code only. It runs before any image or chapter state exists, so it cannot shift a saved
 * position or an illustration anchor.
 */
internal object EpubAnchorTargets {

    /** Normalised key for an anchor name or `#fragment`: decoded, trimmed, case-folded. */
    fun key(raw: String): String? =
        EpubPaths.decode(raw).trim().trimStart('#').trim().lowercase().ifEmpty { null }

    /** Anchor map of one content document: normalised name -> paragraph index. */
    fun anchors(source: String): Map<String, Int> =
        anchorsOf(extractEpubDocument(source).document.anchors)

    /** Anchor map from the extractor's anchors; the first occurrence of a duplicate id wins. */
    fun anchorsOf(anchors: List<EpubNamedAnchor>): Map<String, Int> {
        if (anchors.isEmpty()) return emptyMap()
        val map = HashMap<String, Int>(anchors.size * 2)
        anchors.forEach { anchor ->
            val key = key(anchor.name) ?: return@forEach
            if (!map.containsKey(key)) map[key] = anchor.paragraph
        }
        return map
    }

    /** Paragraph index for [fragment] inside the document that produced [anchors], or null. */
    fun lookup(anchors: Map<String, Int>, fragment: String): Int? {
        val wanted = key(fragment) ?: return null
        return anchors[wanted]
    }

    /**
     * Paragraph index of [fragment] in the text the importer stores, or null when the anchor does
     * not exist in this document. Callers add the document's own paragraph start.
     */
    fun paragraphIndex(source: String, fragment: String): Int? = lookup(anchors(source), fragment)

    /**
     * Heading paragraphs of one document: styled headings when the document has any, otherwise
     * short heading-like paragraphs, so legacy markup that bolds a title inside `<p>` still works.
     */
    fun headingIndexes(paragraphs: List<String>, annotation: AnnotatedText): List<Int> {
        if (paragraphs.isEmpty()) return emptyList()
        val semantics = annotation.semanticsFor(paragraphRanges(annotation.text))
        val styled = paragraphs.indices.filter { semantics.styleAt(it) == ParagraphStyle.HEADING }
        return styled.ifEmpty { paragraphs.indices.filter { EpubText.isHeadingLike(paragraphs[it]) } }
    }

    // ---- fallback matching ------------------------------------------------------------

    /** What a fragment or heading says: its letters/digits and, when present, its chapter number. */
    internal data class FragmentKey(val text: String, val number: Int?)

    private val SEPARATORS = Regex("[\\s_.\\-–—:]+")
    private val NON_ALNUM = Regex("[^a-z0-9]")
    private val TOKEN_SPLIT = Regex("[\\s.:_#-]+")
    private val LEADING_DIGITS = Regex("^(\\d+)")

    /** Leading label words such as "chapter 3", "ch03", "section-2" or "part_iv". */
    private val LABEL_WORDS = Regex(
        "^(?:(?:chapter|chap|ch|section|sec|part|book|volume|vol|act|unit|lesson|text)" +
            "(?=[\\s.:_#-]|\\d|$)[\\s.:_#-]*)+"
    )

    /** Parses a fragment or heading into a comparable key. */
    internal fun fragmentKey(raw: String): FragmentKey? {
        val decoded = EpubPaths.decode(raw).trim().trimStart('#').lowercase()
        if (decoded.isEmpty()) return null
        val cleaned = SEPARATORS.replace(decoded, " ").trim()
        val text = NON_ALNUM.replace(cleaned, "")
        val stripped = LABEL_WORDS.replace(cleaned, "").trim()
        val number = leadingNumber(stripped)
        return if (text.isEmpty() && number == null) null else FragmentKey(text, number)
    }

    private fun leadingNumber(text: String): Int? {
        if (text.isEmpty()) return null
        val token = text.split(TOKEN_SPLIT).firstOrNull { it.isNotEmpty() } ?: return null
        token.toIntOrNull()?.let { return it }
        ChapterTitles.romanValueOrNull(token)?.let { return it }
        LEADING_DIGITS.find(token)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        return null
    }

    /** True when [heading] names the same chapter as [key] by number or by exact words. */
    internal fun headingMatches(heading: String, key: FragmentKey): Boolean {
        val candidate = fragmentKey(ChapterTitles.clean(heading)) ?: return false
        if (key.number != null && candidate.number == key.number) return true
        return key.text.isNotEmpty() && candidate.text == key.text
    }

    /**
     * Paragraph index for a fragment that has no matching anchor in its document.
     *
     * Only headings after [after] are considered, and a heading that matches by chapter number or
     * words wins; otherwise the next heading after the cursor is used, and if no heading remains,
     * the paragraph right after the cursor. The result is always at or after `after + 1`, so a run
     * of unresolved entries walks forward through the document instead of collapsing onto
     * paragraph 0.
     */
    fun fallbackIndex(
        paragraphs: List<String>,
        headingIndexes: List<Int>,
        fragment: String,
        after: Int = -1
    ): Int? {
        if (paragraphs.isEmpty()) return null
        val last = paragraphs.lastIndex
        val cursor = after.coerceIn(-1, last)
        if (cursor >= last) return last
        val candidates = headingIndexes.filter { it in (cursor + 1)..last }.ifEmpty {
            if (headingIndexes.isEmpty()) {
                ((cursor + 1)..last).filter { EpubText.isHeadingLike(paragraphs[it]) }
            } else {
                emptyList()
            }
        }
        val key = fragmentKey(fragment)
        if (key != null) {
            candidates.firstOrNull { headingMatches(paragraphs[it], key) }?.let { return it }
        }
        candidates.firstOrNull()?.let { return it }
        // With no heading left to land on, step to the paragraph after the cursor. The very first
        // unresolved entry of a heading-less document skips paragraph 0 so broken fragments can
        // never stack on the first paragraph and hijack active-chapter detection.
        val next = (cursor + 1).coerceAtMost(last)
        return if (cursor < 0 && next == 0 && last > 0) 1 else next
    }
}

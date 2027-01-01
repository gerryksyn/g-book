package id.gerry.gbook

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.util.ArrayDeque

/**
 * Turns an EPUB content document into readable text, with Jsoup owning the markup.
 *
 * ## Why the DOM and not a regex
 *
 * The previous pipeline stripped markup with a handful of regular expressions and then handed the
 * result to `Html.fromHtml`. That worked until an element was nested, unclosed, or carried a
 * namespaced attribute: a decorative `<img>` reached the text as an object replacement character
 * (U+FFFC), and an SVG wrapper's `<title>Unknown</title>` became a body paragraph. Both are
 * structural problems, and a DOM answers them structurally.
 *
 * ## Order of operations
 *
 *  1. [EpubImages.mark] has already swapped every `<img>` / `<image>` for a private-use marker,
 *     so the illustrations are anchored before any element is dropped.
 *  2. Non-reading elements are removed here: `head`, `script`, `style`, `svg`, `img`, `nav`,
 *     `title`, `desc`. An illustration marker inside an SVG is lifted out to the parent first,
 *     otherwise dropping the wrapper would drop the anchor with it.
 *  3. What remains is walked as blocks, so `<p>` and `<h1>` stay separate paragraphs while
 *     inline markup collapses into the sentence it belongs to.
 *
 * U+FFFC cannot be produced by this path at all, because no platform HTML parser is involved. Any
 * character that arrives from the source file is removed as a final guard in [toText].
 */
internal object EpubText {

    /** Unicode Object Replacement Character, which a converter emits in place of an image. */
    const val OBJECT_REPLACEMENT = '\uFFFC'

    private val OBJECT_REPLACEMENT_RUN = Regex("\\uFFFC+")

    /** Spaces left behind where an object character was cut out, plus any doubled spacing. */
    private val MULTI_SPACE = Regex("[ \\t]{2,}")

    /**
     * Text written for a scene break. It is a paragraph of its own with a SCENE_BREAK role, so
     * the page can draw a divider and TTS can skip it completely. The bullets also make the
     * paragraph survive the splitter and stay addressable by chapter and illustration anchors.
     */
    const val SCENE_BREAK_TEXT = "• • •"

    /** Ornaments that publishers use inside a wrapper instead of a plain `<hr>`. */
    private val SCENE_ORNAMENT = Regex("[*•·⁂❦❧†‡—–_\\s]+")

    /** Internal note targets that are a reference even without an epub:type attribute. */
    private val NOTE_HREF = Regex("^#(?:note|fn|endnote)", RegexOption.IGNORE_CASE)

    /** Publisher class names that mean a scene break, whatever tag wraps them. */
    private val SCENE_CLASSES = setOf(
        "asterism", "scenebreak", "scene-break", "sectionbreak", "section-break",
        "separator", "divider", "ornament", "rule", "break"
    )

    /**
     * Standard figcaption semantics and the class names publishers use instead of the tag.
     * A figure-number class is caption semantics too: it classifies the block as CAPTION, but
     * the joining of number and description happens later in the flat stream, never here.
     */
    private val CAPTION_CLASSES = setOf(
        "caption", "cap", "figcap", "fcap", "figc", "fig-caption", "fig-cap",
        "figure-caption", "image-caption", "img-caption", "img-cap", "plate-caption",
        "illus", "credit", "fign", "fignum", "fig-num", "fig-number", "figure-number"
    )


    /**
     * Elements that never hold reading text.
     *
     * `title` and `desc` are listed on their own, not only inside `head`, because an SVG wrapper
     * keeps them in the body. `nav` is the document's own table of contents, never prose.
     */
    private const val NON_READING_SELECTOR = "head, script, style, img, image, object, nav, title, desc"

    /** Elements that start and end a paragraph of their own. */
    private val BLOCK_TAGS = setOf(
        "address", "article", "aside", "blockquote", "body", "dd", "div", "dl", "dt",
        "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr",
        "li", "main", "ol", "p", "pre", "section", "table", "tbody", "td", "tfoot", "th",
        "thead", "tr", "ul"
    )

    private val WHITESPACE = Regex("\\s+")

    /** Chapter-name candidates in the order they are trusted: headings, then the document title. */
    private val HEADING_SELECTORS = listOf("h1, h2, h3", "title", "h4, h5, h6")

    /** Longest string that still reads as a heading rather than a sentence. */
    private const val MAX_HEADING_CHARS = 80

    /** Most words a heading is expected to hold. */
    private const val MAX_HEADING_WORDS = 12

    /** A trailing character that marks prose or dialogue, which a heading never ends with. */
    private const val PROSE_ENDINGS = ".!?,;:\"'”’»…"

    /**
     * A duplicate heading is only dropped near the start of a section, because that is the shape a
     * converter produces: the same title emitted twice before the text begins.
     */
    const val SECTION_HEADING_WINDOW = 3

    /** Whole document to plain text: blocks separated by blank lines, inline markup collapsed. */
    fun toText(html: String): String = annotated(html).text

    /** Extracted text plus the named anchors found in it, in the same coordinate space. */
    internal data class WalkedText(
        val text: AnnotatedText,
        /** One range per `id` / `name` / `xml:id`, starting at the offset of its block. */
        val anchors: List<TaggedRange<String>> = emptyList()
    )

    /**
     * Same walk as [toText], with block roles and inline emphasis recorded against the returned
     * text. Both come from one pass, so a span can never point at a character the plain-text
     * pipeline removed. TTS ranges and sentence boundaries stay untouched.
     */
    fun annotated(html: String): AnnotatedText = annotatedWithAnchors(html).text

    /**
     * [annotated] plus every named anchor, mapped onto the same text.
     *
     * Anchors are collected during the walk itself, so an `id` on a wrapper, an empty
     * `<a id="..."/>` / `<a name="...">` marker or an `xml:id` on a heading all point at the
     * paragraph that actually carries them in the stored text. A marker on an empty element is
     * carried forward to the next block that emits text, never dropped and never mapped back to
     * the start of the document.
     */
    fun annotatedWithAnchors(html: String): WalkedText {
        val document = Jsoup.parse(html)
        liftIllustrationMarkers(document)
        document.select(NON_READING_SELECTOR).remove()
        removeFootnoteApparatus(document)
        val out = StringBuilder(html.length / 2)
        val blocks = ArrayList<TaggedRange<ParagraphStyle>>(8)
        val inline = ArrayList<TaggedRange<InlineEmphasis>>(16)
        val markers = ArrayList<TaggedRange<String>>(8)
        val anchors = ArrayList<TaggedRange<String>>(8)
        val pendingAnchors = ArrayList<String>(4)
        walk(
            document.body() ?: document, out, blocks, inline, markers, anchors, pendingAnchors,
            ListNumbering()
        )
        // Caption coalescing is a pure pass on the flat item stream, never a rewrite of the DOM.
        // It runs before the items are joined into text, so no offset, chapter bound or image
        // anchor exists yet that a merge could shift.
        val flat = CaptionStream.fromWalk(out.toString(), blocks, inline, markers, anchors)
        val streamed = CaptionStream.normalize(flat)
        val rebuilt = CaptionStream.toWalk(streamed)
        // Nested blocks each close themselves, so the joins can stack up; one blank line is the
        // only separator this pipeline means to produce. Normalisation travels with the ranges.
        return normalizeMapped(rebuilt.text, objectReplacement = true).let { mapped ->
            WalkedText(
                text = AnnotatedText(
                    text = mapped.text,
                    blocks = remapRanges(rebuilt.blocks, mapped),
                    inline = remapRanges(rebuilt.inline, mapped),
                    listMarkers = remapRanges(rebuilt.markers, mapped)
                ),
                // An anchor only needs its start offset; mapping the start keeps it alive even
                // when the block opens on a sentinel that normalisation collapses.
                anchors = rebuilt.anchors.map { range ->
                    val at = mapped.offsetAt(range.start).coerceIn(0, mapped.text.length)
                    TaggedRange(at, at, range.value)
                }
            )
        }
    }

    /** One line of plain text, used for titles, authors and chapter names. */
    fun plainText(html: String): String = Jsoup.parse(html).text().trim()

    /** Chapter-name candidates from one document, most trustworthy first. */
    fun headingCandidates(html: String): List<String> {
        val document = Jsoup.parse(html)
        return HEADING_SELECTORS.flatMap { selector ->
            document.select(selector).map { it.text().trim() }
        }.filter { it.isNotEmpty() }
    }

    /**
     * Removes every object replacement character, which is never part of a book's prose.
     *
     * The character stood in for an image, so it is replaced by a space rather than by nothing:
     * `word\uFFFCword` must not become one word. The spacing that leaves behind is collapsed in
     * the same pass, because the importer already collapses it everywhere else.
     */
    fun stripObjectReplacement(text: String): String =
        if (text.indexOf(OBJECT_REPLACEMENT) < 0) {
            text
        } else {
            text.replace(OBJECT_REPLACEMENT_RUN, " ").replace(MULTI_SPACE, " ")
        }

    /**
     * True when [value] reads as a heading: short, unpunctuated and made of words.
     *
     * The punctuation check is what keeps dialogue safe. `"Come in."` and `"No!"` end a sentence,
     * so a repeated line of speech is never mistaken for a duplicated title.
     */
    fun isHeadingLike(value: String): Boolean {
        val text = value.trim()
        if (text.isEmpty() || text.length > MAX_HEADING_CHARS) return false
        if (text.last() in PROSE_ENDINGS) return false
        if (text.none { it.isLetter() }) return false
        return text.split(WHITESPACE).size <= MAX_HEADING_WORDS
    }

    /** True when [current] repeats [previous] and both read as headings. */
    fun isDuplicateHeading(previous: String?, current: String): Boolean {
        if (previous == null) return false
        if (!isHeadingLike(current) || !isHeadingLike(previous)) return false
        return previous.trim().equals(current.trim(), ignoreCase = true)
    }

    /**
     * Indexes to drop from [paragraphs]: a heading repeated at the start of a section.
     *
     * [sectionStarts] are the paragraph indexes where a section begins. A pair is only considered
     * within [SECTION_HEADING_WINDOW] paragraphs of one of them, which is exactly where a
     * converter doubles a title and nowhere a writer repeats a line of dialogue.
     */
    fun duplicateHeadingIndexes(paragraphs: List<String>, sectionStarts: Set<Int>): List<Int> {
        if (paragraphs.size < 2) return emptyList()
        val starts = sectionStarts.filter { it in paragraphs.indices }.sorted()
        if (starts.isEmpty()) return emptyList()
        val dropped = ArrayList<Int>(2)
        var startCursor = 0
        for (index in 1 until paragraphs.size) {
            while (startCursor + 1 < starts.size && starts[startCursor + 1] <= index) startCursor++
            if (index - starts[startCursor] >= SECTION_HEADING_WINDOW) continue
            if (isDuplicateHeading(paragraphs[index - 1], paragraphs[index])) dropped += index
        }
        return dropped
    }

    /**
     * Lifts illustration markers out of an SVG wrapper before the wrapper is dropped.
     *
     * A decorative divider is often `<svg><title>Unknown</title><image xlink:href=.../></svg>`.
     * The marker for that `<image>` lives inside the element the cleanup removes, so it is copied
     * into a text node in the SVG's place. Without this the illustration would lose its anchor
     * and every later image in the document would shift up by one paragraph.
     */
    private fun liftIllustrationMarkers(document: Document) {
        val svgs = document.select("svg")
        if (svgs.isEmpty()) return
        svgs.forEach { svg ->
            val markers = EpubImages.markersIn(svg.wholeText())
            if (markers.isEmpty()) {
                svg.remove()
            } else {
                svg.replaceWith(TextNode(markers))
            }
        }
    }

    /** Explicit caption semantics in the markup, which are classification, not merging. */
    private fun hasCaptionSemantics(element: Element): Boolean =
        element.normalName() == "figcaption" ||
            element.hasAttributeValue("type", "role") { value ->
                value.equals("caption", ignoreCase = true) ||
                    value.equals("doc-caption", ignoreCase = true)
            } || hasClass(element, CAPTION_CLASSES)

    /**
     * Roles that must never become CAPTION, whatever class a publisher puts on them. A heading,
     * list item, quotation or scene break keeps its semantic even if its class says "caption".
     */
    private fun isProtectedCaptionRole(element: Element): Boolean {
        val tag = element.normalName()
        return isHeadingElement(element) || tag == "li" || tag == "ul" || tag == "ol" ||
            tag == "blockquote" || isQuoteClass(element) || tag == "hr" || isSceneBreakWrapper(element)
    }

    /** True for `<figcaption>` and for the usual publisher caption classes. */
    private fun isCaptionElement(element: Element): Boolean =
        !isProtectedCaptionRole(element) && hasCaptionSemantics(element)

    /** Class token match, including publisher compounds such as `plate-caption` and `calibre5`. */
    private fun hasClass(element: Element, names: Set<String>): Boolean =
        element.className().split(WHITESPACE).any { token ->
            names.any { name -> token.contains(name, ignoreCase = true) }
        }

    /** Standard publisher class names that mean a quotation, whatever tag wraps them. */
    private val QUOTE_CLASSES = setOf("blockquote", "extract", "quote", "epigraph")

    private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    /**
     * True for every element that is a heading block.
     *
     * Beyond `<h1>`-`<h6>`, EPUB 3 books group a chapter's ordinal and title as `<p>` blocks
     * inside `<hgroup>` (the shape Standard Ebooks emits: `<hgroup><h2 epub:type="ordinal">I</h2>
     * <p epub:type="title">Title</p></hgroup>`), and title pages put a title / subtitle paragraph
     * inside `<header>`. Without this, the title line beneath the numeral was extracted as body
     * prose and the chapter read as a lone numeral followed by an ordinary paragraph. Only
     * paragraphs that are direct children of an `<hgroup>`, or typed / classed title paragraphs
     * inside a `<header>`, are promoted, so ordinary body prose can never match.
     */
    private fun isHeadingElement(element: Element): Boolean {
        val tag = element.normalName()
        if (tag in HEADING_TAGS) return true
        if (tag != "p" && tag != "div") return false
        val parent = element.parent() ?: return false
        when (parent.normalName()) {
            "hgroup" -> return true
            "header" -> {
                if (element.hasAttributeValue("type", "role") { value ->
                        value.equals("title", true) || value.equals("subtitle", true) ||
                            value.equals("ordinal", true) || value.equals("fulltitle", true)
                    }
                ) return true
                return element.className().split(WHITESPACE).any { token ->
                    token.equals("title", true) || token.equals("subtitle", true) ||
                        token.equals("sub-heading", true)
                }
            }
            else -> return false
        }
    }

    /** Depth-first walk that keeps block boundaries and collapses inline whitespace. */
    private fun walk(
        node: Node,
        out: StringBuilder,
        blocks: MutableList<TaggedRange<ParagraphStyle>>,
        inline: MutableList<TaggedRange<InlineEmphasis>>,
        markers: MutableList<TaggedRange<String>>,
        anchors: MutableList<TaggedRange<String>>,
        pendingAnchors: MutableList<String>,
        numbering: ListNumbering
    ) {
        when (node) {
            is TextNode -> appendCollapsed(out, node.wholeText)
            is Element -> {
                val tag = node.normalName()
                // Named anchors belong to the paragraph that carries them. They are queued here
                // and attached when a block emits visible text, so an empty marker or a wrapper
                // that turns out to hold no prose carries forward to the next real paragraph.
                collectAnchors(node, pendingAnchors)
                if (tag == "br") {
                    out.append(LINE_BREAK_SENTINEL)
                    return
                }
                if (tag == "hr" || isSceneBreakWrapper(node)) {
                    out.append(BLOCK_BREAK_SENTINEL)
                    val start = out.length
                    out.append(SCENE_BREAK_TEXT)
                    blocks += TaggedRange(start, out.length, ParagraphStyle.SCENE_BREAK)
                    attachAnchors(anchors, pendingAnchors, start)
                    out.append(BLOCK_BREAK_SENTINEL)
                    return
                }
                val block = tag in BLOCK_TAGS
                val anchorBlock = block && tag != "body"
                val list = tag == "ol" || tag == "ul"
                if (list) numbering.push(tag, node)
                if (block) out.append(BLOCK_BREAK_SENTINEL)
                val blockStart = out.length
                val marker = if (tag == "li") numbering.markerFor(node) else ""
                val style = when {
                    tag == "li" -> ParagraphStyle.LIST_ITEM
                    tag == "figcaption" || isCaptionElement(node) -> ParagraphStyle.CAPTION
                    tag == "blockquote" || isQuoteClass(node) -> ParagraphStyle.BLOCKQUOTE
                    isHeadingElement(node) -> ParagraphStyle.HEADING
                    else -> null
                }
                val emphasis = when (tag) {
                    "em", "i" -> InlineEmphasis.ITALIC
                    "strong", "b" -> InlineEmphasis.BOLD
                    else -> null
                }
                val inlineStart = out.length
                node.childNodes().forEach {
                    walk(it, out, blocks, inline, markers, anchors, pendingAnchors, numbering)
                }
                if (emphasis != null && out.length > inlineStart) {
                    inline += TaggedRange(inlineStart, out.length, emphasis)
                }
                if (style != null && out.length > blockStart) {
                    blocks += TaggedRange(blockStart, out.length, style)
                }
                if (marker.isNotEmpty() && out.length > blockStart) {
                    markers += TaggedRange(blockStart, out.length, marker)
                }
                if (anchorBlock && out.length > blockStart) {
                    attachAnchors(anchors, pendingAnchors, blockStart)
                }
                if (block) out.append(BLOCK_BREAK_SENTINEL)
                if (list) numbering.pop()
            }
            else -> node.childNodes().forEach {
                walk(it, out, blocks, inline, markers, anchors, pendingAnchors, numbering)
            }
        }
    }

    /**
     * Queues every named anchor an element carries: `id`, `xml:id` (or any namespaced id) and the
     * legacy `name` on `<a>`. `data-id` and other hyphenated attributes are not anchors.
     */
    private fun collectAnchors(element: Element, pending: MutableList<String>) {
        val isLink = element.normalName() == "a"
        element.attributes().forEach { attribute ->
            val key = attribute.key.lowercase()
            val named = key == "id" || key.endsWith(":id") || (isLink && (key == "name" || key.endsWith(":name")))
            if (!named) return@forEach
            val value = attribute.value.trim()
            if (value.isNotEmpty()) pending += value
        }
    }

    /** Attaches every queued anchor to the block that starts at [offset] in the walk output. */
    private fun attachAnchors(
        anchors: MutableList<TaggedRange<String>>,
        pending: MutableList<String>,
        offset: Int
    ) {
        if (pending.isEmpty()) return
        pending.forEach { anchors += TaggedRange(offset, offset + 1, it) }
        pending.clear()
    }

    /**
     * Ordered and unordered list state for one document.
     *
     * A stack is used because publishers nest lists inside list items. An ordered level carries
     * the next number, an unordered level carries a sentinel. `start` and `value` are honoured so
     * a list that resumes at 7 does not begin again at 1.
     */
    private class ListNumbering {
        private val levels = ArrayDeque<Int>()

        fun push(tag: String, element: Element) {
            val start = if (tag == "ol") (element.attr("start").toIntOrNull() ?: 1) - 1 else UNORDERED
            levels.addLast(start)
        }

        fun pop() {
            if (!levels.isEmpty()) levels.removeLast()
        }

        fun markerFor(item: Element): String {
            val top = levels.lastOrNull() ?: return "•"
            if (top == UNORDERED) return "•"
            val explicit = item.attr("value").toIntOrNull()
            val number = if (explicit != null) {
                explicit
            } else {
                top + 1
            }
            levels.removeLast()
            levels.addLast(number)
            return "$number."
        }

        companion object {
            private const val UNORDERED = Int.MIN_VALUE
        }
    }

    /**
     * Namespaced attributes such as `epub:type` are stored under different keys by HTML and XML
     * parsers. Walking the attribute list by local name keeps either spelling working.
     */
    private fun Element.hasAttributeValue(vararg localNames: String, matches: (String) -> Boolean): Boolean =
        attributes().any { attribute ->
            val key = attribute.key.lowercase()
            localNames.any { name -> key == name || key.endsWith(":$name") } && matches(attribute.value)
        }

    /** A wrapper whose entire text is an ornamental glyph means a scene break, never prose. */
    private fun isSceneBreakWrapper(element: Element): Boolean {
        if (element.className().split(WHITESPACE).none { token ->
                SCENE_CLASSES.any { token.equals(it, ignoreCase = true) || token.startsWith(it, ignoreCase = true) }
            }
        ) return false
        val text = element.text().trim()
        return text.isNotEmpty() && SCENE_ORNAMENT.matches(text)
    }

    /**
     * Removes the footnote apparatus before any text is collected.
     *
     * Footnote links are removed with their `<sup>` wrapper when one exists, and a bare superscript
     * reference is removed too. Letters are deliberately kept, so `19<sup>th</sup>` and
     * `May 1<sup>st</sup>` still read as prose. Footnote and endnote asides leave with their whole
     * body, so nothing can be spoken in the middle of a paragraph.
     */
    private fun removeFootnoteApparatus(document: Document) {
        document.select("aside").forEach { aside ->
            if (aside.hasAttributeValue("type", "role") { type ->
                    type.contains("footnote", ignoreCase = true) ||
                        type.contains("endnote", ignoreCase = true)
                }
            ) aside.remove()
        }
        document.select("a").forEach { link ->
            val href = link.attr("href")
            if (link.hasAttributeValue("type", "role") { type ->
                    type.equals("noteref", ignoreCase = true) ||
                        type.contains("doc-noteref", ignoreCase = true)
                } || NOTE_HREF.containsMatchIn(href)
            ) link.remove()
        }
        document.select("sup").forEach { sup ->
            val content = sup.text().trim()
            val reference = content.all { it.isDigit() || it in "*†‡※" }
            if (content.isEmpty() || sup.selectFirst("a") != null || reference) sup.remove()
        }
    }

    /** Class token match, so `extract`, `blockquote` and `epigraph` survive extra classes. */
    private fun isQuoteClass(element: Element): Boolean =
        element.className().split(WHITESPACE).any { token ->
            QUOTE_CLASSES.any { token.equals(it, ignoreCase = true) || token.startsWith(it, ignoreCase = true) }
        }

    /**
     * Appends text with every run of whitespace collapsed to one space.
     *
     * XHTML is usually pretty-printed, so the newlines and indentation between tags are formatting
     * rather than content. Collapsing here is what keeps one `<p>` one paragraph; the paragraph
     * break comes from the block walk above, not from the source file's line wrapping.
     */
    private fun appendCollapsed(out: StringBuilder, text: String) {
        var atSpace = out.isEmpty() || out.last().isWhitespace() ||
            out.last() == BLOCK_BREAK_SENTINEL || out.last() == LINE_BREAK_SENTINEL
        for (char in text) {
            when {
                // Publishers put invisible formatting inside figure numbers. It is normalised
                // here, before any offset is recorded, so a label such as `9\u200B.` still reads
                // as a label in the flat caption pass.
                char == '\u00AD' -> Unit // soft hyphen carries no reading text
                char == ' ' || char == '\t' || char == '\n' || char == '\r' ||
                    char == '\u00A0' || char == '\u200B' || char == '\uFEFF' ||
                    char in '\u2000'..'\u200A' || char == '\u202F' ||
                    char == '\u205F' || char == '\u3000' -> {
                    if (!atSpace) {
                        out.append(' ')
                        atSpace = true
                    }
                }
                else -> {
                    out.append(char)
                    atSpace = false
                }
            }
        }
    }
}

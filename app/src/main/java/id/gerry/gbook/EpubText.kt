package id.gerry.gbook

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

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
     * Elements that never hold reading text.
     *
     * `title` and `desc` are listed on their own, not only inside `head`, because an SVG wrapper
     * keeps them in the body. `nav` is the document's own table of contents, never prose.
     */
    private const val NON_READING_SELECTOR = "head, script, style, img, nav, title, desc"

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

    /**
     * Same walk as [toText], with block roles and inline emphasis recorded against the returned
     * text. Both come from one pass, so a span can never point at a character the plain-text
     * pipeline removed. TTS ranges and sentence boundaries stay untouched.
     */
    fun annotated(html: String): AnnotatedText {
        val document = Jsoup.parse(html)
        liftIllustrationMarkers(document)
        document.select(NON_READING_SELECTOR).remove()
        val out = StringBuilder(html.length / 2)
        val blocks = ArrayList<TaggedRange<ParagraphStyle>>(8)
        val inline = ArrayList<TaggedRange<InlineEmphasis>>(16)
        walk(document.body() ?: document, out, blocks, inline)
        // Nested blocks each close themselves, so the joins can stack up; one blank line is the
        // only separator this pipeline means to produce. Normalisation travels with the ranges.
        return normalizeMapped(out.toString(), objectReplacement = true).let { mapped ->
            AnnotatedText(
                text = mapped.text,
                blocks = remapRanges(blocks, mapped),
                inline = remapRanges(inline, mapped)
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

    /** Standard publisher class names that mean a quotation, whatever tag wraps them. */
    private val QUOTE_CLASSES = setOf("blockquote", "extract", "quote", "epigraph")

    private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    /** Depth-first walk that keeps block boundaries and collapses inline whitespace. */
    private fun walk(
        node: Node,
        out: StringBuilder,
        blocks: MutableList<TaggedRange<ParagraphStyle>>,
        inline: MutableList<TaggedRange<InlineEmphasis>>
    ) {
        when (node) {
            is TextNode -> appendCollapsed(out, node.wholeText)
            is Element -> {
                val tag = node.normalName()
                if (tag == "br") {
                    out.append('\n')
                    return
                }
                val block = tag in BLOCK_TAGS
                if (block) out.append(BLOCK_BREAK)
                val blockStart = out.length
                val style = when {
                    tag == "blockquote" || isQuoteClass(node) -> ParagraphStyle.BLOCKQUOTE
                    tag in HEADING_TAGS -> ParagraphStyle.HEADING
                    else -> null
                }
                val emphasis = when (tag) {
                    "em", "i" -> InlineEmphasis.ITALIC
                    "strong", "b" -> InlineEmphasis.BOLD
                    else -> null
                }
                val inlineStart = out.length
                node.childNodes().forEach { walk(it, out, blocks, inline) }
                if (emphasis != null && out.length > inlineStart) {
                    inline += TaggedRange(inlineStart, out.length, emphasis)
                }
                if (style != null && out.length > blockStart) {
                    blocks += TaggedRange(blockStart, out.length, style)
                }
                if (block) out.append(BLOCK_BREAK)
            }
            else -> node.childNodes().forEach { walk(it, out, blocks, inline) }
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
        var atSpace = out.isEmpty() || out.last().isWhitespace()
        for (char in text) {
            if (char == ' ' || char == '\t' || char == '\n' || char == '\r' || char == '\u00A0') {
                if (!atSpace) {
                    out.append(' ')
                    atSpace = true
                }
            } else {
                out.append(char)
                atSpace = false
            }
        }
    }

    private const val BLOCK_BREAK = "\n\n"
}

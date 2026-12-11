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

    /** Standard figcaption semantics and the class names publishers use instead of the tag. */
    private val CAPTION_CLASSES = setOf(
        "caption", "cap", "figcap", "fcap", "figc", "fig-caption", "fig-cap",
        "figure-caption", "image-caption", "img-caption", "img-cap", "plate-caption",
        "illus", "credit"
    )

    /** Classes that hold only a figure number or label, for example `9.` or `Fig. 9`. */
    private val FIGURE_NUMBER_CLASSES = setOf(
        "fign", "fignum", "fig-num", "fig-number", "figure-number", "number", "label"
    )

    /** Wrappers that reliably mean a plate rather than an ordinary section of prose. */
    private val FIGURE_WRAPPER_CLASSES = setOf(
        "figure", "fig", "plate", "image", "img", "illustration", "illus"
    )

    /** Longest block still considered a caption rather than body prose. */
    private const val MAX_CAPTION_CHARS = 400

    /** Internal attribute set on blocks the caption normaliser has classified. */
    private const val CAPTION_ATTR = "data-gbook-caption"

    /** A standalone figure number or label, with or without a trailing mark. */
    private val FIGURE_LABEL = Regex(
        "^(?:\\d+[.):]?|" +
            "(?:fig(?:ure)?|plate|map|photo|illustration|illus|diagram|chart|image|table)" +
            "\\.?\\s+(?:\\d+(?:\\.\\d+)*|[ivxlcdm]+)[.):]?)$",
        RegexOption.IGNORE_CASE
    )

    /** A figure label at the start of a sentence, followed by the description. */
    private val LEADING_FIGURE_LABEL = Regex(
        "^(?:\\d+[.):]?|" +
            "(?:fig(?:ure)?|plate|map|photo|illustration|illus|diagram|chart|image|table)" +
            "\\.?\\s+(?:\\d+(?:\\.\\d+)*|[ivxlcdm]+)[.):]?)(?=\\s)",
        RegexOption.IGNORE_CASE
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

    /**
     * Same walk as [toText], with block roles and inline emphasis recorded against the returned
     * text. Both come from one pass, so a span can never point at a character the plain-text
     * pipeline removed. TTS ranges and sentence boundaries stay untouched.
     */
    fun annotated(html: String): AnnotatedText {
        val document = Jsoup.parse(html)
        liftIllustrationMarkers(document)
        normalizeCaptions(document)
        document.select(NON_READING_SELECTOR).remove()
        removeFootnoteApparatus(document)
        val out = StringBuilder(html.length / 2)
        val blocks = ArrayList<TaggedRange<ParagraphStyle>>(8)
        val inline = ArrayList<TaggedRange<InlineEmphasis>>(16)
        val markers = ArrayList<TaggedRange<String>>(8)
        walk(document.body() ?: document, out, blocks, inline, markers, ListNumbering())
        // Nested blocks each close themselves, so the joins can stack up; one blank line is the
        // only separator this pipeline means to produce. Normalisation travels with the ranges.
        return normalizeMapped(out.toString(), objectReplacement = true).let { mapped ->
            AnnotatedText(
                text = mapped.text,
                blocks = remapRanges(blocks, mapped),
                inline = remapRanges(inline, mapped),
                listMarkers = remapRanges(markers, mapped)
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

    /**
     * Applies the three caption layers while the DOM is still mutable, then coalesces any pair of
     * adjacent caption blocks where the first is a standalone figure label. Every rewrite happens
     * before [walk] records a single offset, so merging cannot shift chapter bounds, illustration
     * anchors or inline emphasis. Empty spacers are ignored throughout.
     */
    private fun normalizeCaptions(document: Document) {
        mergeExplicitFigureNumbers(document)
        normalizeFigureContainers(document)
        normalizePostImageCaptions(document)
        mergeAdjacentCaptionBlocks(document)
        flattenCaptionContainers(document)
        collapseCaptionInternalBreaks(document)
    }

    /** Layer 1. Caption semantics in the markup, with a leading number merged into the caption. */
    private fun mergeExplicitFigureNumbers(document: Document) {
        document.body()?.select("*")?.forEach { caption ->
            if (!isCaptionElement(caption)) return@forEach
            caption.children().toList().forEach { child ->
                if (isFigureNumberElement(child)) {
                    val following = child.nextSibling()
                    if (following !is TextNode || following.wholeText.firstOrNull()?.isWhitespace() != true) {
                        child.after(TextNode(" "))
                    }
                }
            }
            var previous = previousMeaningfulSibling(caption)
            while (previous is Element && isFigureNumberElement(previous)) {
                mergeFigureLabelIntoCaption(previous, caption)
                previous = previousMeaningfulSibling(caption)
            }
        }
    }

    /**
     * Layer 2. A figure wrapper with one or two short text blocks is a caption container, even
     * when the blocks are unclassed or carry generic converter classes. Large containers with
     * more blocks are left alone because they hold body prose.
     */
    private fun normalizeFigureContainers(document: Document) {
        document.body()?.select("*")?.filter(::isFigureWrapper)?.forEach { wrapper ->
            val children = meaningfulBlockChildren(wrapper)
            val blocks = children.filter { !containsMarker(it) }
            // The plate is one child; at most two short text children belong to it. Anything
            // longer or more numerous means this is a section wrapper holding body prose.
            if (blocks.isEmpty() || blocks.size > 2 || blocks.any { !isPlainShortTextBlock(it) }) return@forEach
            if (blocks.size == 2 && isFigureNumberElement(blocks[0])) {
                mergeFigureLabelIntoCaption(blocks[0], blocks[1])
            } else {
                blocks.forEach(::markCaption)
            }
        }
    }

    /**
     * Layer 3. Unclassed HTML: an illustration followed by a standalone label and a short
     * description, or by one short paragraph that already begins with a figure label. Ordinary
     * prose after a captionless plate is never reclassified.
     */
    private fun normalizePostImageCaptions(document: Document) {
        val body = document.body() ?: return
        illustrationBlocks(body).forEach { illustration ->
            if (illustration is Element && isFigureWrapper(illustration)) return@forEach
            val siblings = meaningfulFollowingNodes(illustration, 2)
            val first = siblings.firstOrNull() as? Element ?: return@forEach
            if (containsMarker(first) || !isPlainShortTextBlock(first)) return@forEach
            val text = first.text().trim()
            if (leadingFigureLabel(text) != null) {
                markCaption(first)
                return@forEach
            }
            if (!isFigureNumberText(text)) return@forEach
            val second = siblings.getOrNull(1) as? Element ?: return@forEach
            if (!containsMarker(second) && isPlainShortTextBlock(second)) {
                mergeFigureLabelIntoCaption(first, second)
            }
        }
    }

    /**
     * Universal caption merge. After the three explicit layers have classified captions, walk every
     * caption or figure container and coalesce a pair of adjacent blocks when the first is a
     * standalone figure label and the second is a caption or a short plain paragraph.
     */
    private fun mergeAdjacentCaptionBlocks(document: Document) {
        val body = document.body() ?: return
        val containers = body.select("*").filter { isCaptionElement(it) || isFigureWrapper(it) }.toMutableList()
        containers.add(body)
        containers.forEach { mergeCaptionPairsIn(it) }
    }

    private fun mergeCaptionPairsIn(container: Element) {
        val children = mergeCandidates(container)
        var i = 0
        while (i < children.size - 1) {
            val current = children[i]
            val next = children[i + 1]
            if (isFigureNumberElement(current) && isCaptionMergeTarget(next, current, container, i)) {
                mergeFigureLabelIntoCaption(current, next)
                // Rebuild the candidate list because the DOM changed.
                children.clear()
                children.addAll(mergeCandidates(container))
                continue
            }
            i++
        }
    }

    /**
     * Returns the block-level children that participate in a caption merge. Table rows are
     * transparent so that `<table class="figure"><tr><td class="fignum">...</td><td
     * class="caption">...</td></tr></table>` merges cleanly.
     */
    private fun mergeCandidates(container: Element): MutableList<Element> {
        val result = mutableListOf<Element>()
        for (child in container.childNodes()) {
            if (child !is Element) continue
            val tag = child.normalName()
            when {
                tag == "table" || tag == "tbody" || tag == "thead" || tag == "tfoot" || tag == "tr" ->
                    result.addAll(mergeCandidates(child))
                tag in BLOCK_TAGS -> result.add(child)
            }
        }
        return result
    }

    /**
     * A target is mergeable when it is already a caption, or when it is a short plain paragraph
     * that follows a figure-number block which itself follows an illustration.
     */
    private fun isCaptionMergeTarget(
        target: Element,
        source: Element,
        container: Element,
        sourceIndex: Int
    ): Boolean {
        if (!isCaptionElement(target)) return false
        if (!isPlainShortTextBlock(target)) return false
        if (isFigureWrapper(container) || isCaptionElement(container)) return true
        if (sourceIndex > 0) {
            val prev = mergeCandidates(container).getOrNull(sourceIndex - 1)
            return prev != null && containsMarker(prev)
        }
        return false
    }

    /**
     * Drops a caption or figure wrapper that only contained one block child, so nested publisher
     * wrappers such as `<div class="cap"><p>...</p></div>` emit a single paragraph.
     */
    private fun flattenCaptionContainers(document: Document) {
        document.body()?.select("*")?.toList()?.forEach { container ->
            if (!isCaptionElement(container) && !isFigureWrapper(container)) return@forEach
            val blockChildren = container.childNodes()
                .filterIsInstance<Element>()
                .filter { it.normalName() in BLOCK_TAGS }
            if (blockChildren.size != 1) return@forEach
            val child = blockChildren[0]
            val inlineSiblings = container.childNodes().filter {
                it !== child && it is TextNode && !it.wholeText.isBlank()
            }
            if (inlineSiblings.isNotEmpty()) return@forEach
            if (isCaptionElement(container)) markCaption(child)
            container.classNames().forEach { child.addClass(it) }
            container.replaceWith(child)
        }
    }

    /**
     * Collapses the leading line break inside a caption that starts with a figure label.
     * `<p class="caption"><i>9.</i><br/>Poster...<br/>Credit:...</p>` becomes
     * `9. Poster...\nCredit:...`, keeping the credit break intact.
     */
    private fun collapseCaptionInternalBreaks(document: Document) {
        document.body()?.select("*")?.forEach { caption ->
            if (!isCaptionElement(caption)) return@forEach
            val text = caption.text().trim()
            if (leadingFigureLabel(text) == null) return@forEach
            val firstBr = caption.selectFirst("br") ?: return@forEach
            // Reject the br if the caption does not actually start with a label followed by it.
            val before = textBeforeNode(caption, firstBr).trim()
            if (!isFigureNumberText(before)) return@forEach
            replaceBrWithSpace(firstBr)
        }
    }

    /** Text content that precedes [node] inside [root], used to confirm a label-to-break boundary. */
    private fun textBeforeNode(root: Element, node: Node): String {
        val out = StringBuilder()
        var found = false
        fun visit(current: Node) {
            if (found) return
            if (current === node) {
                found = true
                return
            }
            if (current is TextNode) out.append(current.wholeText)
            else if (current is Element) current.childNodes().forEach(::visit)
        }
        root.childNodes().forEach(::visit)
        return out.toString()
    }

    /** Replaces a `<br>` and any immediately following whitespace text nodes with a single space. */
    private fun replaceBrWithSpace(br: Element) {
        val parent = br.parent() ?: return
        var next = br.nextSibling()
        while (next is TextNode && next.wholeText.isBlank()) {
            val toRemove = next
            next = next.nextSibling()
            toRemove.remove()
        }
        br.replaceWith(TextNode(" "))
    }

    /** Moves a number's inline content into the caption, preserving emphasis and flattening one level of wrapper. */
    private fun mergeFigureLabelIntoCaption(number: Node, caption: Element) {
        val nodes = inlineContentOf(number)
        val targetLeaf = leafBlock(caption) ?: caption
        number.remove()
        targetLeaf.insertChildren(0, *(nodes + TextNode(" ")).toTypedArray())
        markCaption(targetLeaf)
        // If the caption was a wrapper around the real paragraph, drop the wrapper so only one
        // paragraph is emitted. Keep the wrapper's caption classes on the leaf.
        if (targetLeaf !== caption && caption.parent() != null) {
            if (!hasCaptionSemantics(targetLeaf)) {
                caption.classNames().forEach { targetLeaf.addClass(it) }
                if (caption.hasAttr(CAPTION_ATTR)) markCaption(targetLeaf)
            }
            caption.replaceWith(targetLeaf)
        }
    }

    /** The inline child nodes of a block, recursing through a single intermediate block wrapper. */
    private fun inlineContentOf(node: Node): List<Node> {
        if (node !is Element) return listOf(node)
        val blockChildren = node.childNodes().filterIsInstance<Element>().filter { it.normalName() in BLOCK_TAGS }
        return if (blockChildren.size == 1) {
            inlineContentOf(blockChildren[0])
        } else {
            node.childNodes().toList()
        }
    }

    /** The single leaf block inside a wrapper, or the element itself if it is already a leaf. */
    private fun leafBlock(element: Element): Element? {
        if (element.normalName() !in BLOCK_TAGS) return null
        val blockChildren = element.childNodes().filterIsInstance<Element>().filter { it.normalName() in BLOCK_TAGS }
        return when {
            blockChildren.isEmpty() -> element
            blockChildren.size == 1 -> leafBlock(blockChildren[0])
            else -> null
        }
    }

    private fun markCaption(element: Element) {
        element.attr(CAPTION_ATTR, "1")
    }

    /** Nodes whose non-marker text is blank, so each plate is one block in the sequence. */
    private fun illustrationBlocks(root: Element): List<Node> {
        val result = ArrayList<Node>(4)
        fun visit(node: Node) {
            if (node is Element) {
                if (EpubImages.markersIn(node.wholeText()).isNotEmpty() &&
                    EpubImages.stripMarkers(node.text()).isBlank()
                ) {
                    result.add(node)
                    return
                }
                node.childNodes().forEach { visit(it) }
            } else if (node is TextNode && EpubImages.markersIn(node.wholeText).isNotEmpty()) {
                result.add(node)
            }
        }
        visit(root)
        return result
    }

    /** Up to [count] following meaningful nodes, skipping empty spacers but stopping at a plate. */
    private fun meaningfulFollowingNodes(node: Node, count: Int): List<Node> {
        val result = ArrayList<Node>(count)
        var cursor = node.nextSibling()
        while (cursor != null && result.size < count) {
            when (cursor) {
                is TextNode -> {
                    if (EpubImages.markersIn(cursor.wholeText).isNotEmpty()) break
                    if (!cursor.wholeText.isBlank()) result.add(cursor)
                }
                is Element -> {
                    if (containsMarker(cursor)) break
                    if (cursor.text().trim().isNotEmpty()) result.add(cursor)
                }
            }
            cursor = cursor.nextSibling()
        }
        return result
    }

    /** Direct children that carry a plate or visible text. Empty spacers never break adjacency. */
    private fun meaningfulBlockChildren(wrapper: Element): List<Element> =
        wrapper.children().filter { containsMarker(it) || it.text().trim().isNotEmpty() }

    /** Previous sibling that is an element or real text, ignoring pretty-print and nbsp spacers. */
    private fun previousMeaningfulSibling(element: Element): Node? {
        var node = element.previousSibling()
        while (node is TextNode && node.wholeText.isBlank()) node = node.previousSibling()
        return node
    }

    /** Layer 1 semantics, plus the internal class set by layers 2 and 3. */
    private fun hasCaptionSemantics(element: Element): Boolean =
        element.hasAttr(CAPTION_ATTR) || element.normalName() == "figcaption" ||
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
        return tag in HEADING_TAGS || tag == "li" || tag == "ul" || tag == "ol" ||
            tag == "blockquote" || isQuoteClass(element) || tag == "hr" || isSceneBreakWrapper(element)
    }

    /** True for `<figcaption>` and for the usual publisher caption classes. */
    private fun isCaptionElement(element: Element): Boolean =
        !isProtectedCaptionRole(element) && hasCaptionSemantics(element)

    /** A figure-number block, never an image or a numbered list item. */
    private fun isFigureNumberElement(element: Element): Boolean {
        if (element.closest("li") != null) return false
        if (containsMarker(element)) return false
        return isFigureNumberText(element.text().trim()) || hasClass(element, FIGURE_NUMBER_CLASSES)
    }

    private fun isFigureNumberText(text: String): Boolean = FIGURE_LABEL.matches(text)

    private fun leadingFigureLabel(text: String): String? = LEADING_FIGURE_LABEL.find(text)?.value

    private fun containsMarker(element: Element): Boolean =
        EpubImages.markersIn(element.wholeText()).isNotEmpty()

    private fun isFigureWrapper(element: Element): Boolean =
        element.normalName() == "figure" || hasClass(element, FIGURE_WRAPPER_CLASSES)

    /** Short plain text only. Headings, lists and quotations are never caption material. */
    private fun isPlainShortTextBlock(element: Element): Boolean {
        val tag = element.normalName()
        if (tag in HEADING_TAGS || tag == "li" || tag == "ul" || tag == "ol" ||
            tag == "blockquote" || tag == "hr"
        ) return false
        if (isQuoteClass(element) || isSceneBreakWrapper(element)) return false
        if (element.selectFirst("h1, h2, h3, h4, h5, h6, li, ul, ol, blockquote") != null) return false
        val text = element.text().trim()
        return text.isNotEmpty() && text.length <= MAX_CAPTION_CHARS
    }

    /** Class token match, including publisher compounds such as `plate-caption` and `calibre5`. */
    private fun hasClass(element: Element, names: Set<String>): Boolean =
        element.className().split(WHITESPACE).any { token ->
            names.any { name -> token.contains(name, ignoreCase = true) }
        }

    /** Standard publisher class names that mean a quotation, whatever tag wraps them. */
    private val QUOTE_CLASSES = setOf("blockquote", "extract", "quote", "epigraph")

    private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    /** Depth-first walk that keeps block boundaries and collapses inline whitespace. */
    private fun walk(
        node: Node,
        out: StringBuilder,
        blocks: MutableList<TaggedRange<ParagraphStyle>>,
        inline: MutableList<TaggedRange<InlineEmphasis>>,
        markers: MutableList<TaggedRange<String>>,
        numbering: ListNumbering
    ) {
        when (node) {
            is TextNode -> appendCollapsed(out, node.wholeText)
            is Element -> {
                val tag = node.normalName()
                if (tag == "br") {
                    out.append(LINE_BREAK_SENTINEL)
                    return
                }
                if (tag == "hr" || isSceneBreakWrapper(node)) {
                    out.append(BLOCK_BREAK_SENTINEL)
                    val start = out.length
                    out.append(SCENE_BREAK_TEXT)
                    blocks += TaggedRange(start, out.length, ParagraphStyle.SCENE_BREAK)
                    out.append(BLOCK_BREAK_SENTINEL)
                    return
                }
                val block = tag in BLOCK_TAGS
                val list = tag == "ol" || tag == "ul"
                if (list) numbering.push(tag, node)
                if (block) out.append(BLOCK_BREAK_SENTINEL)
                val blockStart = out.length
                val marker = if (tag == "li") numbering.markerFor(node) else ""
                val style = when {
                    tag == "li" -> ParagraphStyle.LIST_ITEM
                    tag == "figcaption" || isCaptionElement(node) -> ParagraphStyle.CAPTION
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
                node.childNodes().forEach { walk(it, out, blocks, inline, markers, numbering) }
                if (emphasis != null && out.length > inlineStart) {
                    inline += TaggedRange(inlineStart, out.length, emphasis)
                }
                if (style != null && out.length > blockStart) {
                    blocks += TaggedRange(blockStart, out.length, style)
                }
                if (marker.isNotEmpty() && out.length > blockStart) {
                    markers += TaggedRange(blockStart, out.length, marker)
                }
                if (block) out.append(BLOCK_BREAK_SENTINEL)
                if (list) numbering.pop()
            }
            else -> node.childNodes().forEach { walk(it, out, blocks, inline, markers, numbering) }
        }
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
}

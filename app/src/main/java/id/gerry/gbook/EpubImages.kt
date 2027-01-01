package id.gerry.gbook

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

/** One EPUB illustration found in a document. [figure] marks a real plate rather than a decoration. */
internal data class EpubImageRef(
    val src: String,
    val alt: String,
    val figure: Boolean = false
)

/** A document whose image tags have been replaced by markers, plus the images they refer to. */
internal data class EpubMarkedDocument(val html: String, val refs: List<EpubImageRef>)

/** An image anchored to a paragraph index inside one document. */
internal data class EpubAnchoredImage(val refIndex: Int, val anchor: Int)

/** One named anchor (`id`, `name` or `xml:id`) and the paragraph index it points at. */
internal data class EpubNamedAnchor(val name: String, val paragraph: Int)

/** A document's paragraphs, the images between them, and its named anchors. */
internal data class EpubDocumentText(
    val paragraphs: List<String>,
    val images: List<EpubAnchoredImage>,
    val anchors: List<EpubNamedAnchor> = emptyList()
)

/**
 * Extracts inline illustrations from an EPUB document without disturbing the text pipeline.
 *
 * Illustration anchors are found with Jsoup before anything else touches the document, because
 * the cleanup pass in [EpubText] deliberately removes `<img>`, `<svg>` and `<object>`. Each image
 * is swapped for a private-use marker, so the block it sat in keeps a placeholder at exactly that
 * spot. Splitting on the markers afterwards yields the paragraphs plus the paragraph index each
 * image should be drawn before.
 *
 * Markers never reach storage: they are removed from the stored text, so TTS never speaks them.
 */
internal object EpubImages {

    /** Private-use characters, which no real book text contains. */
    private const val OPEN = '\uE000'
    private const val CLOSE = '\uE001'

    private val MARKER = Regex("$OPEN(\\d+)$CLOSE")
    private val WHITESPACE = Regex("\\s+")

    /** Classes that wrap a real plate, as opposed to a divider or a tracking pixel. */
    private val FIGURE_CLASSES = setOf(
        "figure", "fig", "plate", "illustration", "image", "img", "caption", "figcaption"
    )

    /**
     * Replaces every standard EPUB image tag with a marker and records what it pointed at.
     *
     * Three shapes are handled because publishers use all three: `<img src>`; SVG `<image>` with
     * a raw `href` or a namespaced `xlink:href`; and `<object type="image/..." data>`. Attribute
     * keys are read from Jsoup's attribute list by local name, so a parser that keeps the prefix
     * and one that strips it behave the same way.
     */
    fun mark(html: String): EpubMarkedDocument {
        val document = Jsoup.parse(html)
        val refs = ArrayList<EpubImageRef>(8)
        document.select("img, image, object").forEach { element ->
            if (element.hasAncestor("head")) {
                element.remove()
                return@forEach
            }
            val src = when (element.normalName()) {
                "img" -> attributeValue(element, "src")
                "image" -> attributeValue(element, "href", "xlink:href")
                else -> objectData(element)
            }
            if (src.isNullOrBlank() || src.startsWith("data:", ignoreCase = true)) {
                element.remove()
                return@forEach
            }
            val fallback = element.selectFirst("title, desc")?.text().orEmpty()
            val alt = PlaceholderParagraphs.sanitizeAlt(
                element.attr("alt").ifBlank { fallback }
            )
            val index = refs.size
            refs += EpubImageRef(src, alt, isFigureImage(element))
            element.replaceWith(TextNode("$OPEN$index$CLOSE"))
        }
        return EpubMarkedDocument(document.body()?.html() ?: document.html(), refs)
    }

    /** Removes every marker, used when a prefix of a document has to be measured. */
    fun stripMarkers(text: String): String = MARKER.replace(text, " ")

    /** Marker string for one image reference, used when a flat stream is rebuilt into text. */
    fun markerFor(refIndex: Int): String = "$OPEN$refIndex$CLOSE"

    /**
     * Markers with their position in [text] and their image reference. The flat caption stream
     * needs the positions so an illustration becomes a first-class item between text blocks.
     */
    fun markerPositions(text: String): List<Pair<IntRange, Int>> =
        MARKER.findAll(text).mapNotNull { match ->
            val ref = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            match.range to ref
        }.toList()

    /** The markers found in [text], in order, used to rescue anchors out of a stripped wrapper. */
    fun markersIn(text: String): String =
        if (text.indexOf(OPEN) < 0) "" else MARKER.findAll(text).joinToString("") { it.value }

    /**
     * Splits marked text into paragraphs and image anchors.
     *
     * An image's anchor is the index of the paragraph that follows it. [protected] holds caption
     * paragraphs: a real caption that happens to be a single short word must survive the
     * placeholder filter that removes converter fallbacks such as "Unknown".
     */
    fun split(
        text: String,
        protected: Set<String> = emptySet(),
        anchors: List<TaggedRange<String>> = emptyList()
    ): EpubDocumentText {
        val paragraphs = ArrayList<String>(64)
        val images = ArrayList<EpubAnchoredImage>(8)
        for (block in splitParagraphs(text)) {
            val markers = MARKER.findAll(block).toList()
            if (markers.isEmpty()) {
                addParagraph(paragraphs, block, protected)
                continue
            }
            var cursor = 0
            for (marker in markers) {
                val before = block.substring(cursor, marker.range.first)
                addParagraph(paragraphs, before, protected)
                val refIndex = marker.groupValues[1].toIntOrNull()
                if (refIndex != null) {
                    // The image is drawn before whatever paragraph comes next.
                    images += EpubAnchoredImage(refIndex, paragraphs.size)
                }
                cursor = marker.range.last + 1
            }
            addParagraph(paragraphs, block.substring(cursor), protected)
        }
        return EpubDocumentText(paragraphs, images, placeAnchors(text, paragraphs, anchors))
    }

    /**
     * Maps each anchor's offset in [text] onto the paragraph that carries it.
     *
     * The paragraph list comes from the same text, so its ranges are found in order. An anchor
     * that falls inside a dropped paragraph (a placeholder or doubled heading) or in the gap
     * between paragraphs lands on the next surviving paragraph, which is exactly the carry-forward
     * rule the walk already applies to empty markers.
     */
    private fun placeAnchors(
        text: String,
        paragraphs: List<String>,
        anchors: List<TaggedRange<String>>
    ): List<EpubNamedAnchor> {
        if (anchors.isEmpty() || paragraphs.isEmpty()) return emptyList()
        val ranges = rangesOfParagraphs(text, paragraphs)
        if (ranges.size != paragraphs.size) return emptyList()
        return anchors.map { anchor ->
            val index = ranges.indexOfFirst { it.last >= anchor.start }
            EpubNamedAnchor(anchor.value, if (index < 0) paragraphs.size else index)
        }
    }

    /** Keeps prose and captions; drops blank blocks, converter placeholders and doubled titles. */
    private fun addParagraph(
        out: MutableList<String>,
        block: String,
        protected: Set<String>
    ) {
        val trimmed = block.trim()
        if (trimmed.isEmpty()) return
        if (trimmed !in protected && PlaceholderParagraphs.isPlaceholder(trimmed)) return
        val atSectionStart = out.size < EpubText.SECTION_HEADING_WINDOW
        if (atSectionStart && EpubText.isDuplicateHeading(out.lastOrNull(), trimmed)) return
        out += trimmed
    }

    /**
     * Attribute lookup by local name. Jsoup stores a namespaced attribute either as `href` or as
     * `xlink:href` depending on how the source was parsed; both spellings end in `href`.
     */
    private fun attributeValue(element: Element, vararg localNames: String): String? {
        element.attributes().forEach { attribute ->
            val key = attribute.key.lowercase()
            if (localNames.any { name -> key == name || key.endsWith(":$name") }) {
                return attribute.value
            }
        }
        return null
    }

    /** `<object>` is an illustration only when its declared type or filename says so. */
    private fun objectData(element: Element): String? {
        val type = attributeValue(element, "type").orEmpty()
        if (!type.startsWith("image/", ignoreCase = true)) return null
        return attributeValue(element, "data")
    }

    /** True when the image sits in a figure-like wrapper and is a real plate. */
    private fun isFigureImage(element: Element): Boolean {
        var parent = element.parent()
        while (parent != null && parent.normalName() != "body") {
            if (parent.normalName() == "figure") return true
            if (parent.className().split(WHITESPACE).any { it.lowercase() in FIGURE_CLASSES }) return true
            parent = parent.parent()
        }
        return false
    }

    private fun Element.hasAncestor(tag: String): Boolean {
        var parent = parent()
        while (parent != null) {
            if (parent.normalName() == tag) return true
            parent = parent.parent()
        }
        return false
    }
}

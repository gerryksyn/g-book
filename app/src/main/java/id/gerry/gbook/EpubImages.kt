package id.gerry.gbook

/** One `<img>` / `<image>` found in an EPUB document. */
internal data class EpubImageRef(val src: String, val alt: String)

/** A document whose image tags have been replaced by markers, plus the images they refer to. */
internal data class EpubMarkedDocument(val html: String, val refs: List<EpubImageRef>)

/** An image anchored to a paragraph index inside one document. */
internal data class EpubAnchoredImage(val refIndex: Int, val anchor: Int)

/** A document's paragraphs and the images that belong between them. */
internal data class EpubDocumentText(val paragraphs: List<String>, val images: List<EpubAnchoredImage>)

/**
 * Extracts inline illustrations from an EPUB document without disturbing the text pipeline.
 *
 * ## The approach
 *
 * EPUB content is XHTML, and `Html.fromHtml` already does the hard part well: it decodes entities,
 * collapses markup and turns block tags into line breaks. Rewriting that parser to also track
 * images would risk regressing the text of every book already in the library.
 *
 * Instead each `<img>` is swapped for a private-use marker before the existing
 * `stripHtml` / [splitParagraphs] pipeline runs. The text comes out exactly as before, with a
 * marker where the illustration was. Splitting on the markers then yields paragraphs plus the
 * paragraph index each image should be drawn before, which is the only thing the reader needs.
 *
 * Markers are invisible in every text surface because they only exist during import. They are
 * removed from the stored text, so TTS never speaks them and the share cards never show them.
 */
internal object EpubImages {

    /** Private-use characters, which no real book text contains. */
    private const val OPEN = '\uE000'
    private const val CLOSE = '\uE001'

    private val MARKER = Regex("$OPEN(\\d+)$CLOSE")

    private val IMAGE_TAG = Regex("<(?:img|image)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val SRC_ATTRIBUTE = Regex(
        "\\b(?:xlink:href|src)\\s*=\\s*[\"']([^\"']+)[\"']",
        RegexOption.IGNORE_CASE
    )
    private val ALT_ATTRIBUTE = Regex("\\balt\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)

    /** Replaces image tags with markers and records what they pointed at. */
    fun mark(html: String): EpubMarkedDocument {
        val refs = ArrayList<EpubImageRef>(8)
        val output = IMAGE_TAG.replace(html) { match ->
            val tag = match.value
            val src = SRC_ATTRIBUTE.find(tag)?.groupValues?.get(1)
            // Inline data URIs and empty sources carry no usable file.
            if (src.isNullOrBlank() || src.startsWith("data:", ignoreCase = true)) {
                return@replace " "
            }
            // A converter's fallback description ("Unknown") is not a description. Storing it
            // verbatim made the image announce itself as "Unknown" to TalkBack and gave any
            // text pass that reads `alt` a word to print. Blank here means "no description",
            // which the reader already renders as "Illustration".
            val alt = PlaceholderParagraphs.sanitizeAlt(ALT_ATTRIBUTE.find(tag)?.groupValues?.get(1))
            val index = refs.size
            refs += EpubImageRef(src, alt)
            "$OPEN$index$CLOSE"
        }
        return EpubMarkedDocument(output, refs)
    }

    /** Removes every marker, used when a prefix of a document has to be measured. */
    fun stripMarkers(text: String): String = MARKER.replace(text, " ")

    /**
     * Splits marked text into paragraphs and image anchors.
     *
     * An image's anchor is the index of the paragraph that follows it, which is exactly where it
     * sat in the source. An image at the very end of a document anchors at `paragraphs.size`,
     * which resolves to the next document's first paragraph, or to the end of the book.
     *
     * A paragraph that is nothing but an image fallback ("Unknown") is dropped before it is
     * added. Because an anchor is recorded as the current paragraph count, dropping the
     * paragraph a divider introduced makes the decoration point at the real text below it,
     * with no separate renumbering pass.
     */
    fun split(text: String): EpubDocumentText {
        val paragraphs = ArrayList<String>(64)
        val images = ArrayList<EpubAnchoredImage>(8)
        for (block in splitParagraphs(text)) {
            val markers = MARKER.findAll(block).toList()
            if (markers.isEmpty()) {
                addParagraph(paragraphs, block)
                continue
            }
            var cursor = 0
            for (marker in markers) {
                val before = block.substring(cursor, marker.range.first)
                addParagraph(paragraphs, before)
                val refIndex = marker.groupValues[1].toIntOrNull()
                if (refIndex != null) {
                    // The image is drawn before whatever paragraph comes next.
                    images += EpubAnchoredImage(refIndex, paragraphs.size)
                }
                cursor = marker.range.last + 1
            }
            addParagraph(paragraphs, block.substring(cursor))
        }
        return EpubDocumentText(paragraphs, images)
    }

    /** Keeps real prose and drops blank blocks and converter placeholder text. */
    private fun addParagraph(out: MutableList<String>, block: String) {
        val trimmed = block.trim()
        if (trimmed.isEmpty() || PlaceholderParagraphs.isPlaceholder(trimmed)) return
        out += trimmed
    }
}

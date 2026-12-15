package id.gerry.gbook.ui.reader

import id.gerry.gbook.BookImage
import id.gerry.gbook.BookSemantics
import id.gerry.gbook.EpubText
import id.gerry.gbook.ImagePlacement
import id.gerry.gbook.InlineEmphasis
import id.gerry.gbook.ParagraphStyle
import id.gerry.gbook.ReadingWeights
import id.gerry.gbook.ui.share.normalizeShareBody

/**
 * Pure layout model for the native Android TextView reading surface.
 *
 * The reader draws contiguous prose runs into one selectable [android.text.SpannableStringBuilder]
 * per section, hosted inside a single [android.widget.ScrollView]. Everything in this file is
 * plain Kotlin so the chunking rules, paragraph-to-character offsets, TOC anchors, TTS ranges and
 * quote extraction can be verified on the JVM without inflating a view.
 *
 * Sections are only ever cut at two kinds of natural boundary:
 *
 *  - an inline illustration (the image is its own view between two text sections), and
 *  - a major heading or TOC entry once a section has already grown past
 *    [SECTION_SOFT_CHAR_LIMIT] characters.
 *
 * A normal chapter therefore stays a single TextView, so a selection drags across paragraphs with
 * OS precision. A massive single-file EPUB (twelve books in one XHTML) is split into book-sized
 * sections that still open and scroll at 120Hz, and no paragraph is ever cut in half.
 */

internal const val SECTION_SOFT_CHAR_LIMIT = 35_000

/** Paragraphs are separated by one blank line in the built section text. */
internal const val PARAGRAPH_SEPARATOR = "\n\n"

/** Display-only gap between a list marker and the paragraph it introduces. */
internal const val LIST_MARKER_GAP = "  "

internal data class ReaderSection(
    val index: Int,
    val paragraphStart: Int,
    val paragraphEndExclusive: Int
)

/** Where one paragraph lives inside the section text. */
internal data class ParagraphTarget(
    val sectionIndex: Int,
    val charStart: Int,
    val charEnd: Int
)

/** A half-open character range inside one section. */
internal data class SectionCharRange(
    val sectionIndex: Int,
    val start: Int,
    val endExclusive: Int
) {
    val isEmpty: Boolean get() = endExclusive <= start
}

/** A user selection expressed in section-local character offsets. */
internal data class SectionSelection(
    val sectionIndex: Int,
    val start: Int,
    val endExclusive: Int
) {
    val isEmpty: Boolean get() = endExclusive <= start
}

/** One inline emphasis run, addressed against the section text. */
internal data class SectionEmphasis(
    val start: Int,
    val endExclusive: Int,
    val emphasis: InlineEmphasis
)

/** One paragraph-level style run, addressed against the section text. */
internal data class SectionStyleRange(
    val start: Int,
    val endExclusive: Int,
    val style: ParagraphStyle
)

/** Display-only list marker prefix. Stripped again when a quote is extracted. */
internal data class SectionMarkerRange(
    val start: Int,
    val endExclusive: Int
)

/** The built text and span tables of one section. */
internal data class SectionContent(
    val section: ReaderSection,
    val text: String,
    /** Section-local offset where each paragraph's own text starts (marker excluded). */
    val paragraphStarts: IntArray,
    /** Section-local offset exclusive where each paragraph's own text ends. */
    val paragraphEnds: IntArray,
    val emphasis: List<SectionEmphasis>,
    val styleRanges: List<SectionStyleRange>,
    val markers: List<SectionMarkerRange>
) {
    val paragraphCount: Int get() = paragraphStarts.size
}

/** One view in the vertical reading column: a selectable text section or an illustration. */
internal sealed interface ReaderBlock {
    data class Text(val sectionIndex: Int) : ReaderBlock
    data class Image(val image: BookImage, val ordinal: Int) : ReaderBlock
}

/** One image's insertion point between paragraphs: before its paragraph or right after it. */
internal fun BookImage.insertionPoint(paragraphCount: Int): Int {
    if (paragraphCount <= 0) return 0
    val p = paragraphIndex.coerceIn(0, paragraphCount - 1)
    return (if (placement == ImagePlacement.After) p + 1 else p).coerceIn(0, paragraphCount)
}

private fun paragraphStyle(styles: List<ParagraphStyle>, paragraph: Int): ParagraphStyle =
    styles.getOrNull(paragraph) ?: ParagraphStyle.BODY

private fun paragraphDisplayLength(
    paragraphs: List<String>,
    semantics: BookSemantics,
    paragraph: Int
): Int {
    val style = semantics.styleAt(paragraph)
    if (style == ParagraphStyle.SCENE_BREAK) return EpubText.SCENE_BREAK_TEXT.length
    val textLength = paragraphs.getOrNull(paragraph)?.length ?: 0
    val markerLength = if (style == ParagraphStyle.LIST_ITEM) {
        val marker = semantics.markerAt(paragraph).trim()
        if (marker.isEmpty()) 0 else marker.length + LIST_MARKER_GAP.length
    } else 0
    return textLength + markerLength
}

/**
 * Splits the book into selectable sections.
 *
 * [tocStarts] are the paragraph indexes of TOC entries (including every `#fragment` anchor, which
 * the importer already resolved to its enclosing block). [softLimit] is the character budget after
 * which a natural heading/TOC boundary becomes a split point. Image boundaries always split.
 */
internal fun buildReaderSections(
    paragraphs: List<String>,
    styles: List<ParagraphStyle>,
    images: List<BookImage>,
    tocStarts: Collection<Int>,
    semantics: BookSemantics? = null,
    softLimit: Int = SECTION_SOFT_CHAR_LIMIT
): List<ReaderSection> {
    val count = paragraphs.size
    if (count <= 0) return emptyList()

    val forced = BooleanArray(count + 1)
    val natural = BooleanArray(count + 1)
    forced[0] = true
    forced[count] = true
    natural[0] = true
    natural[count] = true

    tocStarts.forEach { start ->
        if (start in 0..count) natural[start] = true
    }
    for (p in 0 until count) {
        if (paragraphStyle(styles, p) == ParagraphStyle.HEADING) natural[p] = true
    }
    images.forEach { image ->
        val point = image.insertionPoint(count)
        forced[point] = true
    }

    val markerSemantics = semantics ?: BookSemantics(
        styles = styles,
        spans = emptyList(),
        markers = emptyList()
    )
    val costs = IntArray(count) { p ->
        paragraphDisplayLength(paragraphs, markerSemantics, p) + PARAGRAPH_SEPARATOR.length
    }

    val sections = ArrayList<ReaderSection>()
    var segmentStart = 0
    while (segmentStart < count) {
        var segmentEnd = segmentStart + 1
        while (segmentEnd < count && !forced[segmentEnd]) segmentEnd++

        var cursor = segmentStart
        while (cursor < segmentEnd) {
            var p = cursor
            var chars = 0
            var split = -1
            while (p < segmentEnd) {
                val add = costs[p]
                if (p > cursor && natural[p] && chars + add > softLimit) {
                    split = p
                    break
                }
                chars += add
                p++
            }
            val end = if (split > 0) split else segmentEnd
            sections += ReaderSection(sections.size, cursor, end)
            cursor = end
        }
        segmentStart = segmentEnd
    }
    return sections
}

/**
 * Builds the plain text and span tables for every section.
 *
 * The text is the stored paragraph text, joined with a blank line. List markers are inserted as
 * display-only prefixes and recorded in [SectionMarkerRange] so a copied quote can drop them.
 * Nothing else is rewritten: TTS sentence offsets stay valid paragraph offsets.
 */
internal fun buildSectionContents(
    paragraphs: List<String>,
    semantics: BookSemantics,
    sections: List<ReaderSection>
): List<SectionContent> {
    return sections.map { section ->
        val start = section.paragraphStart.coerceIn(0, paragraphs.size)
        val end = section.paragraphEndExclusive.coerceIn(start, paragraphs.size)
        val paragraphCount = end - start
        val starts = IntArray(paragraphCount)
        val ends = IntArray(paragraphCount)
        val emphasis = ArrayList<SectionEmphasis>()
        val styleRanges = ArrayList<SectionStyleRange>(paragraphCount)
        val markers = ArrayList<SectionMarkerRange>()
        val builder = StringBuilder()

        for (p in start until end) {
            val local = p - start
            if (local > 0) builder.append(PARAGRAPH_SEPARATOR)
            val style = semantics.styleAt(p)
            if (style == ParagraphStyle.LIST_ITEM) {
                val marker = semantics.markerAt(p).trim()
                if (marker.isNotEmpty()) {
                    val markerStart = builder.length
                    builder.append(marker).append(LIST_MARKER_GAP)
                    markers += SectionMarkerRange(markerStart, builder.length)
                }
            }
            val text = if (style == ParagraphStyle.SCENE_BREAK) {
                EpubText.SCENE_BREAK_TEXT
            } else {
                paragraphs.getOrNull(p).orEmpty()
            }
            val textStart = builder.length
            starts[local] = textStart
            builder.append(text)
            ends[local] = builder.length
            styleRanges += SectionStyleRange(textStart, builder.length, style)
            semantics.spansAt(p).forEach { span ->
                val from = (textStart + span.start).coerceIn(textStart, builder.length)
                val to = (textStart + span.endExclusive).coerceIn(from, builder.length)
                if (to > from) {
                    emphasis += SectionEmphasis(from, to, span.emphasis)
                }
            }
        }
        SectionContent(
            section = section,
            text = builder.toString(),
            paragraphStarts = starts,
            paragraphEnds = ends,
            emphasis = emphasis,
            styleRanges = styleRanges,
            markers = markers
        )
    }
}

/** The single mapping table from paragraph index to (section, charStart, charEnd). */
internal class ParagraphOffsetMap(
    val sectionOfParagraph: IntArray,
    val startInSection: IntArray,
    val endInSection: IntArray
) {
    val paragraphCount: Int get() = sectionOfParagraph.size

    fun target(paragraph: Int): ParagraphTarget {
        if (paragraphCount == 0) return ParagraphTarget(0, 0, 0)
        val p = paragraph.coerceIn(0, paragraphCount - 1)
        return ParagraphTarget(sectionOfParagraph[p], startInSection[p], endInSection[p])
    }

    companion object {
        val EMPTY = ParagraphOffsetMap(IntArray(0), IntArray(0), IntArray(0))
    }
}

internal fun buildParagraphOffsetMap(
    paragraphCount: Int,
    contents: List<SectionContent>
): ParagraphOffsetMap {
    if (paragraphCount <= 0 || contents.isEmpty()) return ParagraphOffsetMap.EMPTY
    val sectionOf = IntArray(paragraphCount) { 0 }
    val starts = IntArray(paragraphCount) { 0 }
    val ends = IntArray(paragraphCount) { 0 }
    contents.forEach { content ->
        val section = content.section
        val first = section.paragraphStart.coerceAtLeast(0)
        val last = section.paragraphEndExclusive.coerceAtMost(paragraphCount)
        for (p in first until last) {
            val local = p - section.paragraphStart
            if (local !in 0 until content.paragraphCount) continue
            sectionOf[p] = section.index
            starts[p] = content.paragraphStarts[local]
            ends[p] = content.paragraphEnds[local]
        }
    }
    return ParagraphOffsetMap(sectionOf, starts, ends)
}

/** Builds the vertical reading column: images at their insertion points, then text sections. */
internal fun buildReaderBlocks(
    paragraphCount: Int,
    images: List<BookImage>,
    sections: List<ReaderSection>
): List<ReaderBlock> {
    if (sections.isEmpty()) return emptyList()
    val imagesByPoint = LinkedHashMap<Int, MutableList<BookImage>>()
    images.forEach { image ->
        imagesByPoint.getOrPut(image.insertionPoint(paragraphCount)) { ArrayList() } += image
    }
    val blocks = ArrayList<ReaderBlock>(sections.size + images.size)
    sections.forEach { section ->
        imagesByPoint[section.paragraphStart].orEmpty().forEachIndexed { ordinal, image ->
            blocks += ReaderBlock.Image(image, ordinal)
        }
        blocks += ReaderBlock.Text(section.index)
    }
    imagesByPoint[paragraphCount].orEmpty().forEachIndexed { ordinal, image ->
        blocks += ReaderBlock.Image(image, ordinal)
    }
    return blocks
}

/** Local paragraph index inside [content] that owns [offset], clamped to the section. */
internal fun localParagraphAt(content: SectionContent, offset: Int): Int {
    val starts = content.paragraphStarts
    if (starts.isEmpty()) return 0
    var low = 0
    var high = starts.lastIndex
    var answer = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (starts[mid] <= offset) {
            answer = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return answer
}

/** Global paragraph index that owns [offset] in [content]. */
internal fun paragraphIndexAt(content: SectionContent, offset: Int): Int {
    val local = localParagraphAt(content, offset)
    return content.section.paragraphStart + local
}

/** Reading position for a character offset: global paragraph plus progress inside it. */
internal data class ParagraphPosition(
    val paragraph: Int,
    val fraction: Float
)

internal fun paragraphPositionAt(content: SectionContent, offset: Int): ParagraphPosition {
    if (content.paragraphCount == 0) {
        return ParagraphPosition(content.section.paragraphStart, 0f)
    }
    val local = localParagraphAt(content, offset)
    val start = content.paragraphStarts[local]
    val end = content.paragraphEnds[local]
    val fraction = if (end > start) {
        ((offset - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    return ParagraphPosition(content.section.paragraphStart + local, fraction)
}

/** Character-weighted progress for a live reading position, in the 0..1 range. */
internal fun weightedProgressAt(weights: ReadingWeights, position: ParagraphPosition): Float =
    weights.fractionAt(position.paragraph, position.fraction)

/**
 * Exact section range of a TTS sentence.
 *
 * Sentence offsets are paragraph-local; the offset map turns them into the section text range
 * that the reusable highlight span is applied to.
 */
internal fun sentenceRangeInSection(
    map: ParagraphOffsetMap,
    sentence: Sentence
): SectionCharRange? {
    val para = sentence.paraIndex
    if (para !in 0 until map.paragraphCount) return null
    val section = map.sectionOfParagraph[para]
    val paragraphStart = map.startInSection[para]
    val paragraphEnd = map.endInSection[para]
    val start = (paragraphStart + sentence.start).coerceIn(paragraphStart, paragraphEnd)
    val end = (paragraphStart + sentence.endExclusive).coerceIn(start, paragraphEnd)
    if (end <= start) return null
    return SectionCharRange(section, start, end)
}

/** Target for resuming a saved (paragraph, sentence, scrollOffset) position. */
internal data class ReaderAnchorTarget(
    val sectionIndex: Int,
    val charOffset: Int,
    val extraOffset: Int,
    val paragraph: Int
)

internal fun resolveResumeTarget(
    map: ParagraphOffsetMap,
    sentenceIndex: SentenceIndex,
    paragraph: Int,
    sentence: Int,
    scrollOffset: Int
): ReaderAnchorTarget {
    val safeParagraph = paragraph.coerceIn(0, (map.paragraphCount - 1).coerceAtLeast(0))
    val target = map.target(safeParagraph)
    val sentenceObject = sentenceIndex.sentences.getOrNull(sentence)
        ?.takeIf { it.paraIndex == safeParagraph }
    val charOffset = if (sentenceObject != null) {
        (target.charStart + sentenceObject.start.coerceAtLeast(0))
            .coerceIn(target.charStart, target.charEnd)
    } else {
        target.charStart
    }
    val extra = if (sentenceObject == null) scrollOffset.coerceAtLeast(0) else 0
    return ReaderAnchorTarget(target.sectionIndex, charOffset, extra, safeParagraph)
}

/** Target for a TOC entry, including a `#fragment` anchor resolved to its enclosing paragraph. */
internal fun resolveParagraphTarget(map: ParagraphOffsetMap, paragraph: Int): ReaderAnchorTarget {
    val safe = paragraph.coerceIn(0, (map.paragraphCount - 1).coerceAtLeast(0))
    val target = map.target(safe)
    return ReaderAnchorTarget(target.sectionIndex, target.charStart, 0, safe)
}

/** The selected text with display-only list markers removed. */
internal fun extractSelectionText(
    content: SectionContent,
    start: Int,
    endExclusive: Int
): String {
    val from = start.coerceIn(0, content.text.length)
    val to = endExclusive.coerceIn(from, content.text.length)
    if (to <= from) return ""
    val builder = StringBuilder(to - from)
    var index = from
    while (index < to) {
        val marker = content.markers.firstOrNull { index >= it.start && index < it.endExclusive }
        if (marker != null) {
            index = minOf(marker.endExclusive, to)
            continue
        }
        builder.append(content.text[index])
        index++
    }
    return builder.toString()
}

/**
 * Normalizes a selected passage for Copy and Share.
 *
 * Intentional `\n\n` paragraph breaks survive; single line breaks inside a paragraph collapse to
 * spaces, stray spaces around lines are trimmed and both ends are trimmed.
 */
internal fun normalizeSelectedQuote(raw: String): String = normalizeShareBody(raw)

internal fun selectedQuoteText(content: SectionContent, selection: SectionSelection): String {
    if (selection.isEmpty) return ""
    return normalizeSelectedQuote(
        extractSelectionText(content, selection.start, selection.endExclusive)
    )
}

/** TTS sentence at a section character offset, snapping within the tapped paragraph. */
internal fun sentenceAtSectionOffset(
    content: SectionContent,
    sentenceIndex: SentenceIndex,
    offset: Int
): Int {
    if (content.paragraphCount == 0) return -1
    val local = localParagraphAt(content, offset)
    val paragraph = content.section.paragraphStart + local
    val localOffset = offset - content.paragraphStarts[local]
    val range = sentenceIndex.sentenceRangeOf(paragraph)
    if (range.isEmpty()) return sentenceIndex.firstSentenceAtOrAfter(paragraph)
    var fallback = -1
    for (global in range) {
        val sentence = sentenceIndex.sentences[global]
        if (localOffset in sentence.start until sentence.endExclusive) return global
        if (sentence.start <= localOffset) fallback = global
    }
    return if (fallback >= 0) fallback else range.first
}

/** Exact word count of a quote, with no regex or collection allocation. */
internal fun countQuoteWords(text: String): Int {
    var count = 0
    var inWord = false
    var index = 0
    while (index < text.length) {
        val whitespace = TextSentences.isSoftWhitespace(text[index])
        if (whitespace && inWord) {
            count++
            inWord = false
        } else if (!whitespace) {
            inWord = true
        }
        index++
    }
    if (inWord) count++
    return count
}

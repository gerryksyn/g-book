package id.gerry.gbook

/**
 * Caption coalescing on a flat, ordered stream of extracted items.
 *
 * The old normaliser rewrote the HTML DOM. That broke on publishers who wrap a plate in deep
 * `div` trees, put the number in a `dt` and the description in a `dd`, lay the pair out in a table,
 * or drop an empty page anchor between them. None of that matters here: the only thing this pass
 * sees is the sequence an illustration, a label and a description already have in reading order.
 *
 * Everything in this file is pure JVM code. It runs immediately after [EpubText.walk] produces its
 * items, and before the items are turned back into one piece of text, so no character offset,
 * chapter bound, sentence index or illustration anchor has been calculated yet. A merge therefore
 * cannot shift a later plate.
 */

/** One item in the flat reading stream. Illustrations and blocks are siblings. */
internal sealed class FlatItem {
    /** A marker standing in for one stored illustration. */
    data class Image(val refIndex: Int) : FlatItem()

    /**
     * One extracted block, with its role and spans local to [text].
     *
     * [anchors] are the `id` / `name` / `xml:id` names that belong to this block, in document
     * order. They travel with the block through caption merging so a TOC fragment always lands on
     * the paragraph that carries it, even after two blocks become one.
     */
    data class Block(
        val text: String,
        val style: ParagraphStyle,
        val spans: List<InlineSpan> = emptyList(),
        val marker: String = "",
        val anchors: List<String> = emptyList()
    ) : FlatItem()
}

/** The walk output rebuilt from a normalised flat stream. */
internal data class FlatResult(
    val text: String,
    val blocks: List<TaggedRange<ParagraphStyle>>,
    val inline: List<TaggedRange<InlineEmphasis>>,
    val markers: List<TaggedRange<String>>,
    val anchors: List<TaggedRange<String>> = emptyList()
)

internal object CaptionStream {

    /** Longest block still eligible to be absorbed into a caption. */
    const val MAX_CAPTION_CHARS = 450

    /** Separators publishers put between a label prefix and its number. */
    private const val WS = "[\\s\\u00A0\\u2000-\\u200D\\u202F\\u205F\\u3000\\uFEFF\\u00AD]"

    private const val NUM = "\\d+(?:\\.\\d+)*[A-Za-z]?"

    private const val ROM = "[ivxlcdm]+"

    /** Longest alternatives first so a regex never stops at `fig` when it could take `figure`. */
    private const val PREFIX =
        "photograph|illustration|diagram|drawing|exhibit|portrait|picture|figure|plate|graph|chart|image|scheme|gambar|tabla|tabel|tafel|figura|photo|illus|diag|table|img|tab|box|peta|bagan|map|pic|abb|fig|pl"

    /** A whole block that is nothing but a figure label. */
    private val PLAIN_LABEL = Regex(
        "^(?:\\(?$NUM\\)?$WS*[.):]?|$ROM$WS*[.):]?)$",
        RegexOption.IGNORE_CASE
    )

    /** A whole block such as `Fig. 2.1:`, `Plate IV` or `Map 3 -`. */
    private val PREFIX_LABEL = Regex(
        "^(?:$PREFIX)$WS*[-–—.:]?$WS*(?:$NUM|$ROM)$WS*[-–—.:]?$",
        RegexOption.IGNORE_CASE
    )

    /**
     * A figure label at the start of a block. The lookahead accepts whitespace or a line break
     * but not arbitrary prose, so `9. Poster` is a label and `9.Poster` is left alone. A label
     * that was emitted by a separate inline element can end directly against its description;
     * that shape is handled by [separateInlineLabel].
     */
    private val LEADING_PLAIN = Regex(
        "^($WS*(?:\\(?$NUM\\)?$WS*[.):]?|$ROM$WS*[.):]?))(?=$WS)",
        RegexOption.IGNORE_CASE
    )

    /** A prefixed label at the start of a block, with the following break left unconsumed. */
    private val LEADING_PREFIX = Regex(
        "^($WS*(?:$PREFIX)$WS*[-–—.:]?$WS*(?:$NUM|$ROM)$WS*[-–—.:]?)(?=$WS)",
        RegexOption.IGNORE_CASE
    )

    /**
     * A leading label that ends directly against its description with no whitespace between the
     * two inline elements. A terminating punctuation mark or wrapping parenthesis is required, so
     * an ordinary word such as `3Dprinting` is never split into a label.
     */
    private val LEADING_PLAIN_TIGHT = Regex(
        "^(?:\\($NUM\\)[.):]?|$NUM$WS*[.):]|$ROM$WS*[.):])",
        RegexOption.IGNORE_CASE
    )

    /** The prefixed form of the tight label matcher. */
    private val LEADING_PREFIX_TIGHT = Regex(
        "^(?:$PREFIX)$WS*[-–—.:]?$WS*(?:$NUM|$ROM)$WS*[-–—.:]",
        RegexOption.IGNORE_CASE
    )

    private val INVISIBLE = Regex(
        "[\\u00A0\\u2000-\\u200D\\u202F\\u205F\\u3000\\uFEFF\\u00AD]"
    )

    /** Normalised Unicode spaces can leave `9 .` or `Fig. 2.1 :` before a label's punctuation. */
    private val PRE_PUNCT_SPACE = Regex(
        "[\\s\\u00A0\\u2000-\\u200D\\u202F\\u205F\\u3000\\uFEFF\\u00AD]+(?=[.):])"
    )

    /** Splits the raw walk output into its flat item stream. */
    internal fun fromWalk(
        raw: String,
        styles: List<TaggedRange<ParagraphStyle>>,
        inline: List<TaggedRange<InlineEmphasis>>,
        markers: List<TaggedRange<String>>,
        anchors: List<TaggedRange<String>> = emptyList()
    ): List<FlatItem> {
        val result = ArrayList<FlatItem>(16)
        val anchorList = anchors.sortedBy { it.start }
        val anchorCursor = IntArray(1)
        var cursor = 0
        while (cursor <= raw.length) {
            while (cursor < raw.length && raw[cursor] == BLOCK_BREAK_SENTINEL) cursor++
            if (cursor >= raw.length) break
            var end = cursor
            while (end < raw.length && raw[end] != BLOCK_BREAK_SENTINEL) end++
            if (end > cursor) {
                appendSegment(result, raw, cursor, end, styles, inline, markers, anchorList, anchorCursor)
            }
            cursor = end
        }
        return result
    }

    /** Emits the image markers and text pieces of one sentinel-delimited segment. */
    private fun appendSegment(
        out: MutableList<FlatItem>,
        raw: String,
        start: Int,
        end: Int,
        styles: List<TaggedRange<ParagraphStyle>>,
        inline: List<TaggedRange<InlineEmphasis>>,
        markers: List<TaggedRange<String>>,
        anchors: List<TaggedRange<String>>,
        anchorCursor: IntArray
    ) {
        val segment = raw.substring(start, end)
        val positions = EpubImages.markerPositions(segment)
        if (positions.isEmpty()) {
            emitBlock(out, raw, start, end, styles, inline, markers, anchors, anchorCursor)
            return
        }
        var textCursor = 0
        positions.forEach { (range, ref) ->
            if (range.first > textCursor) {
                emitBlock(out, raw, start + textCursor, start + range.first, styles, inline, markers, anchors, anchorCursor)
            }
            out += FlatItem.Image(ref)
            textCursor = range.last + 1
        }
        if (textCursor < segment.length) {
            emitBlock(out, raw, start + textCursor, end, styles, inline, markers, anchors, anchorCursor)
        }
    }

    /** Converts one text piece into a block, localising every range to its own characters. */
    private fun emitBlock(
        out: MutableList<FlatItem>,
        raw: String,
        start: Int,
        end: Int,
        styles: List<TaggedRange<ParagraphStyle>>,
        inline: List<TaggedRange<InlineEmphasis>>,
        markers: List<TaggedRange<String>>,
        anchors: List<TaggedRange<String>>,
        anchorCursor: IntArray
    ) {
        val text = raw.substring(start, end)
        if (text.isBlank() || INVISIBLE.replace(text, "").isBlank()) return
        val style = styles.overlappingStyle(start, end)
        val spans = inline.mapNotNull { range ->
            val from = maxOf(range.start, start) - start
            val to = minOf(range.endExclusive, end) - start
            if (to > from) InlineSpan(from, to, range.value) else null
        }
        val marker = markers.firstOrNull { it.start < end && it.endExclusive > start }?.value.orEmpty()
        // Every anchor recorded at or before this block's end belongs to this paragraph. Anchors
        // that sat on empty markers or between blocks therefore carry forward to the next
        // paragraph that actually emits text.
        val blockAnchors = ArrayList<String>(2)
        while (anchorCursor[0] < anchors.size && anchors[anchorCursor[0]].start < end) {
            blockAnchors += anchors[anchorCursor[0]].value
            anchorCursor[0]++
        }
        out += FlatItem.Block(text, style, spans, marker, blockAnchors)
    }

    /**
     * The single canonical caption pass. Drops invisible-only blocks, classifies short blocks
     * that follow an illustration, merges a label with the block beside it, and folds a leading
     * line break into a space. Protected roles are never touched and an image is never crossed.
     */
    internal fun normalize(items: List<FlatItem>): List<FlatItem> {
        // A blank block never reaches this pass from the walk, but if one ever did its anchors
        // must move on to the next real block rather than disappearing with it.
        val meaningful = ArrayList<FlatItem>(items.size)
        var carried = emptyList<String>()
        items.forEach { item ->
            if (isBlank(item)) {
                carried = carried + (item as FlatItem.Block).anchors
                return@forEach
            }
            if (carried.isNotEmpty() && item is FlatItem.Block) {
                meaningful += item.copy(anchors = carried + item.anchors)
                carried = emptyList()
            } else {
                meaningful += item
            }
        }
        val result = ArrayList<FlatItem>(meaningful.size)
        var index = 0
        while (index < meaningful.size) {
            val current = meaningful[index]
            val next = meaningful.getOrNull(index + 1)
            if (current is FlatItem.Block && next is FlatItem.Block) {
                val merged = mergePair(current, next, precededByImage(meaningful, index))
                if (merged != null) {
                    result += merged
                    index += 2
                    continue
                }
            }
            when (current) {
                is FlatItem.Image -> result += current
                is FlatItem.Block -> result += normalizeSingle(current, precededByImage(meaningful, index))
            }
            index++
        }
        return result
    }

    /** Rebuilds the walk output from normalised items, with all ranges in one coordinate space. */
    internal fun toWalk(items: List<FlatItem>): FlatResult {
        val out = StringBuilder()
        val blocks = ArrayList<TaggedRange<ParagraphStyle>>(8)
        val inline = ArrayList<TaggedRange<InlineEmphasis>>(16)
        val markers = ArrayList<TaggedRange<String>>(8)
        val anchors = ArrayList<TaggedRange<String>>(8)
        items.forEach { item ->
            when (item) {
                is FlatItem.Image -> {
                    // Give the marker its own block. EpubImages.split treats a marker as the
                    // boundary between the paragraph before and after it, so this keeps anchors
                    // identical whether the source had the image inline or alone.
                    out.append(BLOCK_BREAK_SENTINEL)
                    out.append(EpubImages.markerFor(item.refIndex))
                    out.append(BLOCK_BREAK_SENTINEL)
                }
                is FlatItem.Block -> {
                    out.append(BLOCK_BREAK_SENTINEL)
                    val start = out.length
                    out.append(item.text)
                    val end = out.length
                    if (item.style != ParagraphStyle.BODY) {
                        blocks += TaggedRange(start, end, item.style)
                    }
                    item.spans.forEach { span ->
                        val from = start + span.start
                        val to = start + span.endExclusive
                        if (to > from) inline += TaggedRange(from, to, span.emphasis)
                    }
                    if (item.marker.isNotBlank()) markers += TaggedRange(start, end, item.marker)
                    item.anchors.forEach { anchors += TaggedRange(start, end, it) }
                    out.append(BLOCK_BREAK_SENTINEL)
                }
            }
        }
        return FlatResult(out.toString(), blocks, inline, markers, anchors)
    }

    /** True when the item carries no visible text. Images are always meaningful. */
    private fun isBlank(item: FlatItem): Boolean =
        item is FlatItem.Block && INVISIBLE.replace(item.text, "").isBlank()

    private fun precededByImage(items: List<FlatItem>, index: Int): Boolean =
        index > 0 && items[index - 1] is FlatItem.Image

    /**
     * Rule A. Joins a standalone label with the block after it when either both are captions,
     * or the label is a caption followed by short prose, or the label is short prose directly
     * under an illustration and the next block is a caption or short prose.
     */
    private fun mergePair(
        label: FlatItem.Block,
        body: FlatItem.Block,
        labelFollowsImage: Boolean
    ): FlatItem.Block? {
        if (!isPlain(label.style) || !isPlain(body.style)) return null
        val labelEnd = standaloneLabelEnd(label.text) ?: return null
        val labelTrim = leadingTrim(label.text)
        val labelText = PRE_PUNCT_SPACE.replace(label.text.substring(labelTrim, labelEnd), "")
        if (labelText.length > MAX_CAPTION_CHARS) return null

        val bodyTrim = leadingTrim(body.text)
        val bodyEnd = trailingSignificantEnd(body.text)
        val bodyText = body.text.substring(bodyTrim, bodyEnd)
        if (bodyText.isEmpty() || bodyText.length > MAX_CAPTION_CHARS) return null

        val allowed = when {
            label.style == ParagraphStyle.CAPTION && body.style == ParagraphStyle.CAPTION -> true
            label.style == ParagraphStyle.CAPTION && body.style == ParagraphStyle.BODY -> true
            labelFollowsImage && body.style == ParagraphStyle.CAPTION -> true
            labelFollowsImage && body.style == ParagraphStyle.BODY -> true
            else -> false
        }
        if (!allowed) return null

        val merged = "$labelText $bodyText"
        val shifted = ArrayList<InlineSpan>(label.spans.size + body.spans.size)
        shifted += remap(label.spans) { (it - labelTrim).coerceIn(0, labelText.length) }
        val bodyBase = labelText.length + 1
        shifted += remap(body.spans) {
            (it - bodyTrim + bodyBase).coerceIn(bodyBase, bodyBase + bodyText.length)
        }
        return FlatItem.Block(
            merged,
            ParagraphStyle.CAPTION,
            shifted,
            anchors = label.anchors + body.anchors
        )
    }

    /**
     * Rule B and single-line classification. A short plain block under an illustration whose
     * text opens with a figure label is a caption. If a line break follows that label, only that
     * first break becomes a space; every later break, such as a credit line, is preserved.
     */
    private fun normalizeSingle(block: FlatItem.Block, followsImage: Boolean): FlatItem.Block {
        var style = block.style
        if (style == ParagraphStyle.BODY && followsImage && isShort(block.text) &&
            (leadingLabelEnd(block.text) != null)
        ) {
            style = ParagraphStyle.CAPTION
        }
        if (style != ParagraphStyle.CAPTION) return block.copy(style = style)

        val separated = separateInlineLabel(block)
        if (separated != null) return separated

        val labelEnd = leadingLabelEnd(block.text) ?: return block.copy(style = style)
        val breakAt = firstBreakAt(block.text, labelEnd) ?: return block.copy(style = style)
        val contentAt = firstVisibleAt(block.text, breakAt)
        val text = block.text.substring(0, labelEnd) + " " + block.text.substring(contentAt)
        val spans = remap(block.spans) { offset ->
            when {
                offset <= labelEnd -> offset
                offset >= contentAt -> offset + 1 - (contentAt - labelEnd)
                else -> labelEnd + 1
            }
        }.map { it.copy(endExclusive = it.endExclusive.coerceAtMost(text.length)) }
            .filter { it.endExclusive > it.start }
        return FlatItem.Block(text, style, spans, block.marker, block.anchors)
    }

    /**
     * A label and description that arrived as adjacent inline elements have no character between
     * them, so the flat text reads `9.Poster`. Insert one space at the boundary and shift the
     * description's spans by one. Only a whole label at the very start of a CAPTION qualifies.
     */
    private fun separateInlineLabel(block: FlatItem.Block): FlatItem.Block? {
        val text = block.text
        val trimmed = leadingTrim(text)
        if (trimmed >= text.length) return null
        val candidate = text.substring(trimmed)
        val labelLength = (
            LEADING_PLAIN_TIGHT.find(candidate) ?: LEADING_PREFIX_TIGHT.find(candidate)
            )?.value?.length ?: return null
        val boundary = trimmed + labelLength
        if (boundary >= text.length) return null
        val next = text[boundary]
        if (next.isWhitespace() || next == LINE_BREAK_SENTINEL || isBlankChar(next)) return null
        val merged = text.substring(0, boundary) + " " + text.substring(boundary)
        val spans = remap(block.spans) { if (it < boundary) it else it + 1 }
        return FlatItem.Block(merged, block.style, spans, block.marker, block.anchors)
    }

    /** Rebuilds spans from one offset mapping, dropping any that collapse to nothing. */
    private fun remap(spans: List<InlineSpan>, map: (Int) -> Int): List<InlineSpan> =
        spans.mapNotNull { span ->
            val from = map(span.start).coerceAtLeast(0)
            val to = map(span.endExclusive).coerceAtLeast(from)
            if (to > from) InlineSpan(from, to, span.emphasis) else null
        }

    /** End offset of a label that occupies the whole trimmed block. */
    private fun standaloneLabelEnd(text: String): Int? {
        val start = leadingTrim(text)
        val end = trailingSignificantEnd(text)
        if (end <= start) return null
        val candidate = text.substring(start, end)
        if (PLAIN_LABEL.matches(candidate) || PREFIX_LABEL.matches(candidate)) return end
        return null
    }

    /** End offset of a label that starts a block, with visible content after it. */
    internal fun leadingLabelEnd(text: String): Int? {
        val plain = LEADING_PLAIN.find(text)?.range?.last?.plus(1)
        val prefixed = LEADING_PREFIX.find(text)?.range?.last?.plus(1)
        val end = listOfNotNull(plain, prefixed).maxOrNull() ?: return null
        return if (firstVisibleAt(text, end) < text.length) end else null
    }

    /** Index of the first line break at or after [from], skipping only horizontal whitespace. */
    private fun firstBreakAt(text: String, from: Int): Int? {
        var index = from
        while (index < text.length &&
            (text[index] == ' ' || text[index] == '\t' || text[index] == '\u00A0' ||
                INVISIBLE.matches(text[index].toString()))
        ) index++
        if (index < text.length &&
            (text[index] == LINE_BREAK_SENTINEL || text[index] == '\n')
        ) return index
        return null
    }

    /** First character after [from] that is neither whitespace nor a line break. */
    private fun firstVisibleAt(text: String, from: Int): Int {
        var index = from
        while (index < text.length &&
            (text[index].isWhitespace() || text[index] == LINE_BREAK_SENTINEL ||
                INVISIBLE.containsMatchIn(text[index].toString()))
        ) index++
        return index
    }

    private fun leadingTrim(text: String): Int {
        var index = 0
        while (index < text.length && isBlankChar(text[index])) index++
        return index
    }

    private fun trailingSignificantEnd(text: String): Int {
        var end = text.length
        while (end > 0 && isBlankChar(text[end - 1])) end--
        return end
    }

    private fun isBlankChar(char: Char): Boolean =
        char.isWhitespace() || INVISIBLE.matches(char.toString())

    private fun isShort(text: String): Boolean =
        INVISIBLE.replace(text, "").trim().length <= MAX_CAPTION_CHARS

    /** Only BODY and CAPTION may be merged; headings, lists, quotes and dividers are protected. */
    private fun isPlain(style: ParagraphStyle): Boolean =
        style == ParagraphStyle.BODY || style == ParagraphStyle.CAPTION

    private fun List<TaggedRange<ParagraphStyle>>.overlappingStyle(from: Int, to: Int): ParagraphStyle =
        filter { it.start < to && it.endExclusive > from }
            .map { it.value }
            .let { hits ->
                when {
                    ParagraphStyle.SCENE_BREAK in hits -> ParagraphStyle.SCENE_BREAK
                    ParagraphStyle.CAPTION in hits -> ParagraphStyle.CAPTION
                    ParagraphStyle.LIST_ITEM in hits -> ParagraphStyle.LIST_ITEM
                    ParagraphStyle.BLOCKQUOTE in hits -> ParagraphStyle.BLOCKQUOTE
                    ParagraphStyle.HEADING in hits -> ParagraphStyle.HEADING
                    else -> ParagraphStyle.BODY
                }
            }
}

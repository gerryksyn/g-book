package id.gerry.gbook

/**
 * Lightweight reading structure carried alongside the plain book text.
 *
 * The stored `.txt` file stays exactly what TTS, selection, chapter bounds and illustration
 * anchors already address. These ranges are a parallel layer: a paragraph style per stored
 * paragraph and character spans inside that paragraph. Nothing here rewrites a character of the
 * book, so a sentence index built before this feature is still valid after it.
 */

/** Visual role of one stored paragraph. BODY is the default for every unannotated paragraph. */
internal enum class ParagraphStyle { BODY, HEADING, BLOCKQUOTE }

/** Safe inline emphasis, kept as a character range in the original paragraph text. */
internal enum class InlineEmphasis { ITALIC, BOLD }

/** Character range in original (not display) paragraph coordinates. */
internal data class InlineSpan(
    val start: Int,
    val endExclusive: Int,
    val emphasis: InlineEmphasis
)

/** A tagged range in some larger text coordinate space. */
internal data class TaggedRange<T>(val start: Int, val endExclusive: Int, val value: T)

/** One extracted paragraph with its style and inline spans, used when aligning old libraries. */
internal data class SemanticParagraph(
    val text: String,
    val style: ParagraphStyle = ParagraphStyle.BODY,
    val spans: List<InlineSpan> = emptyList()
)

/**
 * Plain text plus the ranges that produced it.
 *
 * Every transform here returns text and ranges from the same pass, so the ranges always address
 * the returned string. That is what lets the extractor preserve TTS offsets exactly: the plain
 * text is produced once, and the emphasis and block styles are computed against that same text.
 */
internal data class AnnotatedText(
    val text: String,
    val blocks: List<TaggedRange<ParagraphStyle>> = emptyList(),
    val inline: List<TaggedRange<InlineEmphasis>> = emptyList()
) {
    companion object {
        val EMPTY = AnnotatedText("")
    }

    /** Applies book-text normalisation, keeping every range aligned. */
    fun normalized(): AnnotatedText {
        val mapped = normalizeMapped(text, objectReplacement = true)
        return AnnotatedText(
            text = mapped.text,
            blocks = remapRanges(blocks, mapped),
            inline = remapRanges(inline, mapped)
        )
    }

    /**
     * Keeps only [ranges] of this text, joined with a blank line, dropping everything else.
     *
     * Used after the image splitter has removed placeholder paragraphs. The kept strings are
     * exactly the paragraphs the importer writes, so the resulting text lines up with the stored
     * book one paragraph at a time.
     */
    fun keeping(ranges: List<IntRange>, separator: String = "\n\n"): AnnotatedText {
        val mapped = sliceMapped(text, ranges, separator)
        return AnnotatedText(
            text = mapped.text,
            blocks = remapRanges(blocks, mapped),
            inline = remapRanges(inline, mapped)
        )
    }

    /** Extracted paragraphs with their own style and spans, in reading order. */
    fun semanticParagraphs(): List<SemanticParagraph> {
        val ranges = paragraphRanges(text)
        val semantics = semanticsFor(ranges)
        return ranges.mapIndexed { index, range ->
            SemanticParagraph(
                text = text.substring(range),
                style = semantics.styleAt(index),
                spans = semantics.spansAt(index)
            )
        }
    }

    /**
     * Semantics for [text], which may have been normalised once more after extraction.
     *
     * When the strings match, ranges map directly. Otherwise paragraphs are matched by their
     * text, the same way the library migration works, so a stale or repaired book still gets
     * the right styles without moving a single character.
     */
    fun semanticsMatching(text: String): BookSemantics {
        if (this.text == text) return semanticsFor(paragraphRanges(text))
        return BookSemantics.align(splitParagraphs(text), semanticParagraphs())
    }

    /** Concatenates documents the way the importer joins their paragraphs. */
    fun joined(documents: List<AnnotatedText>, separator: String = "\n\n"): AnnotatedText {
        if (documents.isEmpty()) return EMPTY
        val blocks = ArrayList<TaggedRange<ParagraphStyle>>()
        val inline = ArrayList<TaggedRange<InlineEmphasis>>()
        var base = 0
        documents.forEach { document ->
            document.blocks.forEach { blocks += TaggedRange(it.start + base, it.endExclusive + base, it.value) }
            document.inline.forEach { inline += TaggedRange(it.start + base, it.endExclusive + base, it.value) }
            base += document.text.length + separator.length
        }
        return AnnotatedText(documents.joinToString(separator) { it.text }, blocks, inline)
    }

    /** Converts document-level ranges into one style and one span list per stored paragraph. */
    fun semanticsFor(ranges: List<IntRange>): BookSemantics {
        val styles = ArrayList<ParagraphStyle>(ranges.size)
        val spans = ArrayList<List<InlineSpan>>(ranges.size)
        ranges.forEach { range ->
            val overlapping = blocks.filter { it.overlaps(range) }
            val style = when {
                overlapping.any { it.value == ParagraphStyle.BLOCKQUOTE } -> ParagraphStyle.BLOCKQUOTE
                overlapping.any { it.value == ParagraphStyle.HEADING } -> ParagraphStyle.HEADING
                else -> ParagraphStyle.BODY
            }
            styles += style

            val local = ArrayList<InlineSpan>(4)
            inline.forEach { hit ->
                if (!hit.overlaps(range)) return@forEach
                val from = maxOf(hit.start, range.first) - range.first
                val to = minOf(hit.endExclusive, range.last + 1) - range.first
                // trimSpan answers in document coordinates; the span list is paragraph-local.
                val trimmed = trimSpan(text, range.first + from, range.first + to)
                if (trimmed != null) {
                    local += InlineSpan(trimmed.first - range.first, trimmed.second - range.first, hit.value)
                }
            }
            spans += mergeSpans(local)
        }
        return BookSemantics(styles, spans)
    }

    private fun TaggedRange<*>.overlaps(range: IntRange): Boolean =
        start < range.last + 1 && endExclusive > range.first
}

/**
 * Semantics aligned one-to-one with the paragraphs of the stored text.
 *
 * Encoded as compact strings on the [Book] record so the SharedPreferences JSON and the backup
 * manifest stay small even for a long novel.
 */
internal data class BookSemantics(
    val styles: List<ParagraphStyle> = emptyList(),
    val spans: List<List<InlineSpan>> = emptyList()
) {
    fun styleAt(index: Int): ParagraphStyle = styles.getOrNull(index) ?: ParagraphStyle.BODY
    fun spansAt(index: Int): List<InlineSpan> = spans.getOrNull(index).orEmpty()

    fun encodedStyles(): String = buildString(styles.size * 2) {
        var run = 1
        for (index in 1..styles.size) {
            if (index < styles.size && styles[index] == styles[index - 1]) {
                run++
                continue
            }
            append(
                when (styles[index - 1]) {
                    ParagraphStyle.BODY -> 'B'
                    ParagraphStyle.HEADING -> 'H'
                    ParagraphStyle.BLOCKQUOTE -> 'Q'
                }
            )
            append(run)
            run = 1
        }
    }

    fun encodedSpans(): String = spans.joinToString(";") { paragraph ->
        paragraph.joinToString(",") { span ->
            val mark = if (span.emphasis == InlineEmphasis.ITALIC) "i" else "b"
            "${span.start}-${span.endExclusive}-$mark"
        }
    }

    companion object {
        val EMPTY = BookSemantics()

        /**
         * Aligns freshly extracted semantics onto paragraphs already in the library.
         *
         * A stored book may have been repaired by earlier migrations, so its paragraph list is
         * the authority. A forward search finds the same paragraph in the fresh extraction; a
         * paragraph that no longer matches simply gets the neutral BODY style. Reading position,
         * chapter bounds and image anchors are never touched by this pass.
         */
        fun align(stored: List<String>, fresh: List<SemanticParagraph>): BookSemantics {
            val styles = ArrayList<ParagraphStyle>(stored.size)
            val spans = ArrayList<List<InlineSpan>>(stored.size)
            var cursor = 0
            stored.forEach { paragraph ->
                val windowEnd = minOf(fresh.size, cursor + ALIGN_WINDOW)
                var match = -1
                for (index in cursor until windowEnd) {
                    if (fresh[index].text == paragraph) {
                        match = index
                        break
                    }
                }
                if (match < 0) {
                    styles += ParagraphStyle.BODY
                    spans.add(emptyList())
                } else {
                    cursor = match + 1
                    styles += fresh[match].style
                    spans.add(fresh[match].spans)
                }
            }
            return BookSemantics(styles, spans)
        }

        fun decode(encodedStyles: String?, encodedSpans: String?): BookSemantics {
            val styles = decodeStyles(encodedStyles)
            val count = styles.size
            val decodedSpans = decodeSpans(encodedSpans, count)
            return BookSemantics(styles, decodedSpans)
        }

        private const val ALIGN_WINDOW = 12
        private const val MAX_ENCODED_LENGTH = 4_000_000
        private const val MAX_RANGES = 500_000

        private fun decodeStyles(value: String?): List<ParagraphStyle> {
            if (value.isNullOrBlank() || value.length > MAX_ENCODED_LENGTH) return emptyList()
            val result = ArrayList<ParagraphStyle>(64)
            var index = 0
            while (index < value.length && result.size < MAX_RANGES) {
                val style = when (value[index]) {
                    'B' -> ParagraphStyle.BODY
                    'H' -> ParagraphStyle.HEADING
                    'Q' -> ParagraphStyle.BLOCKQUOTE
                    else -> {
                        index++
                        continue
                    }
                }
                index++
                var digits = 0
                var count = 0
                while (index < value.length && value[index] in '0'..'9' && digits < 8) {
                    count = count * 10 + (value[index] - '0')
                    digits++
                    index++
                }
                repeat(count.coerceAtMost(MAX_RANGES - result.size)) { result += style }
            }
            return result
        }

        private fun decodeSpans(value: String?, paragraphCount: Int): List<List<InlineSpan>> {
            if (paragraphCount <= 0) return emptyList()
            val result = MutableList(paragraphCount) { emptyList<InlineSpan>() }
            if (value.isNullOrBlank() || value.length > MAX_ENCODED_LENGTH) return result
            val paragraphs = value.split(';', limit = paragraphCount)
            paragraphs.forEachIndexed { index, encoded ->
                if (encoded.isEmpty() || index >= paragraphCount) return@forEachIndexed
                val spans = ArrayList<InlineSpan>(4)
                encoded.split(',').forEach { part ->
                    val pieces = part.split('-')
                    if (pieces.size != 3) return@forEach
                    val start = pieces[0].toIntOrNull() ?: return@forEach
                    val end = pieces[1].toIntOrNull() ?: return@forEach
                    if (start < 0 || end <= start) return@forEach
                    val emphasis = if (pieces[2] == "i") InlineEmphasis.ITALIC else InlineEmphasis.BOLD
                    spans += InlineSpan(start, end, emphasis)
                }
                result[index] = spans
            }
            return result
        }
    }
}

/** Decodes the compact semantic fields on a book. Tolerates old archives with neither field. */
internal fun Book.semantics(): BookSemantics =
    BookSemantics.decode(paragraphStyles.orEmpty(), inlineSpans.orEmpty())

/** Writes semantics back onto a book without touching any position, chapter or image field. */
internal fun Book.withSemantics(semantics: BookSemantics): Book = copy(
    paragraphStyles = semantics.encodedStyles(),
    inlineSpans = semantics.encodedSpans()
)

// ---- range mapping ---------------------------------------------------------------

/** One character-wise rewrite plus the output offset of every input offset. */
internal interface MappedText {
    val text: String
    /** Output offset for input offset [index], inclusive of the end sentinel. */
    fun offsetAt(index: Int): Int
}

internal data class MappedResult(override val text: String, val map: IntArray) : MappedText {
    override fun offsetAt(index: Int): Int = map[index.coerceIn(0, map.lastIndex)]
}

/**
 * Book-text normalisation in one pass, so offsets can travel with the text.
 *
 * [objectReplacement] adds the extractor's final guard: runs of U+FFFC become one space and
 * doubled spacing is collapsed. The plain-text side is [normalizeText]; the annotated extractor
 * uses the mapped side so its ranges address exactly the same characters.
 */
internal fun normalizeMapped(input: String, objectReplacement: Boolean = false): MappedResult {
    val out = StringBuilder(input.length)
    val map = IntArray(input.length + 1)
    var index = 0
    while (index < input.length) {
        map[index] = out.length
        val char = input[index]
        when {
            char.isSpaceRunChar(objectReplacement) -> {
                val end = runEnd(input, index) { it.isSpaceRunChar(objectReplacement) }
                val at = out.length
                out.append(' ')
                for (i in index until end) map[i] = if (i == index) at else out.length
                map[end] = out.length
                index = end
            }
            char == '\n' -> {
                val end = runEnd(input, index) { it == '\n' }
                val count = minOf(end - index, 2)
                val at = out.length
                repeat(count) { out.append('\n') }
                for (i in index until end) {
                    map[i] = if (i - index < count) at + (i - index) else out.length
                }
                map[end] = out.length
                index = end
            }
            else -> {
                out.append(char)
                index++
            }
        }
    }
    map[input.length] = out.length

    val leading = out.length - out.toString().trimStart().length
    val trimmed = out.toString().trim()
    for (i in map.indices) map[i] = (map[i] - leading).coerceIn(0, trimmed.length)
    return MappedResult(trimmed, map)
}

private fun Char.isSpaceRunChar(objectReplacement: Boolean): Boolean =
    this == ' ' || this == '\t' || this == '\u00A0' || (objectReplacement && this == '\uFFFC')

private fun runEnd(input: String, from: Int, matches: (Char) -> Boolean): Int {
    var end = from + 1
    while (end < input.length && matches(input[end])) end++
    return end
}

/** Keeps selected slices of [text] and joins them, recording where every source offset went. */
internal fun sliceMapped(text: String, ranges: List<IntRange>, separator: String): MappedResult {
    val out = StringBuilder()
    val map = IntArray(text.length + 1) { -1 }
    var first = true
    ranges.forEach { range ->
        if (range.first > range.last || range.first < 0 || range.last >= text.length) return@forEach
        if (!first) out.append(separator)
        for (offset in range.first..range.last) {
            map[offset] = out.length
            out.append(text[offset])
        }
        map[range.last + 1] = out.length
        first = false
    }
    var lastKnown = 0
    for (offset in map.indices) {
        if (map[offset] < 0) map[offset] = lastKnown else lastKnown = map[offset]
    }
    lastKnown = out.length
    for (offset in map.indices.reversed()) {
        if (map[offset] > lastKnown) map[offset] = lastKnown else lastKnown = map[offset]
    }
    return MappedResult(out.toString(), map)
}

internal fun <T> remapRanges(
    ranges: List<TaggedRange<T>>,
    mapped: MappedText,
    maxOffset: Int = mapped.text.length
): List<TaggedRange<T>> = ranges.mapNotNull { range ->
    val from = mapped.offsetAt(range.start).coerceIn(0, maxOffset)
    val to = mapped.offsetAt(range.endExclusive).coerceIn(from, maxOffset)
    if (to <= from) null else TaggedRange(from, to, range.value)
}

private fun trimSpan(text: String, from: Int, toExclusive: Int): Pair<Int, Int>? {
    var start = from
    var end = toExclusive
    while (start < end && text[start].isWhitespace()) start++
    while (end > start && text[end - 1].isWhitespace()) end--
    return if (end > start) start to end else null
}

private fun mergeSpans(spans: List<InlineSpan>): List<InlineSpan> {
    if (spans.size < 2) return spans
    val result = ArrayList<InlineSpan>(spans.size)
    spans.forEach { span ->
        val previous = result.lastOrNull()
        if (previous != null && previous.emphasis == span.emphasis && previous.endExclusive == span.start) {
            result[result.lastIndex] = previous.copy(endExclusive = span.endExclusive)
        } else {
            result += span
        }
    }
    return result
}

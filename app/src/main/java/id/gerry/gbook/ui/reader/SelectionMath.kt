package id.gerry.gbook.ui.reader

/**
 * Pure selection maths for G-Book quotes.
 *
 * A selection is stored in (paragraph, character) space and is never snapped to a TTS sentence.
 * The highlight, the live word count, Copy and Share all read the same normalized range, and the
 * quote text is assembled from the same paragraph slices the highlight covers. The visual line
 * breaks that [SentenceLineLayout] inserts are layout only. They are never copied into a quote.
 *
 * Everything in this file is JVM-testable and allocation-light enough to call from a drag
 * callback. No Compose or Android types appear here.
 */

/** A caret position in the book: which paragraph, and which character inside it. */
internal data class TextPoint(val para: Int, val offset: Int) : Comparable<TextPoint> {
    override fun compareTo(other: TextPoint): Int =
        if (para != other.para) para.compareTo(other.para) else offset.compareTo(other.offset)
}

/**
 * A free-form selection. [anchor] is where the gesture started, [focus] is the endpoint that
 * moves. Either can be earlier in the book, so [start] and [end] always describe the visible
 * range after the handles cross.
 */
internal data class TextSelection(val anchor: TextPoint, val focus: TextPoint) {
    fun start(): TextPoint = if (anchor <= focus) anchor else focus
    fun end(): TextPoint = if (anchor <= focus) focus else anchor

    fun isEmpty(): Boolean = anchor == focus

    /** The slice of this selection inside [para], or null when the selection misses it. */
    fun rangeFor(para: Int, length: Int): IntRange? {
        val first = start()
        val last = end()
        if (para < first.para || para > last.para) return null
        val from = if (para == first.para) first.offset.coerceIn(0, length) else 0
        val to = if (para == last.para) last.offset.coerceIn(0, length) else length
        if (to <= from) return null
        return from until to
    }

    /**
     * Move one endpoint while keeping a usable range even when the handles cross.
     *
     * At the exact crossing point a naive assignment empties the selection for a frame. Instead
     * the opposite endpoint is nudged one character away. The dragged handle stays under the
     * finger, the range reverses cleanly, and no empty range ever reaches the highlighter.
     */
    fun moved(
        handleIsStart: Boolean,
        point: TextPoint,
        paragraphLength: (Int) -> Int
    ): TextSelection {
        val candidate = if (handleIsStart) copy(anchor = point) else copy(focus = point)
        if (!candidate.isEmpty()) return candidate

        val other = if (handleIsStart) focus else anchor
        val length = paragraphLength(other.para).coerceAtLeast(0)
        return if (handleIsStart) {
            // The anchor crossed the focus. Keep the focus one character ahead when possible.
            val shifted = if (other.offset < length) {
                other.copy(offset = other.offset + 1)
            } else {
                point.copy(offset = (point.offset - 1).coerceAtLeast(0))
            }
            candidate.copy(focus = shifted)
        } else {
            // The focus crossed the anchor. Keep the anchor one character behind when possible.
            val shifted = if (other.offset > 0) {
                other.copy(offset = other.offset - 1)
            } else {
                point.copy(offset = (point.offset + 1).coerceAtMost(length))
            }
            candidate.copy(anchor = shifted)
        }
    }
}

/** Snaps [start, endExclusive) to the first and last non-whitespace characters inside it. */
internal fun snapSentenceToWords(text: String, start: Int, endExclusive: Int): IntRange? {
    var from = start.coerceAtLeast(0)
    var to = endExclusive.coerceAtMost(text.length)
    while (from < to && TextSentences.isSoftWhitespace(text[from])) from++
    while (to > from && TextSentences.isSoftWhitespace(text[to - 1])) to--
    return if (to > from) from until to else null
}

/** One normalized paragraph slice, addressed in the original paragraph's character space. */
internal data class SelectionSlice(val paragraph: Int, val range: IntRange)

/**
 * The part of a global selection that belongs to one paragraph.
 *
 * Both endpoints are clamped to this paragraph's own bounds before any display mapping. A
 * paragraph is never rejected because the selection started before it or ends after it: every
 * intersecting paragraph gets a full middle slice or a partial edge slice.
 */
internal fun clampedParagraphRange(
    selection: TextSelection,
    paragraph: Int,
    length: Int,
    paragraphStart: Int = 0
): IntRange? {
    val rawStart = maxOf(selection.start().para, paragraph)
    val rawEnd = minOf(selection.end().para, paragraph)
    if (rawStart > rawEnd || length <= 0) return null
    // Only the actual endpoint paragraph takes an endpoint offset. A middle paragraph is always
    // highlighted in full, even though clamping made its local start equal to its own index.
    val from = if (selection.start().para == paragraph) {
        maxOf(selection.start().offset, paragraphStart).coerceIn(paragraphStart, paragraphStart + length)
    } else {
        paragraphStart
    }
    val to = if (selection.end().para == paragraph) {
        minOf(selection.end().offset, paragraphStart + length)
            .coerceIn(paragraphStart, paragraphStart + length)
    } else {
        paragraphStart + length
    }
    return if (to > from) from until to else null
}

/** Every paragraph slice covered by [selection], in reading order. */
internal fun selectionSlices(
    selection: TextSelection,
    paragraphs: List<String>,
    skipParagraphs: Set<Int> = emptySet()
): List<SelectionSlice> {
    val first = selection.start().para.coerceAtLeast(0)
    val last = selection.end().para.coerceAtMost(paragraphs.lastIndex)
    if (last < first) return emptyList()
    val slices = ArrayList<SelectionSlice>(last - first + 1)
    for (para in first..last) {
        if (para in skipParagraphs) continue
        val text = paragraphs.getOrNull(para) ?: continue
        val range = selection.rangeFor(para, text.length) ?: continue
        slices += SelectionSlice(para, range)
    }
    return slices
}

/**
 * Highlight ranges for the paragraphs currently on screen.
 *
 * The start paragraph may have been recycled out of the LazyColumn. Highlighting must not depend
 * on its geometry: every visible paragraph intersecting the global selection is resolved from
 * the stored text alone, so a full middle paragraph and a partial end paragraph both paint.
 */
internal fun visibleSelectionSlices(
    selection: TextSelection,
    paragraphs: List<String>,
    visibleParagraphs: Collection<Int>
): List<SelectionSlice> = visibleParagraphs.mapNotNull { paragraph ->
    val text = paragraphs.getOrNull(paragraph) ?: return@mapNotNull null
    clampedParagraphRange(selection, paragraph, text.length)?.let { SelectionSlice(paragraph, it) }
}

/**
 * Collapse every whitespace flavour a source paragraph can carry into ordinary word gaps.
 *
 * The one-sentence-per-line page inserts newlines for display. Copying the display string would
 * leak those visual breaks and hard-wrapped source lines into the quote. Real paragraph
 * boundaries are added later by [assembleQuote], never here.
 */
internal fun collapseWhitespace(source: String): String {
    if (source.isEmpty()) return source
    val out = StringBuilder(source.length)
    var pendingSpace = false
    var index = 0
    while (index < source.length) {
        val char = source[index]
        if (TextSentences.isSoftWhitespace(char)) {
            pendingSpace = out.isNotEmpty()
            index++
            continue
        }
        if (pendingSpace) {
            out.append(' ')
            pendingSpace = false
        }
        out.append(char)
        index++
    }
    return out.toString()
}

/** Join paragraph slices with one blank line and trim the passage at both ends. */
internal fun assembleQuote(slices: List<String>): String {
    val parts = ArrayList<String>(slices.size)
    slices.forEach { slice ->
        val clean = collapseWhitespace(slice).trim()
        if (clean.isNotEmpty()) parts += clean
    }
    return parts.joinToString("\n\n")
}

/**
 * The single quote string used by the word counter, Copy and Share.
 *
 * Illustrations are separate reader rows and never appear here. Scene-break paragraphs are
 * skipped by index, so a divider crossed during a drag does not become a line of ornaments in
 * the copied passage.
 */
internal fun selectedText(
    selection: TextSelection,
    paragraphs: List<String>,
    skipParagraphs: Set<Int> = emptySet()
): String {
    val slices = selectionSlices(selection, paragraphs, skipParagraphs)
    val parts = ArrayList<String>(slices.size)
    slices.forEach { slice ->
        val text = paragraphs[slice.paragraph]
        parts += text.substring(slice.range.first, slice.range.last + 1)
    }
    return assembleQuote(parts)
}

/** Exact word count of a quote, with no regex or collection allocation. */
internal fun countWords(text: String): Int {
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

/**
 * The visible highlight converted back to prose.
 *
 * Used by tests to prove that the highlighted span and the exported quote contain the same
 * words. The display layout is rebuilt with the exact same slicing rule the reader uses, then
 * its visual line breaks are treated as word gaps rather than paragraph breaks.
 */
internal fun visibleHighlightText(
    selection: TextSelection,
    paragraphs: List<String>,
    sentences: List<List<IntRange>>,
    prefixes: List<String> = emptyList()
): String {
    val displayParts = ArrayList<String>(selectionSlices(selection, paragraphs).size)
    selectionSlices(selection, paragraphs).forEach { slice ->
        val layout = SentenceLineLayout.of(
            paragraph = paragraphs[slice.paragraph],
            sentences = sentences.getOrNull(slice.paragraph).orEmpty(),
            prefix = prefixes.getOrNull(slice.paragraph).orEmpty()
        )
        val display = layout.displayRange(slice.range.first, slice.range.last + 1) ?: return@forEach
        displayParts += layout.text.substring(display.first, display.last + 1)
    }
    return assembleQuote(displayParts)
}

// ---- one resolved display snapshot for highlight and handles --------------------

/** Which end of a selection a handle represents. */
internal enum class SelectionEdge { START, END }

/**
 * The single resolved mapping for one paragraph's selection in a given layout frame.
 *
 * The purple SpanStyle and both handle anchors read this same snapshot. Re-running the raw to
 * display conversion independently in the two places allowed a fast drag to paint a highlight
 * from an older frame while the handle and word count used the newer raw range.
 */
internal data class ResolvedParagraphSelection(
    val paragraph: Int,
    val startPoint: TextPoint,
    val endPoint: TextPoint,
    val rawRange: IntRange,
    val displayStart: Int,
    val displayEndExclusive: Int,
    val displayRange: IntRange?
) {
    fun displayOffset(edge: SelectionEdge): Int =
        if (edge == SelectionEdge.START) displayStart else displayEndExclusive

    fun point(edge: SelectionEdge): TextPoint =
        if (edge == SelectionEdge.START) startPoint else endPoint
}

/** Resolve one raw paragraph range to display offsets exactly once per layout frame. */
internal fun resolveParagraphSelection(
    paragraph: Int,
    range: IntRange,
    lines: SentenceLineLayout
): ResolvedParagraphSelection {
    // These are raw paragraph offsets. Do not clamp them to display length; SentenceLineLayout
    // may collapse source whitespace, so the two lengths are allowed to differ.
    val from = range.first.coerceAtLeast(0)
    val to = range.last.coerceAtLeast(from - 1) + 1
    val displayStart = lines.displayOffset(from).coerceIn(0, lines.length)
    var displayEnd = lines.displayOffset(to).coerceIn(0, lines.length)
    if (displayEnd <= displayStart && to > from && lines.length > 0) {
        // Several raw offsets can collapse to one display position (whitespace runs, sentence
        // boundaries and list markers). The word counter still sees those characters, so the
        // highlight must not vanish. Find the first distinct display position in the range,
        // sampling at most 64 steps to keep this constant-time on a 120 Hz drag frame.
        val step = maxOf(1, (to - from) / 64)
        var raw = from + 1
        while (raw < to) {
            val candidate = lines.displayOffset(raw).coerceIn(0, lines.length)
            if (candidate > displayStart) {
                displayEnd = candidate
                break
            }
            raw += step
        }
        if (displayEnd <= displayStart) displayEnd = lines.length
    }
    return ResolvedParagraphSelection(
        paragraph = paragraph,
        startPoint = TextPoint(paragraph, from),
        endPoint = TextPoint(paragraph, to),
        rawRange = from until to,
        displayStart = displayStart,
        displayEndExclusive = displayEnd,
        displayRange = if (displayEnd > displayStart) displayStart until displayEnd else null
    )
}

// ---- handle geometry -------------------------------------------------------------

/** Root-space rectangle of a handle's touch target, with its visual tip in box-local space. */
internal data class HandlePlacement(
    val left: Float,
    val top: Float,
    val size: Float,
    val headRadius: Float,
    val centerX: Float,
    val centerY: Float,
    val tipX: Float,
    val tipY: Float
)

/** Fraction of the touch box above the text line. Keeps the teardrop tip on the text. */
internal const val HANDLE_TOP_FRACTION = 0.25f

/** Fraction of the touch box where the circular head is drawn. */
internal const val HANDLE_HEAD_FRACTION = 0.56f

/**
 * Clamp a handle completely inside the visible text viewport.
 *
 * The touch box never crosses a screen edge, so it cannot collide with Android's edge-back
 * gesture. The head is inset by its own radius, so a handle at offset zero is still fully drawn,
 * and the tip stays on the selection anchor inside the box.
 */
internal fun placeHandle(
    anchorX: Float,
    anchorY: Float,
    viewportLeft: Float,
    viewportTop: Float,
    viewportRight: Float,
    viewportBottom: Float,
    touchSizePx: Float,
    headRadiusPx: Float,
    edgePaddingPx: Float = 0f
): HandlePlacement {
    val padding = edgePaddingPx.coerceAtLeast(0f)
    val usableWidth = (viewportRight - viewportLeft - 2f * padding).coerceAtLeast(0f)
    val usableHeight = (viewportBottom - viewportTop - 2f * padding).coerceAtLeast(0f)
    val size = minOf(touchSizePx, usableWidth, usableHeight).coerceAtLeast(1f)
    val radius = minOf(headRadiusPx, size / 2f).coerceAtLeast(0f)

    val minLeft = viewportLeft + padding
    val maxLeft = maxOf(minLeft, viewportRight - padding - size)
    val safeLeft = minLeft + radius
    val safeRight = maxOf(safeLeft, viewportRight - padding - radius)
    val headRootX = anchorX.coerceIn(safeLeft, safeRight)
    val wantedLeft = headRootX - size / 2f
    val left = wantedLeft.coerceIn(minLeft, maxLeft)

    val minTop = viewportTop + padding
    val maxTop = maxOf(minTop, viewportBottom - padding - size)
    val wantedTop = anchorY - HANDLE_TOP_FRACTION * size
    val top = wantedTop.coerceIn(minTop, maxTop)

    val headX = (headRootX - left).coerceIn(radius, size - radius)
    val headY = HANDLE_HEAD_FRACTION * size
    val tipX = (anchorX - left).coerceIn(0f, size)
    val tipY = (anchorY - top).coerceIn(0f, size)
    return HandlePlacement(left, top, size, radius, headX, headY, tipX, tipY)
}

/** Vertical band a handle occupies, used to decide whether it is clear of the chrome. */
internal data class HandleBand(val top: Float, val bottom: Float)

internal fun handleBand(anchorY: Float, touchSizePx: Float): HandleBand = HandleBand(
    top = anchorY - HANDLE_TOP_FRACTION * touchSizePx,
    bottom = anchorY + (1f - HANDLE_TOP_FRACTION) * touchSizePx
)

/**
 * Smallest scroll that brings both handles into the clear reading viewport.
 *
 * A positive delta scrolls the page up. When the selection is taller than the viewport, the
 * lower handle wins because it is the one that would otherwise sit behind the action pill.
 */
internal fun selectionRevealDelta(
    start: HandleBand,
    end: HandleBand,
    safeTop: Float,
    safeBottom: Float,
    gapPx: Float
): Float {
    val firstTop = minOf(start.top, end.top)
    val lastBottom = maxOf(start.bottom, end.bottom)
    val below = lastBottom - (safeBottom - gapPx)
    val above = firstTop - (safeTop + gapPx)
    return when {
        below > 0f -> below
        above < 0f -> above
        else -> 0f
    }
}

/**
 * Proportional auto-scroll step while a handle is held in an edge zone.
 *
 * Zero outside the zone, rising to [maxStepPx] at the boundary. Returning a signed float instead
 * of launching work keeps the drag frame allocation free.
 */
internal fun selectionEdgeScrollStep(
    fingerY: Float,
    safeTop: Float,
    safeBottom: Float,
    edgePx: Float,
    maxStepPx: Float
): Float {
    if (edgePx <= 0f) return 0f
    val topEdge = safeTop + edgePx
    val bottomEdge = safeBottom - edgePx
    return when {
        fingerY < topEdge -> -maxStepPx * ((topEdge - fingerY) / edgePx).coerceIn(0f, 1f)
        fingerY > bottomEdge && bottomEdge > topEdge ->
            maxStepPx * ((fingerY - bottomEdge) / edgePx).coerceIn(0f, 1f)
        else -> 0f
    }
}

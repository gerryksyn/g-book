package id.gerry.gbook.ui.share

import kotlin.math.max

/**
 * The single source of truth for review and quote share-card text.
 *
 * Everything in this file is pure Kotlin with no Android dependency. The Canvas exporter, the
 * in-app preview and the JVM tests all consume the same normalized text, the same wrapped lines
 * and the same slide boundaries. There is no second measurement pass and no ellipsis path on the
 * body: if a line does not fit, the text is split onto the next card instead of being cut.
 *
 * v1.4.0 removed the last place where the layout could disagree with the renderer. Until v1.3.9
 * wrapping used a static character-width table, which under-measured Android's italic serif and
 * let long lines run past the card border. Wrapping now asks a [TextWidthMeasurer] for the width
 * of every candidate line. On Android that measurer is backed by the exact `TextPaint` the
 * renderer draws with, so a line that fits here fits on the canvas by construction.
 */

/**
 * Measures rendered text width in pixels.
 *
 * Implementations must be deterministic for a given input: the layout is computed once and the
 * same numbers are used for the PNG, the preview and the live fit label. [bold] and [italic]
 * select the face, matching the four serif variants the cards draw with.
 */
internal interface TextWidthMeasurer {
    fun measure(text: String, textSizePx: Float, bold: Boolean, italic: Boolean): Float
}

/**
 * Advance width of each printable ASCII character, in ems, for the serif face the cards use.
 *
 * This is the fallback used by JVM tests and by any caller that has no Paint. It is Times-style
 * metrics, which sit within a few percent of Android's Noto Serif. The app itself never relies on
 * it for drawing: [AndroidTextMeasurer] measures with the real Paint.
 */
private val ShareCharAdvance = floatArrayOf(
    0.250f, 0.333f, 0.408f, 0.500f, 0.500f, 0.833f, 0.778f, 0.180f, // space ! " # $ % & '
    0.333f, 0.333f, 0.500f, 0.564f, 0.250f, 0.333f, 0.250f, 0.278f, // ( ) * + , - . /
    0.500f, 0.500f, 0.500f, 0.500f, 0.500f, 0.500f, 0.500f, 0.500f, // 0-7
    0.500f, 0.500f, 0.278f, 0.278f, 0.564f, 0.564f, 0.564f, 0.444f, // 8 9 : ; < = > ?
    0.921f, 0.722f, 0.667f, 0.667f, 0.722f, 0.611f, 0.556f, 0.722f, // @ A B C D E F G
    0.722f, 0.333f, 0.389f, 0.722f, 0.611f, 0.889f, 0.722f, 0.722f, // H I J K L M N O
    0.722f, 0.556f, 0.722f, 0.667f, 0.556f, 0.611f, 0.722f, 0.722f, // P Q R S T U V W
    0.944f, 0.722f, 0.722f, 0.611f, 0.333f, 0.278f, 0.333f, 0.469f, // X Y Z [ \ ] ^
    0.500f, 0.333f, 0.444f, 0.500f, 0.444f, 0.500f, 0.444f, 0.333f, // _ ` a b c d e f
    0.500f, 0.500f, 0.278f, 0.278f, 0.500f, 0.278f, 0.778f, 0.500f, // g h i j k l m n
    0.500f, 0.500f, 0.500f, 0.333f, 0.389f, 0.278f, 0.500f, 0.500f, // o p q r s t u v
    0.722f, 0.500f, 0.500f, 0.444f, 0.480f, 0.200f, 0.480f, 0.541f  // w x y z { | } ~
)

/** Width used for anything outside printable ASCII, in ems. */
private const val ShareDefaultAdvance = 0.500f

/**
 * Deterministic table-backed measurer.
 *
 * Used by JVM tests and as the safe fallback when no Paint is available. Bold and italic apply
 * the modest embolden and shear a serif face really adds, so a layout decision made against this
 * measurer is never optimistic about how much room a line needs.
 */
internal object MetricTextMeasurer : TextWidthMeasurer {
    override fun measure(text: String, textSizePx: Float, bold: Boolean, italic: Boolean): Float {
        var em = 0f
        for (ch in text) {
            val code = ch.code
            em += if (code in 32..126) ShareCharAdvance[code - 32] else ShareDefaultAdvance
        }
        val weight = if (bold) 1.06f else 1f
        val slant = if (italic) 1.02f else 1f
        return em * textSizePx * weight * slant
    }
}

/**
 * Right-side overhang allowance, in pixels.
 *
 * Italic serif glyphs lean past their advance box and rounded joins can overshoot by a fraction
 * of the type size. Reserving this much on the right of every measured line is what makes
 * right-edge clipping impossible even when the measurement is a few percent off.
 */
internal fun shareSafetyMargin(textSizePx: Float, italic: Boolean): Float =
    if (italic) max(12f, textSizePx * 0.25f) else 8f

/** Length tiers. Short is the largest type; Long is the smallest that is still comfortable. */
internal enum class ShareSlideTier { Short, Medium, Long }

/**
 * Type and spacing for one tier.
 *
 * [spSize] is the equivalent size on a phone at 2x density and is the number shown in the
 * release notes; [textSize] is the canvas-pixel size actually drawn. Keeping both in one value
 * stops the preview from inventing a third scale.
 *
 * v1.4.0 steps are 38 / 34 / 31 canvas pixels at roughly 1.4x line height, with a fixed 22px
 * paragraph gap. The line height ratio is asserted in the tests.
 */
internal data class ShareTypography(
    val tier: ShareSlideTier,
    val spSize: Float,
    val textSize: Float,
    val lineHeight: Float,
    val paragraphGap: Float
)

/** The three steps, largest first. */
internal fun shareTypography(tier: ShareSlideTier): ShareTypography = when (tier) {
    ShareSlideTier.Short -> ShareTypography(ShareSlideTier.Short, 19f, 38f, 53f, 22f)
    ShareSlideTier.Medium -> ShareTypography(ShareSlideTier.Medium, 17f, 34f, 48f, 22f)
    ShareSlideTier.Long -> ShareTypography(ShareSlideTier.Long, 15.5f, 31f, 44f, 22f)
}

/**
 * Joins single line breaks inside a paragraph and keeps intentional paragraph breaks.
 *
 * Only an explicit blank line in the source, written as `\n\n`, is a paragraph break. Every other
 * newline is a soft wrap and reads as a space, including a line that contains only spaces.
 * Carriage returns and stray spaces on a line are normalized away.
 */
internal fun normalizeShareBody(raw: String): String =
    raw.replace("\r\n", "\n").replace('\r', '\n')
        .split("\n\n")
        .map { chunk ->
            chunk.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        }
        .filter { it.isNotEmpty() }
        .joinToString("\n\n")

/**
 * Cleans author metadata for a card footer.
 *
 * Publisher feeds often end an author string with a stray separator, for example
 * "Rivera, Elena;". The card prints one line, so the trailing delimiter is removed without
 * touching separators inside the name.
 */
internal fun cleanShareAuthor(raw: String): String =
    raw.replace('\r', ' ').replace('\n', ' ')
        .trim()
        .trimEnd(';', ',', ' ')
        .trim()

/**
 * Wraps one paragraph against [maxWidth] using real measured widths.
 *
 * Word breaks are preferred. A single token wider than the column (a URL, or a script without
 * spaces) is broken by character as a last resort so it can never run past the right border.
 * [maxWidth] is already net of [shareSafetyMargin], so every returned line satisfies
 * `measured width + safety <= column`.
 */
internal fun wrapShareParagraph(
    paragraph: String,
    textSize: Float,
    maxWidth: Float,
    measurer: TextWidthMeasurer,
    bold: Boolean = false,
    italic: Boolean = false
): List<String> {
    if (paragraph.isBlank()) return listOf("")
    val limit = maxWidth.coerceAtLeast(1f)
    val lines = mutableListOf<String>()
    val current = StringBuilder()
    var currentWidth = 0f
    val spaceWidth = measurer.measure(" ", textSize, bold, italic)
    paragraph.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
        val wordWidth = measurer.measure(word, textSize, bold, italic)
        // Never split a normal word; only a token that cannot fit on a line by itself.
        val pieces = if (wordWidth <= limit) {
            listOf(word)
        } else {
            breakWordByCharacters(word, textSize, limit, measurer, bold, italic)
        }
        pieces.forEach { piece ->
            val pieceWidth = if (pieces.size == 1) wordWidth else measurer.measure(piece, textSize, bold, italic)
            when {
                current.isEmpty() -> {
                    current.append(piece)
                    currentWidth = pieceWidth
                }
                currentWidth + spaceWidth + pieceWidth <= limit -> {
                    current.append(' ').append(piece)
                    currentWidth += spaceWidth + pieceWidth
                }
                else -> {
                    lines += current.toString()
                    current.setLength(0)
                    current.append(piece)
                    currentWidth = pieceWidth
                }
            }
        }
    }
    if (current.isNotEmpty()) lines += current.toString()
    return lines
}

/** Splits a token wider than the column into character-sized chunks that each fit. */
private fun breakWordByCharacters(
    word: String,
    textSize: Float,
    maxWidth: Float,
    measurer: TextWidthMeasurer,
    bold: Boolean,
    italic: Boolean
): List<String> {
    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    word.forEach { ch ->
        val candidate = current.toString() + ch
        if (current.isNotEmpty() && measurer.measure(candidate, textSize, bold, italic) > maxWidth) {
            chunks += current.toString()
            current.setLength(0)
        }
        current.append(ch)
    }
    if (current.isNotEmpty()) chunks += current.toString()
    return chunks
}

/**
 * Wraps [text] to at most [maxLines], ellipsizing the last line when it does not fit.
 *
 * Used for the author line and the progress-card identity, where the box has a fixed line
 * budget. Review and quote titles never go through this path: they are never truncated, only
 * stepped down until their full wrapped stack fits.
 */
internal fun wrapShareLimited(
    text: String,
    textSize: Float,
    maxWidth: Float,
    maxLines: Int,
    measurer: TextWidthMeasurer,
    bold: Boolean = false,
    italic: Boolean = false
): List<String> {
    val clean = text.replace(Regex("\\s+"), " ").trim()
    if (clean.isEmpty()) return emptyList()
    val limit = maxWidth.coerceAtLeast(1f)
    val lines = wrapShareParagraph(clean, textSize, limit, measurer, bold, italic)
    if (lines.size <= maxLines) return lines
    val kept = lines.take(maxLines).toMutableList()
    kept[kept.lastIndex] = ellipsizeShareLine(kept.last(), textSize, limit, measurer, bold, italic)
    return kept
}

/** Trims [line] back until it plus an ellipsis fits [maxWidth]. */
private fun ellipsizeShareLine(
    line: String,
    textSize: Float,
    maxWidth: Float,
    measurer: TextWidthMeasurer,
    bold: Boolean,
    italic: Boolean
): String {
    val ellipsis = "\u2026"
    if (measurer.measure(line + ellipsis, textSize, bold, italic) <= maxWidth) return line + ellipsis
    var end = line.length
    while (end > 1) {
        end--
        val candidate = line.substring(0, end).trimEnd() + ellipsis
        if (measurer.measure(candidate, textSize, bold, italic) <= maxWidth) return candidate
    }
    return ellipsis
}

/**
 * A run of wrapped lines that belongs together.
 *
 * [gapBefore] is true only when the source text had an explicit `\n\n` before this block. A block
 * split out of a long paragraph at a sentence boundary carries false, so the renderer never draws
 * a paragraph gap in the middle of one the reader wrote as a single paragraph.
 */
internal data class ShareTextBlock(val lines: List<String>, val gapBefore: Boolean)

/** One card of a paginated review or quote. */
internal data class ShareSlide(
    val index: Int,
    val total: Int,
    val blocks: List<ShareTextBlock>
) {
    /** Wrapped lines per block, kept for tests and for callers that only need the text. */
    val paragraphs: List<List<String>> get() = blocks.map { it.lines }
    val lineCount: Int get() = blocks.sumOf { it.lines.size }

    /** Flat text with a blank line only where the reader actually wrote one. */
    val text: String get() = buildString {
        blocks.forEachIndexed { index, block ->
            if (index > 0) append(if (block.gapBefore) "\n\n" else " ")
            append(block.lines.joinToString(" "))
        }
    }

    /** Page badge printed on cards that belong to a multi-slide set. */
    val badge: String get() = "$index / $total"
}

/** Exact ink height of a set of blocks, including only real paragraph gaps. */
internal fun shareBlocksHeight(blocks: List<ShareTextBlock>, typography: ShareTypography): Float {
    var height = 0f
    blocks.forEachIndexed { index, block ->
        if (index > 0 && block.gapBefore) height += typography.paragraphGap
        height += block.lines.size * typography.lineHeight
    }
    return height
}

/** Exact ink height of a slide at its tier. */
internal fun shareSlideContentHeight(slide: ShareSlide, typography: ShareTypography): Float =
    shareBlocksHeight(slide.blocks, typography)

/** Wraps every paragraph of [body] at [typography], before any pagination decision. */
internal fun wrapShareBody(
    body: String,
    typography: ShareTypography,
    maxWidth: Float,
    measurer: TextWidthMeasurer,
    bold: Boolean = false,
    italic: Boolean = false
): List<ShareTextBlock> =
    body.split("\n\n").filter { it.isNotBlank() }.mapIndexed { index, paragraph ->
        ShareTextBlock(
            wrapShareParagraph(paragraph, typography.textSize, maxWidth, measurer, bold, italic),
            index > 0
        )
    }

/**
 * The largest type step whose wrapped text really fits [bodyHeight].
 *
 * The text is wrapped at each step and measured in pixels, so the decision follows the actual
 * height on the canvas rather than a word or character count. When even the smallest step
 * overflows, [ShareSlideTier.Long] is returned and the planner paginates instead of shrinking
 * further, because 31px is the readability floor.
 */
internal fun shareTierFor(
    body: String,
    bodyWidth: Float,
    bodyHeight: Float,
    measurer: TextWidthMeasurer,
    bold: Boolean = false,
    italic: Boolean = false
): ShareSlideTier {
    val width = bodyWidth.coerceAtLeast(1f)
    val height = bodyHeight.coerceAtLeast(1f)
    return ShareSlideTier.entries.firstOrNull { tier ->
        val typography = shareTypography(tier)
        shareBlocksHeight(wrapShareBody(body, typography, width, measurer, bold, italic), typography) <= height
    } ?: ShareSlideTier.Long
}

/** The complete pagination decision for one review or one quote. */
internal data class ShareCardPlan(
    val tier: ShareSlideTier,
    val typography: ShareTypography,
    val wordCount: Int,
    val charCount: Int,
    val normalizedText: String,
    val slides: List<ShareSlide>,
    val bodyWidth: Float,
    val bodyHeight: Float
) {
    val slideCount: Int get() = slides.size
    val fitsOneCard: Boolean get() = slideCount == 1
    val isPaginated: Boolean get() = slideCount > 1

    /** Shared by the review sheet and the quote toolbar so both report the exact same rule. */
    val statusLabel: String get() = "$wordCount ${if (wordCount == 1) "word" else "words"} · " +
        if (fitsOneCard) "Fits on 1 card" else "$slideCount cards"
}

/**
 * Chooses the type tier and splits [rawText] into as many cards as it needs.
 *
 * [tier] pins the type step when the caller has already measured it against its own card geometry.
 * Left null, the step is chosen by measuring the wrapped text against [bodyHeight].
 *
 * Splitting happens at paragraph boundaries first and sentence boundaries second. Only a
 * sentence that cannot fit alone is broken at word boundaries. No slide boundary ever cuts a
 * word, and every word from the normalized source appears on exactly one slide.
 */
internal fun planShareCards(
    rawText: String,
    bodyWidth: Float,
    bodyHeight: Float,
    measurer: TextWidthMeasurer,
    tier: ShareSlideTier? = null,
    bold: Boolean = false,
    italic: Boolean = false
): ShareCardPlan {
    val body = normalizeShareBody(rawText)
    val width = bodyWidth.coerceAtLeast(1f)
    val height = bodyHeight.coerceAtLeast(1f)
    val typography = shareTypography(
        tier ?: shareTierFor(body, width, height, measurer, bold, italic)
    )
    val wordCount = body.split(Regex("\\s+")).count { it.isNotEmpty() }

    // Each segment is guaranteed to fit one card. Only the first piece of a real paragraph asks
    // for a paragraph gap. Sentence-level pieces of an oversized paragraph read as continuous text.
    val segments = mutableListOf<ShareTextBlock>()
    body.split("\n\n").filter { it.isNotBlank() }.forEachIndexed { paragraphIndex, paragraph ->
        val gapBefore = paragraphIndex > 0
        val whole = wrapShareParagraph(paragraph, typography.textSize, width, measurer, bold, italic)
        if (whole.size * typography.lineHeight <= height) {
            segments += ShareTextBlock(whole, gapBefore)
        } else {
            var firstPiece = true
            splitSentences(paragraph).forEach { sentence ->
                val lines = wrapShareParagraph(sentence, typography.textSize, width, measurer, bold, italic)
                val pieces = if (lines.size * typography.lineHeight <= height) {
                    listOf(lines)
                } else {
                    chunkWords(sentence, typography, width, height, measurer, bold, italic).map {
                        wrapShareParagraph(it, typography.textSize, width, measurer, bold, italic)
                    }
                }
                pieces.forEach { piece ->
                    segments += ShareTextBlock(piece, gapBefore && firstPiece)
                    firstPiece = false
                }
            }
        }
    }

    // Greedy packing. A gap is charged only when the next block really is a new paragraph.
    val packed = mutableListOf<List<ShareTextBlock>>()
    var current = mutableListOf<ShareTextBlock>()
    var used = 0f
    segments.forEach { block ->
        val segmentHeight = block.lines.size * typography.lineHeight
        val gap = if (current.isNotEmpty() && block.gapBefore) typography.paragraphGap else 0f
        if (current.isNotEmpty() && used + gap + segmentHeight > height) {
            packed.add(current.toList())
            current = mutableListOf()
            used = 0f
        }
        val actualGap = if (current.isNotEmpty() && block.gapBefore) typography.paragraphGap else 0f
        current += block
        used += actualGap + segmentHeight
    }
    if (current.isNotEmpty()) packed.add(current.toList())
    if (packed.isEmpty()) packed.add(emptyList())

    val total = packed.size
    val slides = packed.mapIndexed { i, blocks ->
        ShareSlide(index = i + 1, total = total, blocks = blocks)
    }
    return ShareCardPlan(
        tier = typography.tier,
        typography = typography,
        wordCount = wordCount,
        charCount = body.length,
        normalizedText = body,
        slides = slides,
        bodyWidth = width,
        bodyHeight = height
    )
}

/** The secondary footer action: save when there is something to keep, otherwise skip. */
internal enum class ReviewFooterAction { SaveAndClose, SkipForNow }

internal fun reviewFooterAction(hasRating: Boolean, hasReview: Boolean): ReviewFooterAction =
    if (hasRating || hasReview) ReviewFooterAction.SaveAndClose else ReviewFooterAction.SkipForNow

/** Splits a paragraph after sentence-ending punctuation. Punctuation is kept on the sentence. */
private fun splitSentences(paragraph: String): List<String> {
    val result = mutableListOf<String>()
    val current = StringBuilder()
    paragraph.forEachIndexed { index, ch ->
        current.append(ch)
        val next = paragraph.getOrNull(index + 1)
        if ((ch == '.' || ch == '!' || ch == '?') && next != null && next.isWhitespace()) {
            val sentence = current.toString().trim()
            if (sentence.isNotEmpty()) result += sentence
            current.clear()
        }
    }
    val tail = current.toString().trim()
    if (tail.isNotEmpty()) result += tail
    return result
}

/** Last-resort split of one overlong sentence at word boundaries, never inside a word. */
private fun chunkWords(
    sentence: String,
    typography: ShareTypography,
    width: Float,
    height: Float,
    measurer: TextWidthMeasurer,
    bold: Boolean,
    italic: Boolean
): List<String> {
    val result = mutableListOf<String>()
    val buffer = StringBuilder()
    sentence.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
        val candidate = if (buffer.isEmpty()) word else "$buffer $word"
        val lines = wrapShareParagraph(candidate, typography.textSize, width, measurer, bold, italic)
        if (lines.size * typography.lineHeight <= height || buffer.isEmpty()) {
            buffer.clear()
            buffer.append(candidate)
        } else {
            result += buffer.toString()
            buffer.clear()
            buffer.append(word)
        }
    }
    if (buffer.isNotBlank()) result += buffer.toString().trim()
    return result
}

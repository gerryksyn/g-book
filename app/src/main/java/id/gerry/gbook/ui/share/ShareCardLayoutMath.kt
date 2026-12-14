package id.gerry.gbook.ui.share

import kotlin.math.floor
import kotlin.math.max

/**
 * The single source of truth for review and quote share-card text.
 *
 * Before v1.3.7 the review card and the quote card measured text in two different places: the
 * review card used a word-count tier in [ShareUtils] and the quote card used a Paint-only size
 * search. Both capped the block at a hard-coded line count and ellipsized the last line, so a
 * long review or quote silently lost its ending. Worse, the Compose preview re-measured with
 * Compose's metrics, so what the reader saw was not always what the exported PNG contained.
 *
 * Everything in this file is deliberately pure Kotlin with no Android dependency. The Canvas
 * exporter, the Compose preview and the JVM tests all consume the same normalized text, the same
 * wrapped lines and the same slide boundaries. There is no second measurement pass and no
 * ellipsis path: if a line does not fit, the text is split onto the next card instead of being
 * cut.
 */

/** Comfortable single-card ceiling used only to choose the type tier. */
internal const val ShareSlideMaxChars = 1250

/** Text is wrapped with a deliberately conservative serif advance so preview and PNG agree. */
private const val CharWidthRatio = 0.52f

/** Length tiers. Short stays at the original hero layout; longer entries compact the header. */
internal enum class ShareSlideTier { Short, Medium, Long }

/**
 * Type and spacing for one tier.
 *
 * [spSize] is the equivalent size on a phone at 2x density and is the number shown in the
 * release notes; [textSize] is the canvas-pixel size actually drawn. Keeping both in one value
 * stops the preview from inventing a third scale.
 */
internal data class ShareTypography(
    val tier: ShareSlideTier,
    val spSize: Float,
    val textSize: Float,
    val lineHeight: Float,
    val paragraphGap: Float
)

internal fun shareTypography(charCount: Int): ShareTypography = when {
    charCount <= 260 -> ShareTypography(ShareSlideTier.Short, 18f, 36f, 49f, 22f)
    charCount <= 650 -> ShareTypography(ShareSlideTier.Medium, 15.5f, 31f, 42f, 17f)
    else -> ShareTypography(ShareSlideTier.Long, 13f, 26f, 34f, 6f)
}

/**
 * Joins single line breaks inside a paragraph and keeps intentional paragraph breaks.
 *
 * A review typed into a phone keyboard and a quote copied out of the reader both arrive with
 * hard newlines. Only an explicit blank line in the source, written as `\n\n`, is a paragraph
 * break. Every other newline is a soft wrap and reads as a space, including a line that contains
 * only spaces. Carriage returns and stray spaces on a line are normalized away.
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
 * "Walters, Margaret;". The card prints one line, so the trailing delimiter is removed without
 * touching separators inside the name.
 */
internal fun cleanShareAuthor(raw: String): String =
    raw.replace('\r', ' ').replace('\n', ' ')
        .trim()
        .trimEnd(';', ',', ' ')
        .trim()

/** The number of columns a line may occupy at this size and width. */
internal fun shareLineCapacity(textSize: Float, maxWidth: Float): Int =
    max(4, floor(maxWidth / (textSize * CharWidthRatio)).toInt())

/**
 * Wraps one paragraph deterministically.
 *
 * Word breaks are preferred. A single token wider than the column (a URL, or a script without
 * spaces) is broken by character as a last resort so it cannot run off the card. The same
 * function is used for measuring and for drawing, which is what makes the PNG and the preview
 * agree line for line.
 */
internal fun wrapShareParagraph(paragraph: String, textSize: Float, maxWidth: Float): List<String> {
    if (paragraph.isBlank()) return listOf("")
    val capacity = shareLineCapacity(textSize, maxWidth)
    val lines = mutableListOf<String>()
    var current = ""
    paragraph.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
        // Never split a normal word; only a token that cannot fit on a line by itself.
        val pieces = if (word.length <= capacity) listOf(word) else word.chunked(capacity)
        pieces.forEach { piece ->
            val candidate = if (current.isEmpty()) piece else "$current $piece"
            if (candidate.length <= capacity || current.isEmpty()) {
                current = candidate
            } else {
                lines += current
                current = piece
            }
        }
    }
    if (current.isNotEmpty()) lines += current
    return lines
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

/** Top of a short block inside a taller box, so short entries get even top and bottom margins. */
internal fun shareCenteredTop(box: StoryBox, contentHeight: Float): Float =
    box.top + ((box.height - contentHeight) / 2f).coerceAtLeast(0f)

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
 * Splitting happens at paragraph boundaries first and sentence boundaries second. Only a
 * sentence that cannot fit alone is broken at word boundaries. No slide boundary ever cuts a
 * word, and every word from the normalized source appears on exactly one slide.
 */
internal fun planShareCards(
    rawText: String,
    bodyWidth: Float,
    bodyHeight: Float
): ShareCardPlan {
    val body = normalizeShareBody(rawText)
    val typography = shareTypography(body.length)
    val width = bodyWidth.coerceAtLeast(1f)
    val height = bodyHeight.coerceAtLeast(1f)
    val wordCount = body.split(Regex("\\s+")).count { it.isNotEmpty() }

    // Each segment is guaranteed to fit one card. Only the first piece of a real paragraph asks
    // for a paragraph gap. Sentence-level pieces of an oversized paragraph read as continuous text.
    val segments = mutableListOf<ShareTextBlock>()
    body.split("\n\n").filter { it.isNotBlank() }.forEachIndexed { paragraphIndex, paragraph ->
        val gapBefore = paragraphIndex > 0
        val whole = wrapShareParagraph(paragraph, typography.textSize, width)
        if (whole.size * typography.lineHeight <= height) {
            segments += ShareTextBlock(whole, gapBefore)
        } else {
            var firstPiece = true
            splitSentences(paragraph).forEach { sentence ->
                val lines = wrapShareParagraph(sentence, typography.textSize, width)
                val pieces = if (lines.size * typography.lineHeight <= height) {
                    listOf(lines)
                } else {
                    chunkWords(sentence, typography, width, height).map {
                        wrapShareParagraph(it, typography.textSize, width)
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

/** Short label for the review sheet and the quote toolbar. */
internal fun shareFitStatus(rawText: String, bodyWidth: Float, bodyHeight: Float): String =
    planShareCards(rawText, bodyWidth, bodyHeight).statusLabel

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
    height: Float
): List<String> {
    val result = mutableListOf<String>()
    val buffer = StringBuilder()
    sentence.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
        val candidate = if (buffer.isEmpty()) word else "$buffer $word"
        val lines = wrapShareParagraph(candidate, typography.textSize, width)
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

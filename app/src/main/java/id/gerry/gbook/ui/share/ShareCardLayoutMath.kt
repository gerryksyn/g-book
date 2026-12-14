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
    else -> ShareTypography(ShareSlideTier.Long, 13f, 26f, 34f, 8f)
}

/**
 * Joins single line breaks inside a paragraph and keeps intentional paragraph breaks.
 *
 * A review typed into a phone keyboard and a quote copied out of the reader both arrive with
 * hard newlines. A single newline is a soft wrap in the source and must read as a space; a blank
 * line is a real paragraph break and is kept as exactly one `\n\n`. Carriage returns, stray
 * spaces on a line and runs of blank lines are normalized away.
 */
internal fun normalizeShareBody(raw: String): String {
    val lines = raw.replace("\r\n", "\n").replace('\r', '\n')
        .lines().map { it.trim() }
    val paragraphs = mutableListOf<String>()
    val current = StringBuilder()
    fun flush() {
        if (current.isNotBlank()) {
            paragraphs += current.toString().trim()
            current.clear()
        }
    }
    lines.forEach { line ->
        if (line.isEmpty()) {
            flush()
        } else {
            if (current.isNotEmpty()) current.append(' ')
            current.append(line)
        }
    }
    flush()
    return paragraphs.joinToString("\n\n")
}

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

/** One card of a paginated review or quote. [paragraphs] holds wrapped lines per paragraph. */
internal data class ShareSlide(
    val index: Int,
    val total: Int,
    val paragraphs: List<List<String>>
) {
    val lineCount: Int get() = paragraphs.sumOf { it.size }

    /** Flat text with one space between wrapped lines and a blank line between paragraphs. */
    val text: String get() = paragraphs.joinToString("\n\n") { it.joinToString(" ") }

    /** Page badge printed on cards that belong to a multi-slide set. */
    val badge: String get() = "$index / $total"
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

    // Each entry is the wrapped lines of one segment that is guaranteed to fit one card.
    val segments = mutableListOf<List<String>>()
    body.split("\n\n").filter { it.isNotBlank() }.forEach { paragraph ->
        val whole = wrapShareParagraph(paragraph, typography.textSize, width)
        if (whole.size * typography.lineHeight <= height) {
            segments += whole
        } else {
            splitSentences(paragraph).forEach { sentence ->
                val lines = wrapShareParagraph(sentence, typography.textSize, width)
                if (lines.size * typography.lineHeight <= height) {
                    segments += lines
                } else {
                    chunkWords(sentence, typography, width, height).forEach { chunk ->
                        segments += wrapShareParagraph(chunk, typography.textSize, width)
                    }
                }
            }
        }
    }

    // Greedy packing with a paragraph gap between segments on the same slide.
    val packed = mutableListOf<List<List<String>>>()
    var current = mutableListOf<List<String>>()
    var used = 0f
    segments.forEach { lines ->
        val segmentHeight = lines.size * typography.lineHeight
        val gap = if (current.isEmpty()) 0f else typography.paragraphGap
        if (current.isNotEmpty() && used + gap + segmentHeight > height) {
            packed.add(current.toList())
            current = mutableListOf()
            used = 0f
        }
        val actualGap = if (current.isEmpty()) 0f else typography.paragraphGap
        current += lines
        used += actualGap + segmentHeight
    }
    if (current.isNotEmpty()) packed.add(current.toList())
    if (packed.isEmpty()) packed.add(emptyList())

    val total = packed.size
    val slides = packed.mapIndexed { i, paragraphs ->
        ShareSlide(index = i + 1, total = total, paragraphs = paragraphs)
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

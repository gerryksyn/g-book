package id.gerry.gbook

/**
 * One text line captured from a PDF page.
 *
 * Coordinates are top-down (origin at the top-left of the crop box), which is what
 * `TextPosition.getYDirAdj()` already reports, so they can be compared directly.
 *
 * @property order capture order, used as a stable tiebreaker when two lines share a baseline
 * @property width rendered width of the line in points
 * @property height rendered height of the line in points
 */
internal data class PdfTextLine(
    val text: String,
    val pageIndex: Int,
    val fontSize: Float,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val order: Int = 0
)

/** Printable area of one page, in points. */
internal data class PdfPageSize(val width: Float, val height: Float)

/** A heading the reflow recognised, already mapped onto a paragraph index. */
internal data class PdfHeading(val paragraphIndex: Int, val title: String, val level: Int)

/** Where a paragraph begins, so an image can be anchored to the text that follows it. */
internal data class PdfParagraphStart(val pageIndex: Int, val y: Float)

internal data class PdfReflowResult(
    val paragraphs: List<String>,
    val headings: List<PdfHeading>,
    val starts: List<PdfParagraphStart>
)

/**
 * Turns the flat, hard-wrapped lines a PDF text extractor produces into reading paragraphs.
 *
 * A PDF has no paragraphs. It has glyphs at coordinates, and every visual line ends wherever the
 * typesetter ran out of room. Extraction alone therefore yields one line per row, which reads as
 * broken prose and, worse, makes the sentence tokenizer treat a wrapped line as a real break.
 *
 * This object rebuilds the structure using the signals a typesetter actually leaves behind:
 *
 *  - **leading**: the baseline distance between lines. A paragraph gap is noticeably larger than
 *    the body leading, so the median leading is measured first and used as the yardstick;
 *  - **line fill**: a paragraph's last line is short. A short line that ends in terminal
 *    punctuation is the strongest signal that a paragraph ended;
 *  - **type size**: a jump in font size starts a new block, which is how headings separate;
 *  - **hyphenation**: a line ending in a hyphen is rejoined with the next line when that line
 *    starts lowercase, so `inter-` / `national` becomes `international` rather than
 *    `inter- national`;
 *  - **running furniture**: the same header or footer repeated in the page margins is removed, as
 *    are bare page numbers, so they never become part of a paragraph or a chapter title.
 *
 * Everything here is pure: it takes lines and page sizes and returns text. That keeps the whole
 * reconstruction testable without a PDF file, which matters because this is the part most likely
 * to be wrong on real books.
 */
internal object PdfReflow {

    /** Characters that end a sentence or a paragraph in ordinary prose. */
    private const val SENTENCE_END = ".!?;:\"”’»"

    /** Characters a paragraph may start with after a break. */
    private const val OPENERS = "“‘«\"'([–—"

    /**
     * Most lines a page can carry and still count as sparse.
     *
     * A contents page, a part title, or the closing page of a chapter sits at or below this.
     * A normal page of body prose runs to thirty or forty lines, so the gap is wide and the
     * rule does not need to be precise.
     */
    private const val SPARSE_PAGE_LINES = 8

    private val BULLET_START = Regex("^(?:[•·▪◦‣*]|[-–—]|\\d{1,2}[.)]|[a-zA-Z][.)])\\s+")
    private val PAGE_NUMBER = Regex(
        "^(?:page\\s+)?[-–—]?\\s*(?:\\d{1,4}|[ivxlcdm]{1,7})\\s*(?:[/–—-]\\s*(?:\\d{1,4}|[ivxlcdm]{1,7}))?$",
        RegexOption.IGNORE_CASE
    )

    /**
     * Rebuilds paragraphs, headings and paragraph starts.
     *
     * @param lines every captured line, in any order
     * @param pageSizes one entry per page, used for the line-fill test
     */
    fun reflow(lines: List<PdfTextLine>, pageSizes: List<PdfPageSize>): PdfReflowResult {
        val ordered = lines
            .filter { it.text.isNotBlank() }
            .sortedWith(compareBy({ it.pageIndex }, { it.y }, { it.x }, { it.order }))
        if (ordered.isEmpty()) return PdfReflowResult(emptyList(), emptyList(), emptyList())

        val bodySize = bodyFontSize(ordered)
        val kept = dropRunningFurniture(ordered)
        if (kept.isEmpty()) return PdfReflowResult(emptyList(), emptyList(), emptyList())
        val lead = dominantLeading(kept, bodySize)
        val lineCounts = kept.groupingBy { it.pageIndex }.eachCount()

        val paragraphs = ArrayList<String>(kept.size / 4 + 4)
        val starts = ArrayList<PdfParagraphStart>(kept.size / 4 + 4)
        val headings = ArrayList<PdfHeading>(8)
        val buffer = StringBuilder()
        var startLine: PdfTextLine? = null
        var previous: PdfTextLine? = null

        fun flush(level: Int?) {
            val text = buffer.toString().trim()
            buffer.setLength(0)
            val origin = startLine
            startLine = null
            if (text.isEmpty()) return
            val index = paragraphs.size
            paragraphs += text
            starts += PdfParagraphStart(origin?.pageIndex ?: 0, origin?.y ?: 0f)
            if (level != null) {
                headings += PdfHeading(index, ChapterTitles.normalize(text, headings.size), level)
            }
        }

        for (line in kept) {
            val level = headingLevel(line, bodySize, pageWidth(line.pageIndex, pageSizes))
            if (level != null) {
                // A heading is a paragraph of its own, and the text after it always starts fresh.
                flush(null)
                startLine = line
                appendLine(buffer, line.text)
                flush(level)
                previous = line
                continue
            }
            val last = previous
            if (buffer.isEmpty() || last == null || startsNewParagraph(last, line, bodySize, lead, pageSizes, lineCounts)) {
                flush(null)
                startLine = line
            }
            appendLine(buffer, line.text)
            previous = line
        }
        flush(null)
        return PdfReflowResult(paragraphs, headings, starts)
    }

    // ---- paragraph boundaries ---------------------------------------------------------

    /**
     * True when [line] begins a new paragraph rather than continuing [previous].
     *
     * The order of the checks matters. A page break is decided first because the leading between
     * the last line of one page and the first line of the next is meaningless (they are different
     * coordinate spaces). A paragraph that runs over a page boundary is the common case, so the
     * default across a page is to continue, and only a real break ends it.
     */
    private fun startsNewParagraph(
        previous: PdfTextLine,
        line: PdfTextLine,
        bodySize: Float,
        lead: Float,
        pageSizes: List<PdfPageSize>,
        lineCounts: Map<Int, Int>
    ): Boolean {
        val previousText = previous.text.trim()
        val text = line.text.trim()
        if (text.isEmpty()) return false
        if (line.pageIndex != previous.pageIndex) {
            return startsNewParagraphAcrossPages(previous, line, bodySize, pageSizes, lineCounts)
        }
        val previousEnds = previousText.lastOrNull()?.let { it in SENTENCE_END } == true
        val startsWithOpener = text.firstOrNull()?.let {
            it.isUpperCase() || it.isDigit() || it in OPENERS
        } == true
        val columnWidth = pageWidth(line.pageIndex, pageSizes)
        val shortPrevious = columnWidth > 0f && previous.width < columnWidth * 0.72f

        val gap = line.y - previous.y
        // A blank line between blocks is the clearest signal a PDF can give.
        if (gap > lead * 1.45f) return true
        // A type-size change is a block change, even when the line is short.
        if (kotlin.math.abs(line.fontSize - previous.fontSize) > bodySize * 0.18f) return true
        if (BULLET_START.containsMatchIn(text) && previousEnds) return true
        // Books that mark paragraphs with a first-line indent instead of extra spacing.
        if (previousEnds && line.x - previous.x > bodySize * 0.8f) return true
        // A short terminal line is the classic end of a paragraph, but on its own it also fires
        // whenever a sentence happens to end near the right margin, which would split one
        // justified paragraph into three. Requiring a slightly larger gap as well keeps the rule
        // for real paragraph spacing and drops the false positives.
        return previousEnds && startsWithOpener && shortPrevious && gap > lead * 1.12f
    }

    /**
     * The page-boundary decision, deliberately stricter than the in-page one.
     *
     * Lines on two different pages cannot be compared by leading, so the only evidence left is
     * shape and position. Merging is the default because a paragraph that runs over a page break
     * is the common case and cutting it in two is the more visible error. The catch is that a
     * table of contents page ends exactly like a broken paragraph: a short line, often with no
     * terminal punctuation, on a page with almost no other text. Joining that to the first line of
     * the next page produced "EPILOGUE Dear Sixth Hokage Five hundred meters above the ground…",
     * one sentence made of a contents entry and the opening of the story.
     *
     * A break is therefore taken when any of these hold:
     *
     *  - the previous line is heading shaped (all caps, or a numbered chapter or part title);
     *  - the previous page is sparse, meaning the line sits on a page with very little text, which
     *    is what a contents page or a part title page looks like;
     *  - the previous line ended a sentence and did not reach the right margin, or stopped short
     *    with no terminal punctuation on a full page, so it is a terminal line rather than a wrap;
     *  - the next page starts with a fresh indent, which is what a new section looks like;
     *  - the type size changes, which is a block change on the same page too.
     */
    private fun startsNewParagraphAcrossPages(
        previous: PdfTextLine,
        line: PdfTextLine,
        bodySize: Float,
        pageSizes: List<PdfPageSize>,
        lineCounts: Map<Int, Int>
    ): Boolean {
        val previousText = previous.text.trim()
        val previousEnds = previousText.lastOrNull()?.let { it in SENTENCE_END } == true
        val columnWidth = pageWidth(line.pageIndex, pageSizes)
        val previousColumn = pageWidth(previous.pageIndex, pageSizes).takeIf { it > 0f } ?: columnWidth
        val shortPrevious = previousColumn > 0f && previous.width < previousColumn * 0.72f
        val noTerminalPunctuation = previousText.lastOrNull()?.let { it in SENTENCE_END } == false

        // A heading or contents entry never continues onto the next page.
        if (headingLevel(previous, bodySize, previousColumn) != null) return true
        if (PdfChapterDetector.headingTitle(previousText) != null) return true
        // A contents page, a part title, or the last page of a chapter: almost no text on it.
        if (isSparsePage(previous.pageIndex, lineCounts)) return true
        // A short line is only evidence of a break when it also stopped cleanly, or when it ran
        // on without terminal punctuation across a full page. `...and opened it slowly` is a
        // mid-sentence wrap and must keep joining; `Dear Sixth Hokage` is neither a finished
        // sentence nor ordinary wrapped prose, so it ends the block.
        if (shortPrevious && (previousEnds || noTerminalPunctuation)) return true
        // A fresh indent, or an opening line set higher up the page than the previous block,
        // reads as a new section even when the last line happened to fill its column.
        val indent = line.x - previous.x
        if (indent > bodySize * 0.8f) return true
        // Type size is compared with a tolerance that scales with the size itself, because the
        // extractor reports fractional sizes and a real block change is always visibly larger
        // than rounding noise. A solid page break alone is not enough to split a paragraph.
        val sizeJump = kotlin.math.abs(line.fontSize - previous.fontSize)
        if (sizeJump > maxOf(bodySize * 0.18f, minOf(line.fontSize, previous.fontSize) * 0.12f)) {
            return true
        }
        return false
    }

    /**
     * True when [pageIndex] carries so little text that it is a contents page, a part title, or
     * the tail of a chapter rather than a page of flowing prose.
     *
     * Line count is the load bearing signal. A contents page, a part title, or the closing page
     * of a chapter carries a handful of lines. A normal page of body prose runs to thirty or more,
     * wherever on the sheet its text happens to start or stop. Measuring the vertical span instead
     * looks appealing but misfires: a dense page of eighteen body lines ending a third of the way
     * down the sheet read as sparse, and its last paragraph was cut in two at the page break.
     */
    private fun isSparsePage(pageIndex: Int, lineCounts: Map<Int, Int>): Boolean {
        val count = lineCounts[pageIndex] ?: return false
        // One line is the last line of any ordinary page, so it proves nothing on its own.
        if (count <= 1) return false
        return count <= SPARSE_PAGE_LINES
    }

    /** Appends one line, rejoining a word the typesetter hyphenated across the break. */
    private fun appendLine(buffer: StringBuilder, raw: String) {
        val text = raw.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return
        if (buffer.isEmpty()) {
            buffer.append(text)
            return
        }
        val last = buffer[buffer.length - 1]
        val hyphenated = last == '-' || last == '\u00AD' || last == '‐' || last == '‑'
        if (hyphenated) {
            buffer.setLength(buffer.length - 1)
            // `inter-` + `national` loses the hyphen. `Anglo-` + `Saxon` keeps it, because the
            // second part is capitalised and the hyphen is part of the compound.
            val nextIsLower = text.firstOrNull()?.isLowerCase() == true
            if (!nextIsLower) buffer.append('-')
            buffer.append(text)
            return
        }
        buffer.append(' ').append(text)
    }

    // ---- typography -------------------------------------------------------------------

    /** The size most of the book is set in, weighted by how much text uses it. */
    private fun bodyFontSize(lines: List<PdfTextLine>): Float {
        val weight = HashMap<Int, Int>()
        lines.forEach { line ->
            val key = (line.fontSize * 2f).toInt()
            weight[key] = (weight[key] ?: 0) + line.text.length
        }
        val best = weight.maxByOrNull { it.value }?.key ?: return 12f
        return (best / 2f).coerceAtLeast(1f)
    }

    /**
     * The book's normal baseline distance.
     *
     * The most common value, not the median. Paragraph gaps are larger than the body leading, so a
     * page with many short paragraphs can pull a median upwards and make ordinary lines look like
     * paragraph breaks. Counting rounded distances and taking the winner is stable regardless of
     * how many paragraphs the page happens to contain.
     */
    private fun dominantLeading(lines: List<PdfTextLine>, bodySize: Float): Float {
        val counts = HashMap<Int, Int>()
        for (index in 1 until lines.size) {
            val previous = lines[index - 1]
            val line = lines[index]
            if (previous.pageIndex != line.pageIndex) continue
            if (kotlin.math.abs(previous.fontSize - line.fontSize) > bodySize * 0.18f) continue
            val delta = line.y - previous.y
            if (delta <= bodySize * 0.7f || delta >= bodySize * 4f) continue
            val key = (delta * 2f).toInt()
            counts[key] = (counts[key] ?: 0) + 1
        }
        val best = counts.maxWithOrNull(compareBy({ it.value }, { -it.key })) ?: return bodySize * 1.35f
        return best.key / 2f
    }

    /**
     * A heading is a short line set larger than the body, or a line that reads like a chapter
     * title regardless of size (many novels set `CHAPTER FOUR` at body size, all caps).
     *
     * @return the heading depth, or null when the line is ordinary text
     */
    private fun headingLevel(line: PdfTextLine, bodySize: Float, pageWidth: Float): Int? {
        val text = line.text.trim()
        if (text.length < 2 || text.length > 110) return null
        val ratio = line.fontSize / bodySize
        if (ratio >= 1.55f) return 0
        if (ratio >= 1.14f) return 1
        val titled = PdfChapterDetector.headingTitle(text) ?: return null
        // A sentence that merely starts with "Chapter 4" is prose, not a heading.
        if (text.length > 70) return null
        if (pageWidth > 0f && line.width > pageWidth * 0.92f) return null
        return if (titled.length < 60) 1 else null
    }

    private fun pageWidth(pageIndex: Int, pageSizes: List<PdfPageSize>): Float =
        pageSizes.getOrNull(pageIndex)?.width ?: 0f

    // ---- running headers, footers and page numbers ------------------------------------

    /**
     * Removes repeated margin text and bare page numbers.
     *
     * Frequency is what separates furniture from content: a real header repeats on most pages, so
     * a line that appears in the margin of at least half the pages (and on at least three pages)
     * is dropped. Digits are masked before counting so `12 · The Old House` and
     * `13 · The Old House` are recognised as the same furniture.
     */
    private fun dropRunningFurniture(lines: List<PdfTextLine>): List<PdfTextLine> {
        val byPage = lines.groupBy { it.pageIndex }
        val counts = HashMap<String, Int>()
        byPage.values.forEach { pageLines ->
            marginIndexes(pageLines.size).forEach { index ->
                val key = furnitureKey(pageLines[index].text)
                if (key.isNotEmpty()) counts[key] = (counts[key] ?: 0) + 1
            }
        }
        // A short document still repeats its header on every page. Requiring a long book before
        // any furniture is removed left the running head at the top of the first paragraph.
        val threshold = when {
            byPage.size >= 8 -> maxOf(3, (byPage.size * 0.5f).toInt())
            byPage.size >= 3 -> 2
            else -> Int.MAX_VALUE
        }
        val furniture = counts.filterValues { it >= threshold }.keys
        val dropped = HashSet<Int>()

        byPage.values.forEach { pageLines ->
            marginIndexes(pageLines.size).forEach { index ->
                val line = pageLines[index]
                if (furnitureKey(line.text) in furniture || PAGE_NUMBER.matches(line.text.trim())) {
                    dropped += line.order
                }
            }
        }
        if (dropped.isEmpty()) return lines
        return lines.filterNot { it.order in dropped }
    }

    /**
     * The lines that can be running furniture.
     *
     * A normal page reserves its first two and last two lines. A short page (a part title, a
     * chapter opener) still puts the header first and the page number last, so those two are
     * included; the middle line is never treated as furniture on a page that short.
     */
    private fun marginIndexes(size: Int): List<Int> = when {
        size <= 2 -> emptyList()
        size == 3 -> listOf(0, size - 1)
        else -> listOf(0, 1, size - 2, size - 1).distinct()
    }

    /** Case, spacing and digits folded away, leaving the shape of the line. */
    private fun furnitureKey(text: String): String {
        val folded = StringBuilder(text.length)
        text.lowercase().forEach { char ->
            when {
                char.isDigit() -> folded.append('#')
                char.isLetter() -> folded.append(char)
                else -> if (folded.isNotEmpty() && folded.last() != ' ') folded.append(' ')
            }
        }
        return folded.toString().trim().takeIf { it.any(Char::isLetter) || it.count { c -> c == '#' } > 0 }
            .orEmpty()
    }
}

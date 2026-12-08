package id.gerry.gbook

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Path
import android.graphics.PointF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File

/**
 * PDF import: text, structure and illustrations, in the same shape an EPUB produces.
 *
 * ## Why this replaced a plain text dump
 *
 * The previous importer asked PDFBox for one flat string per book and then ran the shared
 * paragraph splitter over it. A PDF has no paragraph markers, so every visual line arrived as its
 * own line, hyphenated words stayed split, running headers and page numbers became body text, and
 * the reader had to guess where a paragraph began. On a two-column or heavily typeset book the
 * result was unreadable.
 *
 * This parser keeps the coordinates. [LineCollector] records each line with its font size and
 * position, [PdfReflow] rebuilds paragraphs from those signals, and [ImageCollector] walks the
 * page content stream so an illustration can be anchored to the paragraph that follows it.
 *
 * The output is deliberately identical in shape to the EPUB path: one paragraph per line of the
 * stored text file, chapter boundaries expressed as paragraph indexes, and images anchored to a
 * paragraph. Everything downstream (sentence index, TTS, progress, chapters, share, backup) is
 * shared and cannot tell the two formats apart.
 */
internal object PdfBookParser {

    private const val TAG = "PdfBookParser"

    /** Longest edge kept for an extracted illustration. */
    /** Images above this pixel count are skipped rather than risk an OOM while decoding. */
    private const val MAX_IMAGE_PIXELS = 20_000_000L

    /** An illustration narrower or shorter than this is a rule, a bullet or a spacer. */
    /** An illustration narrower or shorter than this is a rule, a bullet or a spacer. */
    private const val MIN_IMAGE_EDGE = ImageFiles.MIN_EDGE

    /** Bound on extracted illustrations, so an image-heavy PDF cannot stall an import. */
    private const val MAX_IMAGES = 120

    /** XMP packets are small. Cap the read so a malformed metadata stream cannot eat memory. */
    private const val MAX_XMP_BYTES = 256 * 1024

    /** Author clues are looked for on the title and copyright pages only. */
    private const val AUTHOR_SCAN_PAGES = 3

    fun parse(
        context: Context,
        file: File,
        id: String,
        booksDir: File,
        filenameHint: String? = null
    ): ParsedText {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(context)

        var chapters: List<Chapter> = emptyList()
        var images: List<BookImage> = emptyList()
        var text = ""
        var title: String? = null
        var author: String? = null

        runCatching {
            PDDocument.load(file).use { document ->
                val pageCount = document.numberOfPages
                val pageSizes = (0 until pageCount).map { index ->
                    val box = document.getPage(index).cropBox
                    PdfPageSize(box.width, box.height)
                }

                // PDFs written by a word processor or a browser usually carry a title. It is far
                // better than the file name, which is often a download id.
                title = runCatching { document.documentInformation.title }
                    .getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

                val collector = LineCollector()
                collector.sortByPosition = true
                runCatching { collector.getText(document) }
                author = pickPdfAuthor(
                    documentAuthor = runCatching { document.documentInformation.author }.getOrNull(),
                    xmp = readXmp(document),
                    firstPages = firstPageText(collector.lines),
                    filename = filenameHint ?: file.name
                )
                val reflow = PdfReflow.reflow(collector.lines, pageSizes)

                val captured = if (pageCount > 0) collectImages(document) else emptyList()
                images = saveImages(captured, reflow, id, booksDir)
                chapters = buildChapters(document, reflow, pageCount)
                text = reflow.paragraphs.joinToString("\n\n")
            }
        }.onFailure { Log.w(TAG, "PDF parse failed", it) }

        return ParsedText(
            rawText = text,
            title = title,
            author = author,
            coverPath = renderCover(file, id, booksDir),
            chapters = chapters,
            images = images
        )
    }

    /**
     * Re-reads just the author of an existing PDF. Used by the store's one-time metadata upgrade,
     * which only touches books whose author is blank or a placeholder and never changes their
     * text, chapters, images or saved position.
     */
    fun extractAuthor(context: Context, file: File): String? {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(context)
        return runCatching {
            PDDocument.load(file).use { document ->
                val collector = LineCollector()
                collector.sortByPosition = true
                collector.startPage = 1
                collector.endPage = minOf(AUTHOR_SCAN_PAGES, document.numberOfPages).coerceAtLeast(1)
                runCatching { collector.getText(document) }
                pickPdfAuthor(
                    documentAuthor = runCatching { document.documentInformation.author }.getOrNull(),
                    xmp = readXmp(document),
                    firstPages = firstPageText(collector.lines),
                    filename = file.name
                )
            }
        }.getOrNull()
    }

    private fun readXmp(document: PDDocument): String? = runCatching {
        val metadata = document.documentCatalog?.metadata ?: return@runCatching null
        metadata.exportXMPMetadata().use { input ->
            val buffer = ByteArray(MAX_XMP_BYTES)
            var total = 0
            while (total < buffer.size) {
                val read = input.read(buffer, total, buffer.size - total)
                if (read <= 0) break
                total += read
            }
            if (total == 0) null else String(buffer, 0, total, Charsets.UTF_8)
        }
    }.getOrNull()

    private fun firstPageText(lines: List<PdfTextLine>): String = lines.asSequence()
        .filter { it.pageIndex < AUTHOR_SCAN_PAGES }
        .sortedWith(compareBy<PdfTextLine> { it.pageIndex }.thenBy { it.y }.thenBy { it.x })
        .joinToString("\n") { it.text }

    // ---- text -------------------------------------------------------------------------

    /**
     * Captures every line the stripper emits, with the typography needed to rebuild paragraphs.
     *
     * `writeString` is called once per finished line, so it is the only place where a line still
     * exists as a unit. Reading the font size and the direction-adjusted position from the
     * [TextPosition] list gives the reflow what it needs without a second pass over the page.
     */
    private class LineCollector : PDFTextStripper() {
        val lines = ArrayList<PdfTextLine>(4096)
        private var order = 0

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            if (text.isBlank() || textPositions.isEmpty()) return
            val clean = text.replace(CONTROL_CHARS, " ")
            if (clean.isBlank()) return
            val first = textPositions.first()
            val last = textPositions.last()
            val size = textPositions.maxOf { it.fontSizeInPt }
            lines += PdfTextLine(
                text = clean,
                pageIndex = (currentPageNo - 1).coerceAtLeast(0),
                fontSize = size,
                x = first.xDirAdj,
                y = first.yDirAdj,
                width = (last.xDirAdj + last.widthDirAdj - first.xDirAdj).coerceAtLeast(0f),
                height = first.heightDir.coerceAtLeast(1f),
                order = order++
            )
        }
    }

    private val CONTROL_CHARS = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")

    // ---- chapters ---------------------------------------------------------------------

    /**
     * Authored bookmarks first, then headings found by the reflow, then heading-shaped paragraphs.
     *
     * The three paths all end in the same [Chapter] shape, so [ChapterCatalog] can deduplicate and
     * normalise them without knowing where they came from.
     */
    private fun buildChapters(document: PDDocument, reflow: PdfReflowResult, pageCount: Int): List<Chapter> {
        val paragraphCount = reflow.paragraphs.size
        if (paragraphCount == 0) return emptyList()
        val pageToParagraph = pageToParagraph(reflow.starts, pageCount)

        val fromOutline = outlineCandidates(document, pageToParagraph)
        val candidates = when {
            fromOutline.size >= 2 -> fromOutline
            reflow.headings.size >= 2 -> reflow.headings.map {
                PdfChapterCandidate(it.title, it.paragraphIndex, it.level)
            }
            else -> PdfChapterDetector.detect(reflow.paragraphs)
        }
        if (candidates.isEmpty()) return emptyList()

        val sorted = candidates
            .filter { it.paragraphStart in 0 until paragraphCount }
            .sortedBy { it.paragraphStart }
            .distinctBy { it.paragraphStart }
        return sorted.mapIndexed { index, candidate ->
            val next = sorted.drop(index + 1)
                .firstOrNull { it.paragraphStart > candidate.paragraphStart }
                ?.paragraphStart
                ?: paragraphCount
            Chapter(
                title = candidate.title,
                startParagraph = candidate.paragraphStart,
                endParagraph = (next - 1).coerceAtLeast(candidate.paragraphStart),
                depth = candidate.depth,
                navigationId = "pdf:$index"
            )
        }
    }

    /** First paragraph that begins on or after each page. */
    private fun pageToParagraph(starts: List<PdfParagraphStart>, pageCount: Int): IntArray {
        val result = IntArray(pageCount) { -1 }
        var paragraph = 0
        for (page in 0 until pageCount) {
            while (paragraph < starts.size && starts[paragraph].pageIndex < page) paragraph++
            result[page] = if (paragraph < starts.size) paragraph else -1
        }
        return result
    }

    private fun outlineCandidates(document: PDDocument, pageToParagraph: IntArray): List<PdfChapterCandidate> {
        val result = mutableListOf<PdfChapterCandidate>()

        fun walk(node: PDOutlineNode, depth: Int) {
            var item: PDOutlineItem? = runCatching { node.firstChild }.getOrNull()
            var guard = 0
            while (item != null && guard++ < 1000) {
                val current: PDOutlineItem = item
                val title = ChapterTitles.normalize(
                    runCatching { current.title }.getOrNull().orEmpty(),
                    result.size
                )
                val pageIndex = runCatching {
                    (current.destination as? PDPageDestination)?.findPageNumber()
                }.getOrNull() ?: -1
                val paragraph = pageToParagraph.getOrNull(pageIndex) ?: -1
                if (paragraph >= 0) {
                    result += PdfChapterCandidate(title, paragraph, depth)
                }
                if (current.hasChildren()) walk(current, depth + 1)
                item = runCatching { current.nextSibling }.getOrNull()
            }
        }

        runCatching { document.documentCatalog.documentOutline?.let { walk(it, 0) } }
        return result
    }

    // ---- illustrations ----------------------------------------------------------------

    private data class CapturedImage(
        val pageIndex: Int,
        val y: Float,
        val width: Float,
        val height: Float,
        val image: PDImageXObject
    )

    /**
     * Walks each page's content stream and records every image with its placement.
     *
     * The graphics state is the only honest source of position: an image is drawn through the
     * current transformation matrix, whose translation and scale give its rectangle on the page.
     * [PDFGraphicsStreamEngine] is the engine that actually maintains that state (a plain
     * [PDFStreamEngine] rejects the graphics operators), and it hands each drawn image to
     * [PDFGraphicsStreamEngine.drawImage] at the moment the matrix is still current.
     */
    private fun collectImages(document: PDDocument): List<CapturedImage> {
        val result = ArrayList<CapturedImage>(32)
        val seen = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<PDImageXObject, Boolean>()
        )

        for (index in 0 until document.numberOfPages) {
            if (result.size >= MAX_IMAGES) break
            val page = runCatching { document.getPage(index) }.getOrNull() ?: continue
            val pageHeight = page.cropBox.height
            val scanner = object : PDFGraphicsStreamEngine(page) {
                override fun drawImage(pdImage: PDImage) {
                    if (pdImage !is PDImageXObject || result.size >= MAX_IMAGES) return
                    if (!seen.add(pdImage)) return
                    val matrix = graphicsState.currentTransformationMatrix
                    val height = kotlin.math.abs(matrix.scalingFactorY)
                    val width = kotlin.math.abs(matrix.scalingFactorX)
                    // PDF space has its origin at the bottom left; the reflow works top-down, so
                    // convert before storing.
                    val top = pageHeight - matrix.translateY - height
                    if (width >= 8f && height >= 8f) {
                        result += CapturedImage(index, top, width, height, pdImage)
                    }
                }

                override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) = Unit
                override fun clip(fillType: Path.FillType) = Unit
                override fun moveTo(x: Float, y: Float) = Unit
                override fun lineTo(x: Float, y: Float) = Unit
                override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) = Unit
                override fun getCurrentPoint(): PointF = PointF(0f, 0f)
                override fun closePath() = Unit
                override fun endPath() = Unit
                override fun strokePath() = Unit
                override fun fillPath(fillType: Path.FillType) = Unit
                override fun fillAndStrokePath(fillType: Path.FillType) = Unit
                override fun shadingFill(shadingName: COSName) = Unit
            }
            runCatching { scanner.processPage(page) }
        }
        return result
    }

    /** Decodes, downsamples and saves each captured illustration, anchored to its paragraph. */
    private fun saveImages(
        captured: List<CapturedImage>,
        reflow: PdfReflowResult,
        id: String,
        booksDir: File
    ): List<BookImage> {
        if (captured.isEmpty() || reflow.paragraphs.isEmpty()) return emptyList()
        val result = ArrayList<BookImage>(captured.size)
        var index = 0
        captured.forEach { item ->
            val anchor = anchorFor(item, reflow.starts)
            val saved = runCatching { saveImage(item.image, id, index, booksDir) }.getOrNull() ?: return@forEach
            index++
            result += BookImage(
                path = saved.path,
                paragraphIndex = anchor.first,
                placement = anchor.second,
                width = saved.width,
                height = saved.height
            )
        }
        return result
    }

    /**
     * The paragraph an image belongs to: the first one that starts at or below the image on the
     * same page, otherwise the first on a later page, otherwise the last paragraph of the book.
     */
    private fun anchorFor(image: CapturedImage, starts: List<PdfParagraphStart>): Pair<Int, ImagePlacement> {
        val next = starts.indexOfFirst { start ->
            start.pageIndex > image.pageIndex ||
                (start.pageIndex == image.pageIndex && start.y >= image.y - 4f)
        }
        if (next >= 0) return next to ImagePlacement.Before
        return (starts.lastIndex.coerceAtLeast(0)) to ImagePlacement.After
    }

    private fun saveImage(image: PDImageXObject, id: String, index: Int, booksDir: File): SavedImageFile? {
        val pixels = image.width.toLong() * image.height.toLong()
        if (pixels <= 0L || pixels > MAX_IMAGE_PIXELS) return null
        if (image.width < MIN_IMAGE_EDGE || image.height < MIN_IMAGE_EDGE) return null
        val bitmap = runCatching { image.getImage() }.getOrNull() ?: return null
        return try {
            val scaled = ImageFiles.downscale(bitmap)
            val saved = ImageFiles.write(scaled, File(booksDir, "$id-img-$index"))
            if (scaled !== bitmap) scaled.recycle()
            saved
        } finally {
            bitmap.recycle()
        }
    }

    // ---- cover ------------------------------------------------------------------------

    /** Renders page one with the platform renderer, which is far cheaper than a PDFBox raster. */
    private fun renderCover(file: File, id: String, booksDir: File): String? = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount <= 0) return@use null
                renderer.openPage(0).use { page ->
                    val width = 720
                    val height = (width.toFloat() / page.width * page.height).toInt().coerceAtLeast(960)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val out = File(booksDir, "$id-cover.jpg")
                    out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                    bitmap.recycle()
                    out.absolutePath
                }
            }
        }
    }.getOrNull()

}

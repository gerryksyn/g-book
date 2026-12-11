package id.gerry.gbook

/**
 * Extracts one EPUB content document twice over the same characters.
 *
 * The image splitter still owns the paragraph list, and the annotated walk still owns the plain
 * text. Keeping only the paragraphs the splitter kept means the joined text is exactly the text
 * the importer writes to disk, so styles and spans land on the right paragraph without ever
 * changing a TTS offset.
 */

internal data class EpubDocumentSemantics(
    val document: EpubDocumentText,
    val refs: List<EpubImageRef>,
    val annotation: AnnotatedText
)

internal fun extractEpubDocument(sourceHtml: String): EpubDocumentSemantics {
    val marked = EpubImages.mark(sourceHtml)
    val annotated = EpubText.annotated(marked.html).normalized()
    val document = EpubImages.split(annotated.text)
    val kept = rangesOfParagraphs(annotated.text, document.paragraphs)
    return EpubDocumentSemantics(document, marked.refs, annotated.keeping(kept))
}

/**
 * Locates each kept paragraph inside the document text, in order.
 *
 * A paragraph is matched from the cursor left by the previous one, so two identical lines in one
 * book still map to their own positions instead of both pointing at the first occurrence.
 */
internal fun rangesOfParagraphs(text: String, paragraphs: List<String>): List<IntRange> {
    val ranges = ArrayList<IntRange>(paragraphs.size)
    var cursor = 0
    paragraphs.forEach { paragraph ->
        val at = text.indexOf(paragraph, cursor)
        if (at < 0) return@forEach
        val end = at + paragraph.length
        ranges += at until end
        cursor = end
    }
    return ranges
}

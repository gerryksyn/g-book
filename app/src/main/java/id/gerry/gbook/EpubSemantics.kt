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
    // The walk already returns normalised text, with anchors in that same coordinate space.
    val walked = EpubText.annotatedWithAnchors(marked.html)
    val annotated = walked.text
    val document = EpubImages.split(annotated.text, annotated.captionTexts(), walked.anchors)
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

/**
 * Aligns a stored book with the text the current EPUB extractor would produce.
 *
 * The v1.2.8 pass can add scene-break paragraphs and remove footnote asides, so a saved index can
 * move forwards or backwards. Old paragraphs are matched by their exact text from a moving cursor,
 * which keeps two identical lines in one book distinct. Every old index is then mapped to the
 * matching new paragraph, or to the next surviving one when its text was removed. The caller uses
 * the returned map for reading position, chapter bounds and image anchors, so none of them drift.
 */
internal object EpubLayoutMigration {
    fun rewrite(oldText: String, fresh: AnnotatedText): RemappedText {
        val old = splitParagraphs(oldText)
        val newText = EpubText.stripObjectReplacement(fresh.text).trim()
        if (newText.isEmpty() || newText == oldText) return RemappedText.unchanged(oldText, old.size)

        val newParagraphs = splitParagraphs(newText)
        if (newParagraphs.isEmpty()) return RemappedText.unchanged(oldText, old.size)

        val targets = IntArray(old.size) { -1 }
        var cursor = 0
        var lastMatch = -1
        old.forEachIndexed { index, paragraph ->
            // The caption pass merges a figure number into its caption, so two old paragraphs can
            // now be one. If the old words survive inside the paragraph just matched, both saved
            // positions belong to that same new paragraph instead of drifting to the next one.
            if (lastMatch >= 0 && newParagraphs[lastMatch].contains(paragraph)) {
                targets[index] = lastMatch
                return@forEachIndexed
            }
            var at = cursor
            while (at < newParagraphs.size && newParagraphs[at] != paragraph) at++
            if (at == newParagraphs.size) {
                at = (cursor until newParagraphs.size).firstOrNull {
                    newParagraphs[it].contains(paragraph)
                } ?: newParagraphs.size
            }
            // An unmatched old paragraph must not consume its successor: the removed footnote
            // still has to leave the next prose paragraph available for the following match.
            if (at < newParagraphs.size) {
                targets[index] = at
                cursor = at + 1
                lastMatch = at
            }
        }
        if (targets.all { it < 0 }) return RemappedText.unchanged(oldText, old.size)

        // A dropped paragraph points at the next surviving one. Anything before the first match
        // points at that first match, which is the paragraph the reader was already looking at.
        var next = targets.first { it >= 0 }
        for (index in targets.indices) {
            if (targets[index] >= 0) next = targets[index] else targets[index] = next
        }
        val last = newParagraphs.size - 1
        return RemappedText.mapped(newText, old.size, newParagraphs.size) { targets[it].coerceIn(0, last) }
    }
}

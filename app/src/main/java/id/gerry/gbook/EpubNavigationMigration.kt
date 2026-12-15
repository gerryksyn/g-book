package id.gerry.gbook

/**
 * Reindexes a book's authored navigation onto the paragraph space already stored on disk.
 *
 * This is the pure core of the `epub_navigation_version` library pass. It only changes the
 * chapter catalogue, the cached character weights and a stale chapter id. Reading position,
 * sentence, scroll offset, bookmarks, rating, review, category and finished status are carried
 * across unchanged, or remapped through the same text map when an earlier pass ever rewrote the
 * text. Keeping it pure makes the upgrade path testable with synthetic saved books on the JVM.
 */
internal object EpubNavigationMigration {

    fun reindex(
        book: Book,
        freshChapters: List<Chapter>,
        freshText: AnnotatedText,
        oldText: String
    ): Book {
        if (freshChapters.isEmpty()) return book
        val storedCount = splitParagraphs(oldText).size.coerceAtLeast(1)
        val rewrite = EpubLayoutMigration.rewrite(oldText, freshText)

        val chapters: List<Chapter>
        val position: Int
        val sentence: Int
        if (!rewrite.changed) {
            chapters = freshChapters.map { chapter ->
                chapter.copy(
                    startParagraph = chapter.startParagraph.coerceIn(0, storedCount - 1),
                    endParagraph = chapter.endParagraph.coerceIn(
                        chapter.startParagraph.coerceIn(0, storedCount - 1),
                        storedCount - 1
                    )
                )
            }
            position = book.currentParagraph.coerceIn(0, storedCount - 1)
            sentence = book.currentSentence
        } else {
            val freshCount = splitParagraphs(rewrite.text).size.coerceAtLeast(1)
            // Fresh targets are in the new text's index space. Map them back onto the paragraphs
            // that are actually stored, taking the earliest old paragraph for each survivor.
            val inverse = IntArray(freshCount) { -1 }
            for (old in 0 until rewrite.paragraphs) {
                val target = rewrite.index(old)
                if (target in inverse.indices && inverse[target] < 0) inverse[target] = old
            }
            chapters = freshChapters.map { chapter ->
                val start = inverse.getOrElse(chapter.startParagraph) { storedCount - 1 }
                    .coerceIn(0, storedCount - 1)
                val end = inverse.getOrElse(chapter.endParagraph) { storedCount - 1 }
                    .coerceIn(start, storedCount - 1)
                chapter.copy(startParagraph = start, endParagraph = end)
            }
            position = rewrite.index(book.currentParagraph.coerceAtLeast(0))
                .coerceIn(0, storedCount - 1)
            // A sentence index addresses the old text. Starting the new paragraph again is safer
            // than speaking a different sentence at the same number.
            sentence = -1
        }

        if (chapters == book.chapters && book.charWeights.isNotBlank() &&
            position == book.currentParagraph && sentence == book.currentSentence
        ) {
            return book
        }

        // An explicit section id is kept only when the reindexed catalogue still has it.
        val chapterId = book.currentChapterId?.takeIf { id -> chapters.any { it.navigationId == id } }
            ?: chapters.lastOrNull { it.startParagraph <= position }?.navigationId?.ifBlank { null }

        return book.copy(
            chapters = chapters,
            paragraphCount = storedCount,
            charWeights = ReadingWeights.encode(ReadingWeights.fromText(oldText)),
            currentParagraph = position,
            currentSentence = sentence,
            currentChapterId = chapterId
        )
    }
}

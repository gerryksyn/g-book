package id.gerry.gbook

/**
 * One source of truth for library and stats counts.
 *
 * The Library tabs, Book Details, the Stats screen, the share cards and the backup round-trip all
 * used to derive their own counts and percentages. That was how the same library could show three
 * books in a tab, two in Stats and a different completion status in a share card. Every count
 * shown to the reader now comes from this file, and every percentage comes from [readingProgress].
 */
internal data class LibraryStats(
    val total: Int,
    val reading: Int,
    val toRead: Int,
    val finished: Int,
    val inProgress: Int,
    val listeningMs: Long,
    val sessions: Int
) {
    /** Count for one library tab, from the same numbers Stats shows. */
    fun count(category: BookCategory): Int = when (category) {
        BookCategory.CurrentlyReading -> reading
        BookCategory.WantToRead -> toRead
        BookCategory.Finished -> finished
    }
}

/**
 * Counts for [books].
 *
 * "Finished" and "in progress" deliberately use the library categories rather than a second
 * interpretation of the finished flag. A book that reached its last paragraph is marked finished
 * when the reader exits, and a book moved to Finished is always flagged, so the two stay in step.
 * An in-progress book is one in the Reading tab that has actually moved off the first paragraph.
 */
internal fun libraryStats(books: List<Book>, sessions: Int = 0): LibraryStats {
    val reading = books.count { it.category == BookCategory.CurrentlyReading }
    return LibraryStats(
        total = books.size,
        reading = reading,
        toRead = books.count { it.category == BookCategory.WantToRead },
        finished = books.count { it.category == BookCategory.Finished },
        inProgress = books.count {
            it.category == BookCategory.CurrentlyReading && it.currentParagraph > 0 && !bookIsComplete(it)
        },
        listeningMs = books.sumOf { it.listeningMs.coerceAtLeast(0L) },
        sessions = sessions.coerceAtLeast(0)
    )
}

/** Tab label with a count that agrees with the Stats screen. */
internal fun libraryTabLabel(category: BookCategory, stats: LibraryStats): String =
    "${category.label} · ${stats.count(category)}"

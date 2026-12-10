package id.gerry.gbook

import org.junit.Assert.assertEquals
import id.gerry.gbook.ui.share.StoryCopy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cross-screen consistency for counts and percentages.
 *
 * The Library tabs, Book Details, Stats, the share cards and the backup round-trip all used to
 * derive their own answers. A book at the end of the text could read 99% on a tile and 100% on a
 * share card, and Stats could disagree with the tabs about how many books were finished. Every one
 * of those surfaces now calls [readingProgress] or [libraryStats], and these tests pin that.
 */
class LibraryStatsTest {

    private fun book(
        id: String = "b1",
        paragraph: Int = 0,
        count: Int = 80,
        category: BookCategory = BookCategory.CurrentlyReading,
        finished: Boolean = false,
        listeningMs: Long = 0L
    ) = Book(
        id = id,
        title = "Book $id",
        author = "Author",
        format = "EPUB",
        textPath = "/books/$id.txt",
        coverPath = null,
        currentParagraph = paragraph,
        paragraphCount = count,
        finished = finished,
        listeningMs = listeningMs,
        category = category
    )

    @Test
    fun tabCountsAreTheSameNumbersStatsShows() {
        val books = listOf(
            book("a"),
            book("b", paragraph = 20),
            book("c", category = BookCategory.WantToRead),
            book("d", category = BookCategory.Finished, finished = true)
        )
        val stats = libraryStats(books, sessions = 3)

        assertEquals(4, stats.total)
        assertEquals(2, stats.reading)
        assertEquals(1, stats.toRead)
        assertEquals(1, stats.finished)
        assertEquals("Reading · 2", libraryTabLabel(BookCategory.CurrentlyReading, stats))
        assertEquals("To Read · 1", libraryTabLabel(BookCategory.WantToRead, stats))
        assertEquals("Finished · 1", libraryTabLabel(BookCategory.Finished, stats))
        assertEquals("Reading · 2", bookCategoryLabelForTab(BookCategory.CurrentlyReading, books))
        assertEquals("Finished · 1", bookCategoryLabelForTab(BookCategory.Finished, books))
        assertEquals(1, stats.inProgress)
        assertEquals(3, stats.sessions)
    }

    /** Mirrors the old tab-label expression, to prove the shared helper did not change counts. */
    private fun bookCategoryLabelForTab(category: BookCategory, books: List<Book>): String =
        "${category.label} · ${books.count { it.category == category }}"

    @Test
    fun listeningTotalsComeFromTheBooksNotASecondCounter() {
        val books = listOf(book("a", listeningMs = 1_000L), book("b", listeningMs = 2_500L))
        val stats = libraryStats(books, sessions = 7)

        assertEquals(3_500L, stats.listeningMs)
        assertEquals(7, stats.sessions)
        assertEquals(0, libraryStats(emptyList()).total)
    }

    @Test
    fun everySurfaceReportsTheSamePercentage() {
        for (paragraph in listOf(0, 9, 30, 61, 79)) {
            val sample = book(paragraph = paragraph)
            val progress = readingProgress(sample)

            // Library tile, Book Details, Stats, reader, share preview and Canvas exporter.
            assertEquals(progress.percent, sample.progressPercent)
            assertEquals(progress.fraction, sample.progress, 0.00001f)
            assertEquals(progress.percent, progressStatusLabel(sample).removeSuffix("% complete").toIntOrNull()
                ?: if (bookIsComplete(sample)) 100 else -1)
            assertEquals(progress.percent, readingProgress(sample, paragraph, 80, sample.finished).percent)
        }
    }

    @Test
    fun reachingTheEndReportsOneHundredEverywhere() {
        val sample = book(paragraph = 79)
        val progress = readingProgress(sample)

        assertTrue(progress.atEnd)
        assertEquals(100, progress.percent)
        assertEquals(1f, progress.fraction, 0.00001f)
        assertEquals(100, sample.progressPercent)
        assertEquals("Finished", progressStatusLabel(sample))
        assertTrue(bookIsComplete(sample))
        assertTrue(bookIsComplete(sample, progress))
    }

    @Test
    fun aBookMovedToFinishedReportsCompleteWithoutAFlag() {
        val sample = book(paragraph = 12, category = BookCategory.Finished)
        val progress = readingProgress(sample)

        assertEquals(100, progress.percent)
        assertEquals(100, sample.progressPercent)
        assertTrue(bookIsComplete(sample))
        assertTrue(bookIsComplete(sample, progress))
        assertEquals("Finished reading", StoryCopy.Completion)
    }

    @Test
    fun aSingleParagraphLegacyBookIsNotDeclaredFinishedJustByOpeningIt() {
        val sample = book(paragraph = 0, count = 1)

        assertFalse(readingProgress(sample).atEnd)
        assertFalse(bookIsComplete(sample))
        assertEquals("0% complete", progressStatusLabel(sample))
    }

    @Test
    fun backupRoundTripKeepsCountsAndPercentagesIdentical() {
        val books = listOf(
            book("a", paragraph = 40, listeningMs = 900L),
            book("b", category = BookCategory.Finished, finished = true),
            book("c", category = BookCategory.WantToRead)
        )
        val output = java.io.ByteArrayOutputStream()
        writeBackup(output, BackupManifest(books = books, sessions = 2), { null })
        val manifest = readBackup(java.io.ByteArrayInputStream(output.toByteArray()), { _, _ -> })

        assertEquals(books.map { it.progressPercent }, manifest.books.map { it.progressPercent })
        assertEquals(libraryStats(books, 2), libraryStats(manifest.books, manifest.sessions))
    }
}

package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the one thing four separate surfaces depend on: the reader's top bar, the Stats page, the
 * Share-to-Social progress card, the Share-Quote card and the Backup/Restore CSV must all report
 * the same chapter number, chapter total and percentage for the same reading position.
 *
 * They all funnel through [readingProgress], so these tests pin the invariants that make that
 * funnel trustworthy rather than re-testing each screen.
 */
class ChapterProgressSyncTest {

    // Front matter is present on purpose: chapterProgress() drops it, so any surface that built
    // its own chapter list from book.chapters would disagree by exactly two chapters here.
    private val chapters = listOf(
        Chapter("Cover", 0, 0, depth = 0, navigationId = "cover"),
        Chapter("Title Page", 1, 1, depth = 0, navigationId = "title"),
        Chapter("One", 2, 21, depth = 0, navigationId = "ch1"),
        Chapter("Two", 22, 41, depth = 0, navigationId = "ch2"),
        Chapter("Three", 42, 61, depth = 0, navigationId = "ch3"),
        Chapter("Four", 62, 79, depth = 0, navigationId = "ch4")
    )

    /** Full-archive manifest round-trip, with no file entries needed for these book fixtures. */
    private fun roundTrip(books: List<Book>): List<Book> {
        val output = java.io.ByteArrayOutputStream()
        writeBackup(
            output = output,
            manifest = BackupManifest(books = books),
            openSource = { null }
        )
        val manifest = readBackup(
            input = java.io.ByteArrayInputStream(output.toByteArray()),
            onFile = { _, _ -> error("These fixtures have no file entries") }
        )
        return manifest.books
    }

    private fun book(
        currentParagraph: Int = 0,
        paragraphCount: Int = 80,
        currentChapterId: String? = null,
        finished: Boolean = false,
        category: BookCategory = BookCategory.CurrentlyReading
    ) = Book(
        id = "book",
        title = "Book",
        author = "Author",
        format = "EPUB",
        textPath = "unused",
        coverPath = null,
        currentParagraph = currentParagraph,
        paragraphCount = paragraphCount,
        chapters = chapters,
        currentChapterId = currentChapterId,
        finished = finished,
        category = category
    )

    @Test
    fun frontMatterIsNotCountedAsAChapter() {
        val map = chapterProgress(book(), 80)
        assertEquals(listOf("One", "Two", "Three", "Four"), map.labels)
        assertEquals(4, map.count)
    }

    @Test
    fun readableIntroductionCountsOnEveryChapterSurface() {
        // Cover is technical and stays out. Introduction is authored reading and must appear in
        // the picker, progress, notification, share cards and backup restore alike.
        val withIntro = listOf(
            Chapter("Cover", 0, 0, navigationId = "cover"),
            Chapter("Introduction", 1, 9, navigationId = "intro"),
            Chapter("One", 10, 19, navigationId = "ch1")
        )
        val sample = book(currentParagraph = 12, paragraphCount = 20).copy(chapters = withIntro)

        val map = chapterProgress(sample, 20)
        assertEquals(listOf("Introduction", "One"), map.labels)

        val progress = readingProgress(sample)
        assertEquals(2, progress.chapterCount)
        assertEquals(2, progress.chapterNumber)
        assertEquals("One", progress.chapterTitle)
        assertEquals(
            "One",
            id.gerry.gbook.ui.reader.compactChapterLabel(progress.chapterTitle, progress.chapterNumber)
        )

        val restored = roundTrip(listOf(sample)).single()
        // The archive preserves the stored id exactly. A book that never stored one still
        // resolves the same chapter from its paragraph on every surface.
        assertEquals(
            "ch1",
            chapterProgress(restored).navigationId(readingProgress(restored).chapterIndex)
        )
        assertEquals(2, readingProgress(restored).chapterCount)
        assertEquals("One", readingProgress(restored).chapterTitle)
    }

    /**
     * The core sync guarantee. The reader reports live scroll state (paragraph + live paragraph
     * count) while Stats, the progress card and the backup export read the persisted snapshot.
     * Both spellings must produce identical numbers, or the reader and the stats page drift apart.
     */
    @Test
    fun livePositionAndPersistedSnapshotAgreeForEveryParagraph() {
        val live = book(paragraphCount = 80)
        for (paragraph in 0 until 80) {
            val fromLiveValues = readingProgress(
                book = live,
                currentParagraph = paragraph,
                paragraphCount = 80
            )
            val fromSnapshot = readingProgress(
                live.copy(currentParagraph = paragraph, paragraphCount = 80)
            )
            assertEquals(
                "chapter index diverged at paragraph $paragraph",
                fromSnapshot.chapterIndex,
                fromLiveValues.chapterIndex
            )
            assertEquals(fromSnapshot.chapterNumber, fromLiveValues.chapterNumber)
            assertEquals(fromSnapshot.chapterCount, fromLiveValues.chapterCount)
            assertEquals(fromSnapshot.chapterTitle, fromLiveValues.chapterTitle)
            assertEquals(fromSnapshot.percent, fromLiveValues.percent)
        }
    }

    /**
     * The reader now writes `currentChapterId` on every progress save, derived from the same
     * chapter map. When that id points at the chapter the paragraph actually sits in,
     * readingProgress() must resolve to it rather than silently picking a neighbour.
     */
    @Test
    fun storedChapterIdResolvesToTheChapterContainingTheParagraph() {
        val map = chapterProgress(book(), 80)
        for (index in 0 until map.count) {
            val start = map.start(index)
            val stored = book(currentParagraph = start, currentChapterId = map.navigationId(index))
            val progress = readingProgress(stored)
            assertEquals(
                "chapter ${map.title(index)} did not resolve from its stored id",
                index,
                progress.chapterIndex
            )
            assertEquals(map.title(index), progress.chapterTitle)
        }
    }

    /**
     * A stale id — the old bug, where a chapter jump wrote the id but scrolling never updated it —
     * must not win over the paragraph's real position. Otherwise every surface would report
     * whatever chapter was last jumped to, forever.
     */
    @Test
    fun staleChapterIdNeverOverridesTheActualPosition() {
        // Id points at chapter "Four", but the paragraph sits inside chapter "One".
        val stale = book(currentParagraph = 6, currentChapterId = "ch4")
        val progress = readingProgress(stale)
        assertEquals(0, progress.chapterIndex)
        assertEquals("One", progress.chapterTitle)
    }

    @Test
    fun percentageIsMonotonicAcrossTheWholeBook() {
        var previous = -1
        for (paragraph in 0 until 80) {
            val percent = readingProgress(book(), currentParagraph = paragraph, paragraphCount = 80).percent
            assertTrue("percent went backwards at paragraph $paragraph", percent >= previous)
            previous = percent
        }
        assertEquals(100, readingProgress(book(finished = true)).percent)
    }

    /**
     * Library tiles read Book.progressPercent; Stats and both share cards call readingProgress()
     * directly. They must be the same number for the same snapshot, not two parallel formulas.
     */
    @Test
    fun libraryStatsAndShareSurfacesReportTheSamePercent() {
        for (paragraph in listOf(0, 9, 30, 61, 79)) {
            val sample = book(currentParagraph = paragraph, paragraphCount = 80)
            val progress = readingProgress(sample)
            assertEquals(progress.percent, sample.progressPercent)
            assertEquals(progress.fraction, sample.progress, 0.00001f)
            assertEquals(
                "live quote/reader values diverged at paragraph $paragraph",
                progress.percent,
                readingProgress(
                    book = sample,
                    currentParagraph = paragraph,
                    paragraphCount = 80,
                    finished = sample.finished
                ).percent
            )
        }
    }

    /**
     * A book imported straight into Finished often has no finished flag. Every surface must still
     * show 100%, including Stats and the library tile — not just the share card.
     */
    @Test
    fun finishedCategoryReportsCompleteOnEverySurface() {
        val sample = book(
            currentParagraph = 12,
            category = BookCategory.Finished,
            finished = false
        )
        val progress = readingProgress(sample)

        assertEquals(100, progress.percent)
        assertEquals(1f, progress.fraction, 0.00001f)
        assertEquals(100, sample.progressPercent)
        assertEquals(1f, sample.progress, 0.00001f)
        assertEquals(true, bookIsComplete(sample, progress))
    }

    /**
     * A book whose paragraph count was never recorded (older imports default it to 1) must not
     * report a bogus chapter total to Stats and the share cards.
     */
    @Test
    fun missingParagraphCountStillReportsTheRealChapterTotal() {
        val legacy = book(paragraphCount = 1)
        val progress = readingProgress(legacy)
        assertEquals(4, progress.chapterCount)
        assertEquals("One", progress.chapterTitle)
    }

    /**
     * Backup writes the chapter from the same map, so restoring must land on the same chapter the
     * reader was showing — including when the saved row carries a hierarchy id.
     */
    /**
     * A repaired title must be the one every surface sees: header, Stats, share cards and the
     * media notification (which shortens it with compactChapterLabel). None of them may fall
     * back to the raw "chapter_04" id.
     */
    @Test
    fun repairedTitleReachesEveryProgressSurface() {
        val repaired = listOf(
            Chapter("Chapter 1", 0, 9, navigationId = "ch1"),
            Chapter("Chapter 2", 10, 19, navigationId = "ch2"),
            Chapter("Chapter 3", 20, 24, navigationId = "ch3"),
            Chapter(ChapterTitles.normalize("chapter_04", 3), 25, 39, navigationId = "ch4")
        )
        val sample = book(currentParagraph = 25, paragraphCount = 40).copy(chapters = repaired)
        val progress = readingProgress(sample)

        assertEquals("Chapter 4", progress.chapterTitle)
        assertEquals(4, progress.chapterNumber)
        assertEquals(
            "Chapter 4",
            id.gerry.gbook.ui.reader.compactChapterLabel(progress.chapterTitle, progress.chapterNumber)
        )
        assertEquals("ch4", chapterProgress(sample).navigationId(3))
    }

    @Test
    fun backupRoundTripPreservesTheChapterTheReaderWasShowing() {
        val original = book(currentParagraph = 30, currentChapterId = "ch2")
        val before = readingProgress(original)

        val restored = roundTrip(listOf(original)).single()
        val after = readingProgress(restored)

        assertEquals(before.chapterIndex, after.chapterIndex)
        assertEquals(before.chapterNumber, after.chapterNumber)
        assertEquals(before.chapterCount, after.chapterCount)
        assertEquals(before.chapterTitle, after.chapterTitle)
        assertEquals(before.percent, after.percent)
    }

    /**
     * A multi-part book restarts chapter numbering inside each part. Every surface has to agree
     * that Part Two's "Chapter Two" is a different chapter from Part One's, not a duplicate of it.
     */
    @Test
    fun multiPartBookKeepsEveryChapterOnEverySurface() {
        val multipart = listOf(
            Chapter("Part One", 0, 0, depth = 0, navigationId = "p1"),
            Chapter("Chapter One", 1, 9, depth = 1, navigationId = "p1c1"),
            Chapter("Chapter Two", 10, 19, depth = 1, navigationId = "p1c2"),
            Chapter("Part Two", 20, 20, depth = 0, navigationId = "p2"),
            Chapter("Chapter One", 21, 29, depth = 1, navigationId = "p2c1"),
            Chapter("Chapter Two", 30, 39, depth = 1, navigationId = "p2c2")
        )
        val sample = book(currentParagraph = 33, paragraphCount = 40).copy(chapters = multipart)

        val map = chapterProgress(sample, 40)
        assertEquals(6, map.count)
        assertEquals(listOf("p1", "p1c1", "p1c2", "p2", "p2c1", "p2c2"), map.navigationIds)

        val progress = readingProgress(sample)
        assertEquals(5, progress.chapterIndex)
        assertEquals("Chapter Two", progress.chapterTitle)
        assertEquals(6, progress.chapterCount)
        // The media notification reads the same authored title, it never falls back to another
        // chapter or to a bare index.
        assertEquals(
            "Chapter Two",
            id.gerry.gbook.ui.reader.compactChapterLabel(progress.chapterTitle, progress.chapterNumber)
        )
        assertEquals(progress.percent, sample.progressPercent)

        val restored = roundTrip(listOf(sample)).single()
        assertEquals(
            "p2c2",
            chapterProgress(restored).navigationId(readingProgress(restored).chapterIndex)
        )
        assertEquals(33, restored.currentParagraph)
        assertEquals("Chapter Two", readingProgress(restored).chapterTitle)
        assertEquals(6, readingProgress(restored).chapterCount)
    }
}

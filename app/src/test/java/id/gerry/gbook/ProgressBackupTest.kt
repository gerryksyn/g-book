package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressBackupTest {

    private val chapters = listOf(
        Chapter("Part One", 0, 39, depth = 0, navigationId = "0"),
        Chapter("Opening", 0, 19, depth = 1, navigationId = "0/0"),
        Chapter("Later", 20, 39, depth = 1, navigationId = "0/1"),
        Chapter("Part Two", 40, 79, depth = 0, navigationId = "1")
    )

    @Test
    fun exportStoresExactHierarchicalIdentityAtSharedAnchor() {
        val parent = book(currentParagraph = 0, currentChapterId = "0")
        val nested = book(id = "nested", currentParagraph = 0, currentChapterId = "0/0")

        val lines = exportProgressCsv(listOf(parent, nested))
            .lineSequence().filter(String::isNotBlank).toList()

        assertTrue(lines.first().contains("active_chapter_id,active_chapter_depth"))
        assertTrue(lines[1].contains(",0,0,Part One,"))
        assertTrue(lines[2].contains(",0/0,1,Opening,"))
    }

    @Test
    fun restoreUsesHierarchyIdToRecoverExactNestedChapter() {
        val csv = """
            book_id,title,author,current_paragraph,current_sentence,paragraph_scroll_offset,paragraph_count,active_chapter_id,active_chapter_depth,active_chapter_title,finished,listening_ms,last_read_at
            book,Book,Author,70,8,14,80,0/1,1,Later,false,1234,5678
        """.trimIndent()

        val result = restoreProgressCsv(csv, listOf(book()))
        val restored = result.books.single()

        assertEquals(1, result.restoredCount)
        assertEquals("0/1", restored.currentChapterId)
        assertEquals(20, restored.currentParagraph)
        assertEquals(8, restored.currentSentence)
        assertEquals(14, restored.paragraphScrollOffset)
    }

    @Test
    fun restoreAcceptsLegacyFlatChapterSchema() {
        val csv = """
            book_id,title,author,current_paragraph,paragraph_count,active_chapter,active_chapter_title,finished,listening_ms,last_read_at
            book,Book,Author,20,80,3,Later,true,9000,10000
        """.trimIndent()

        val restored = restoreProgressCsv(csv, listOf(book())).books.single()

        assertEquals("0/1", restored.currentChapterId)
        assertEquals(20, restored.currentParagraph)
        assertEquals(true, restored.finished)
        assertEquals(9000L, restored.listeningMs)
    }

    @Test
    fun legacyChapterNumberDisambiguatesSimilarTitles() {
        // ChapterCatalog now merges prefix-related titles, so unrelated labels are used here
        // to keep testing the legacy number-based restore fallback.
        val similarChapters = listOf(
            Chapter("Prologue", 0, 9, navigationId = "0"),
            Chapter("Interlude", 10, 19, navigationId = "1")
        )
        val local = book().copy(chapters = similarChapters, paragraphCount = 20)
        val csv = """
            book_id,title,author,current_paragraph,paragraph_count,active_chapter,active_chapter_title,finished,listening_ms,last_read_at
            book,Book,Author,10,20,2,Interlude,false,0,0
        """.trimIndent()

        val restored = restoreProgressCsv(csv, listOf(local)).books.single()

        assertEquals("1", restored.currentChapterId)
        assertEquals(10, restored.currentParagraph)
    }

    @Test
    fun restoreResolvesARepeatedChapterTitleToThePartItWasReadIn() {
        // "Chapter One" exists in both parts. A backup that carries only the title (an older
        // export, or one taken before the hierarchy id was added) must not restore the reader
        // into Part One when they were in Part Two.
        val multipart = listOf(
            Chapter("Part One", 0, 0, depth = 0, navigationId = "p1"),
            Chapter("Chapter One", 1, 9, depth = 1, navigationId = "p1c1"),
            Chapter("Chapter Two", 10, 19, depth = 1, navigationId = "p1c2"),
            Chapter("Part Two", 20, 20, depth = 0, navigationId = "p2"),
            Chapter("Chapter One", 21, 29, depth = 1, navigationId = "p2c1"),
            Chapter("Chapter Two", 30, 39, depth = 1, navigationId = "p2c2")
        )
        val local = book().copy(chapters = multipart, paragraphCount = 40)
        val csv = """
            book_id,title,author,current_paragraph,current_sentence,paragraph_scroll_offset,paragraph_count,active_chapter_id,active_chapter_depth,active_chapter_title,finished,listening_ms,last_read_at
            book,Book,Author,33,-1,0,40,,1,Chapter Two,false,0,0
        """.trimIndent()

        val restored = restoreProgressCsv(csv, listOf(local)).books.single()

        assertEquals("p2c2", restored.currentChapterId)
        assertEquals(33, restored.currentParagraph)
    }

    @Test
    fun restoreSyncsCategoryWhenFinishedFlagChangesFromFalseToTrue() {
        val local = book().copy(category = BookCategory.CurrentlyReading, finished = false)
        val csv = """
            book_id,title,author,current_paragraph,current_sentence,paragraph_scroll_offset,paragraph_count,active_chapter_id,active_chapter_depth,active_chapter_title,finished,listening_ms,last_read_at
            book,Book,Author,79,-1,0,80,1,0,Part Two,true,5000,9999
        """.trimIndent()

        val restored = restoreProgressCsv(csv, listOf(local)).books.single()

        assertEquals(true, restored.finished)
        assertEquals(BookCategory.Finished, restored.category)
    }

    @Test
    fun restoreSyncsCategoryWhenFinishedFlagChangesFromTrueToFalse() {
        val local = book().copy(category = BookCategory.Finished, finished = true)
        val csv = """
            book_id,title,author,current_paragraph,current_sentence,paragraph_scroll_offset,paragraph_count,active_chapter_id,active_chapter_depth,active_chapter_title,finished,listening_ms,last_read_at
            book,Book,Author,10,-1,0,80,0/0,1,Opening,false,100,200
        """.trimIndent()

        val restored = restoreProgressCsv(csv, listOf(local)).books.single()

        assertEquals(false, restored.finished)
        assertEquals(BookCategory.CurrentlyReading, restored.category)
    }

    @Test
    fun restorePreservesCategoryWhenFinishedFlagIsUnchanged() {
        val wantToRead = book().copy(category = BookCategory.WantToRead, finished = false, currentParagraph = 0)
        val csv = """
            book_id,title,author,current_paragraph,current_sentence,paragraph_scroll_offset,paragraph_count,active_chapter_id,active_chapter_depth,active_chapter_title,finished,listening_ms,last_read_at
            book,Book,Author,0,-1,0,80,0,0,Part One,false,0,0
        """.trimIndent()

        val restored = restoreProgressCsv(csv, listOf(wantToRead)).books.single()

        assertEquals(false, restored.finished)
        assertEquals(BookCategory.WantToRead, restored.category)
    }

    /**
     * A full export -> restore round trip must land every book in the same category it left in.
     *
     * This is the compatibility guarantee behind the v0.7.5 category renaming: the display labels
     * changed ("Currently Reading" -> "Reading"), but the backup format and the enum constant
     * names did not, so existing backups keep restoring into the right tabs.
     */
    @Test
    fun exportRestoreRoundTripKeepsEveryBookInItsOriginalCategory() {
        val books = listOf(
            book(id = "reading").copy(category = BookCategory.CurrentlyReading, finished = false, currentParagraph = 12),
            book(id = "toRead").copy(category = BookCategory.WantToRead, finished = false, currentParagraph = 0),
            book(id = "done").copy(category = BookCategory.Finished, finished = true, currentParagraph = 79)
        )

        val csv = exportProgressCsv(books)
        val restored = restoreProgressCsv(csv, books).books.associateBy { it.id }

        assertEquals(BookCategory.CurrentlyReading, restored.getValue("reading").category)
        assertEquals(BookCategory.WantToRead, restored.getValue("toRead").category)
        assertEquals(BookCategory.Finished, restored.getValue("done").category)
    }

    // ---- v0.7.5 reliability checks -------------------------------------------------

    @Test
    fun roundTripSurvivesCommasQuotesAndNewlinesInMetadata() {
        // A title containing a comma, a quote and a line break used to be the classic way to
        // shift every following CSV column by one. The export must quote those cells and the
        // parser must put the row back together with the progress columns intact.
        val tricky = book(currentParagraph = 42).copy(
            title = "Dune, Book One",
            author = "Frank \"Herbert\"\nJr."
        )

        val restored = restoreProgressCsv(
            exportProgressCsv(listOf(tricky)),
            listOf(book(currentParagraph = 0))
        ).books.single()

        assertEquals(1, restoreProgressCsv(exportProgressCsv(listOf(tricky)), listOf(book())).restoredCount)
        assertEquals(42, restored.currentParagraph)
        assertEquals("1", restored.currentChapterId)
    }

    @Test
    fun restoreAcceptsBomAndCrlfLineEndings() {
        val csv = "\uFEFFbook_id,title,author,current_paragraph,paragraph_count," +
            "active_chapter,active_chapter_title,finished,listening_ms,last_read_at\r\n" +
            // Legacy chapter numbers are 1-based over the flat TOC: 3 == "Later" ("0/1").
            "book,Book,Author,25,80,3,Later,false,400,500\r\n"

        val restored = restoreProgressCsv(csv, listOf(book())).books.single()

        assertEquals(25, restored.currentParagraph)
        assertEquals("0/1", restored.currentChapterId)
        assertEquals(400L, restored.listeningMs)
    }

    @Test
    fun restoreReportsBooksThatAreNotInstalledInsteadOfCreatingThem() {
        val csv = """
            book_id,title,author,current_paragraph,paragraph_count,finished,listening_ms,last_read_at
            missing,Book,Author,10,80,false,0,0
        """.trimIndent()

        val result = restoreProgressCsv(csv, listOf(book()))

        assertEquals(0, result.restoredCount)
        assertEquals(1, result.missingCount)
        assertEquals(1, result.books.size)
    }

    @Test
    fun restoreIgnoresTrailingBlankLines() {
        val csv = """
            book_id,title,author,current_paragraph,paragraph_count,finished,listening_ms,last_read_at
            book,Book,Author,10,80,false,0,0


        """.trimIndent()

        val result = restoreProgressCsv(csv, listOf(book()))

        assertEquals(1, result.restoredCount)
        assertEquals(0, result.missingCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun restoreRejectsAFileThatIsNotAGBookBackup() {
        restoreProgressCsv("name,value\na,b", listOf(book()))
    }

    private fun book(
        id: String = "book",
        currentParagraph: Int = 0,
        currentChapterId: String? = null
    ) = Book(
        id = id,
        title = "Book",
        author = "Author",
        format = "EPUB",
        textPath = "unused",
        coverPath = null,
        currentParagraph = currentParagraph,
        paragraphCount = 80,
        chapters = chapters,
        currentChapterId = currentChapterId
    )
}

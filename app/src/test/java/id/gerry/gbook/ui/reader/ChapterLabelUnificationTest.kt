package id.gerry.gbook.ui.reader

import id.gerry.gbook.Book
import id.gerry.gbook.Chapter
import id.gerry.gbook.ChapterTitles
import id.gerry.gbook.readingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * One chapter, one name.
 *
 * The reader top bar and the Contents sheet both name the current chapter, and they used to
 * resolve that name from two different places: the bar printed the stored title, the sheet
 * printed the stored title with the "Chapter" word removed. A book whose table of contents said
 * "Chapter 4: The Old House" therefore read as "Chapter 4: The Old House" in the bar and
 * "4: The Old House" one tap away.
 *
 * Both surfaces now read [ChapterSpan.displayLabels], so these tests pin the list those two
 * surfaces share rather than either surface's private copy.
 */
class ChapterLabelUnificationTest {

    private fun book(vararg chapters: Chapter): Book = Book(
        id = "book",
        title = "The Silent Patient",
        author = "Alex Michaelides",
        format = "EPUB",
        textPath = "/tmp/book.txt",
        coverPath = null,
        paragraphCount = 60,
        chapters = chapters.toList()
    )

    private fun chapter(title: String, start: Int, id: String = "") =
        Chapter(title = title, startParagraph = start, endParagraph = start + 9, navigationId = id)

    @Test
    fun `the top bar and the contents sheet name every chapter identically`() {
        val book = book(
            chapter("Chapter 1: Prologue", 0, "ch1"),
            chapter("Chapter 4: The Old House", 10, "ch4"),
            chapter("Alicia Berenson’s Diary", 20, "ch5"),
            chapter("Epilogue", 30, "ch6")
        )
        val span = ChapterSpan.from(book, book.paragraphCount)
        val shared = span.displayLabels()

        assertEquals(span.count, shared.size)
        shared.forEachIndexed { index, label ->
            // Both surfaces call this one rule, so the bar's entry is by construction the
            // sheet's entry. Asserting it keeps a future second rule from being introduced.
            assertEquals(ChapterTitles.menuTitle(span.title(index), index), label)
        }
    }

    @Test
    fun `no label gains a chapter prefix the table of contents did not show`() {
        val book = book(
            chapter("Chapter 4: The Old House", 0, "ch4"),
            chapter("The Beginning", 10, "ch1"),
            chapter("chapter_07", 20, "ch7")
        )
        val labels = ChapterSpan.from(book, book.paragraphCount).displayLabels()

        labels.forEach { label ->
            assertFalse("injected prefix in \"$label\"", label.startsWith("Chapter ", ignoreCase = true))
        }
        assertEquals("4: The Old House", labels[0])
        assertEquals("The Beginning", labels[1])
        // An id-only label ("chapter_07") carries no trustworthy number, so it falls back to the
        // entry's position, exactly as the Contents sheet has always shown it.
        assertEquals("3", labels[2])
    }

    @Test
    fun `the top bar no longer reads the raw stored title`() {
        val book = book(chapter("Chapter 4: The Old House", 0, "ch4"))
        val span = ChapterSpan.from(book, book.paragraphCount)
        // What the bar printed before this release.
        val storedTitle = readingProgress(book).chapterTitle

        assertEquals("Chapter 4: The Old House", storedTitle)
        assertEquals("4: The Old House", span.displayLabels()[0])
        assertNotEquals(storedTitle, span.displayLabels()[0])
    }

    @Test
    fun `a book with no table of contents still has one shared label`() {
        val book = book()
        val span = ChapterSpan.from(book, book.paragraphCount)

        assertEquals(1, span.displayLabels().size)
        assertEquals(span.displayLabels().single(), readingProgress(book).chapterTitle)
    }
}

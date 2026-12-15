package id.gerry.gbook

import id.gerry.gbook.ui.reader.ChapterSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The v1.4.1 Contents regression: bare numbers where authored chapter names belong. */
class ContentsDisplayRegressionTest {

    private fun book(vararg chapters: Chapter) = Book(
        id = "synthetic",
        title = "Synthetic",
        author = "Tester",
        format = "EPUB",
        textPath = "unused",
        coverPath = null,
        paragraphCount = 200,
        chapters = chapters.toList()
    )

    @Test
    fun authoredRomanLabelsStayRomanInsteadOfBecomingBareNumbers() {
        assertEquals("I", ChapterTitles.displayTitle("I", 4))
        assertEquals("XII", ChapterTitles.displayTitle("XII", 15))
        assertEquals("Introduction", ChapterTitles.displayTitle("Introduction", 3))
        assertEquals("4: The Old House", ChapterTitles.displayTitle("Chapter 4: The Old House", 3))
    }

    @Test
    fun authoredNumbersKeepTheirNumberWhileRomanLabelsStayAuthored() {
        // A numbered chapter is still a chapter name; a page-list number never reaches this list
        // because the parser excludes page-list navs.
        assertEquals("7", ChapterTitles.displayTitle("Chapter 7", 6))
        assertEquals("8", ChapterTitles.displayTitle("chapter_08", 7))
        assertEquals("V", ChapterTitles.displayTitle("V", 4))
    }

    @Test
    fun contentsDisplayListHasNoStrayNumbersAndKeepsNesting() {
        val b = book(
            Chapter("Cover", 0, 2),
            Chapter("Introduction", 3, 20),
            Chapter("Collected Notes", 21, 100, depth = 0),
            Chapter("I", 21, 30, depth = 1, navigationId = "book/0"),
            Chapter("II", 31, 40, depth = 1, navigationId = "book/1"),
            Chapter("XII", 91, 100, depth = 1, navigationId = "book/11"),
            Chapter("5", 101, 110),
            Chapter("Endnotes", 111, 120)
        )
        val span = ChapterSpan.from(b, b.paragraphCount)
        val labels = span.displayLabels()

        assertEquals(
            listOf("Introduction", "Collected Notes", "I", "II", "XII", "7", "Endnotes"),
            labels
        )
        assertEquals(listOf(0, 0, 1, 1, 1, 0, 0), span.depths.toList())
    }

    @Test
    fun malformedNavFallbackDoesNotPullPageListNumbersIntoContents() {
        // Deliberately unclosed tags force the regex fallback. The page-list nav comes first and
        // claims role doc-toc; only the TOC nav's anchors may become chapters.
        val malformed = """
            <html><body>
            <nav epub:type="page-list" role="doc-pagelist"><ol>
              <li><a href="c.xhtml#p5">5</a></li><li><a href="c.xhtml#p6">6</a></li>
            </ol></nav>
            <nav epub:type="toc" role="doc-toc"><ol>
              <li><a href="c.xhtml#intro">Introduction</a></li>
              <li><a href="c.xhtml#book1">I</a></li>
            </ol></nav>
            </body></html>
        """.trimIndent()
        val points = EpubNavigationParser.parseNavDocument(malformed)

        assertEquals(listOf("Introduction", "I"), points.map { it.title })
    }

    @Test
    fun reindexKeepsMidChapterPositionAndAllSavedState() {
        val saved = book(
            Chapter("Introduction", 0, 40),
            Chapter("Collected Notes", 41, 199)
        ).copy(
            currentParagraph = 42,
            currentSentence = 17,
            paragraphScrollOffset = 321,
            currentChapterId = "old:2",
            finished = false,
            category = BookCategory.CurrentlyReading,
            rating = 4.5f,
            review = "A stored review",
            savedQuote = "A stored quote"
        )
        val text = (0 until 200).joinToString("\n\n") { "paragraph $it" }
        val fresh = listOf(
            Chapter("Introduction", 0, 40, navigationId = "new:0"),
            Chapter("Collected Notes", 41, 199, navigationId = "new:1")
        )
        val migrated = EpubNavigationMigration.reindex(
            book = saved,
            freshChapters = fresh,
            freshText = AnnotatedText.EMPTY.copy(text = text),
            oldText = text
        )

        assertEquals(42, migrated.currentParagraph)
        assertEquals(17, migrated.currentSentence)
        assertEquals(321, migrated.paragraphScrollOffset)
        assertEquals("new:1", migrated.currentChapterId)
        assertEquals(fresh, migrated.chapters)
        assertEquals(4.5f, migrated.rating)
        assertEquals("A stored review", migrated.review)
        assertEquals("A stored quote", migrated.savedQuote)
        assertFalse(migrated.finished)
        assertEquals(BookCategory.CurrentlyReading, migrated.category)
        assertTrue(migrated.charWeights.isNotBlank())
    }
}

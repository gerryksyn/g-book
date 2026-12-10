package id.gerry.gbook.ui.library

import id.gerry.gbook.Book
import id.gerry.gbook.BookCategory
import id.gerry.gbook.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Formatting rules for the Book Details sheet.
 *
 * The sheet's failure mode is silent: a value cut with an ellipsis still looks like a value, and
 * a title broken mid-word still looks like a title. These tests pin the two properties that make
 * the sheet readable instead: nothing is shortened, and lines only ever break between words.
 */
class BookDetailsTest {

    private fun book(
        title: String = "The Keyboard of Winter",
        author: String = "A. Nonymous",
        format: String = "EPUB",
        chapters: List<Chapter> = emptyList(),
        finished: Boolean = false
    ) = Book(
        id = "b1",
        title = title,
        author = author,
        format = format,
        textPath = "/tmp/text.txt",
        coverPath = null,
        finished = finished,
        chapters = chapters,
        category = if (finished) BookCategory.Finished else BookCategory.CurrentlyReading
    )

    @Test
    fun whitespaceIsCollapsedSoMetadataCannotForceAHardBreak() {
        assertEquals("A Book", normaliseDetailText("  A \n  Book \t"))
        assertEquals("Smith, John and Doe, Jane", normaliseDetailText("Smith, John\nand   Doe, Jane"))
        assertEquals("", normaliseDetailText("   "))
    }

    @Test
    fun everyDetailRowHasALabelAndAValue() {
        val rows = bookDetailItems(book(format = "  "))

        assertEquals(4, rows.size)
        rows.forEach { row ->
            assertTrue("empty label", row.label.isNotBlank())
            assertTrue("empty value for ${row.label}", row.value.isNotBlank())
        }
        // A missing format is named, not left blank.
        assertEquals("Unknown", rows.first { it.label == "Format" }.value)
    }

    @Test
    fun aLongTitleIsNeverShortened() {
        val title = "The Extraordinarily Long and Unabbreviated Title of a Very Long Novel"

        // The sheet renders normaliseDetailText(book.title) with no line cap, so the only thing
        // that could shorten it is the normaliser itself.
        assertEquals(title, normaliseDetailText(title))
        assertFalse(normaliseDetailText(title).contains("…"))
        // And it still wraps into whole words when the column is narrow.
        wrapAtWordBoundaries(title, 20).forEach { line ->
            assertTrue(line, line.length <= 20)
            assertTrue(line, title.split(' ').any { word -> line.contains(word) })
        }
    }

    @Test
    fun chapterCountMatchesTheReaderWhenATableOfContentsExists() {
        val chapters = listOf(
            Chapter(title = "One", startParagraph = 0, endParagraph = 10),
            Chapter(title = "Two", startParagraph = 10, endParagraph = 20)
        )
        val rows = bookDetailItems(book(chapters = chapters))

        assertEquals("2", rows.first { it.label == "Chapters" }.value)
        assertEquals("No table of contents", bookDetailItems(book()).first { it.label == "Chapters" }.value)
    }

    @Test
    fun finishedBooksSayFinishedRatherThanAPercentage() {
        val rows = bookDetailItems(book(finished = true))

        assertEquals("Finished", rows.first { it.label == "Progress" }.value)
    }

    @Test
    fun wrappingOnlyEverBreaksBetweenWords() {
        val text = "keyboard and monitor and a very long sentence about reading"
        val lines = wrapAtWordBoundaries(text, 18)

        assertTrue(lines.size > 1)
        lines.forEach { line ->
            assertTrue("line too long: $line", line.length <= 18)
        }
        // Rejoining the lines with single spaces must give the input back, word for word.
        assertEquals(normaliseDetailText(text), lines.joinToString(" "))
        // And no line may start or end with a partial word.
        lines.forEach { line ->
            assertTrue(line, text.split(' ').any { word -> line.contains(word) })
        }
    }

    @Test
    fun aWordWiderThanTheColumnStaysWhole() {
        val lines = wrapAtWordBoundaries("keyboard", 3)

        assertEquals(listOf("keyboard"), lines)
    }

    @Test
    fun anEmptyValueStillProducesOneLine() {
        assertEquals(listOf(""), wrapAtWordBoundaries("   ", 10))
    }

    @Test
    fun aNarrowRowStacksTheLabelAboveTheValue() {
        // "Chapters" plus its gap takes a third of a 12 character row, so the columns collapse.
        assertTrue(detailRowStacks("Chapters", "12", 12))
        assertTrue(detailRowStacks("Category", "Reading", 0))
    }

    @Test
    fun aWideRowKeepsLabelAndValueOnOneLine() {
        assertFalse(detailRowStacks("Chapters", "12", 60))
        assertFalse(detailRowStacks("Format", "EPUB", 80))
    }

    @Test
    fun aValueThatWouldNeedThreeLinesStacksInstead() {
        val value = "A Very Long Category Name That Wraps Across Several Lines"
        assertTrue(detailRowStacks("Category", value, 40))
    }
}

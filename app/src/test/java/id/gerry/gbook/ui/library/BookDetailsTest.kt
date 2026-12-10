package id.gerry.gbook.ui.library

import id.gerry.gbook.Book
import id.gerry.gbook.BookCategory
import id.gerry.gbook.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Formatting and font-scale rules for the Book Details sheet.
 *
 * The sheet's failure mode is silent: a value cut with an ellipsis still looks like a value, and
 * a label broken into "Catego / ry" still looks like a label. These tests pin the properties that
 * make it readable at every system font scale: nothing is shortened, labels are single words with
 * the full width of the sheet, and the spacing around a value grows as the text grows.
 */
class BookDetailsTest {

    private fun book(
        title: String = "The Keyboard of Winter",
        author: String = "A. Nonymous",
        format: String = "EPUB",
        chapters: List<Chapter> = emptyList(),
        finished: Boolean = false,
        rating: Float? = null
    ) = Book(
        id = "b1",
        title = title,
        author = author,
        format = format,
        textPath = "/tmp/text.txt",
        coverPath = null,
        finished = finished,
        chapters = chapters,
        category = if (finished) BookCategory.Finished else BookCategory.CurrentlyReading,
        rating = rating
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
        assertEquals("Unknown", rows.first { it.label == "Format" }.value)
    }

    @Test
    fun everyLabelIsASingleWordSoItCanNeverSplitMidWord() {
        // v1.1.6 put these in an 84dp column. "Category" and "Progress" have no space, so when
        // the column got narrower than the word Compose broke the word itself. The v1.1.7 sheet
        // stacks the label above its value, and each label is a single word with no space in it.
        bookDetailItems(book()).forEach { row ->
            assertFalse("breakable label: ${row.label}", row.label.any { it.isWhitespace() })
            assertEquals(row.label, row.label.trim())
        }
    }

    @Test
    fun noFieldIsEverShortenedWithAnEllipsis() {
        val longTitle = "The Extraordinarily Long and Unabbreviated Title of a Very Long Novel"
        assertFalse(normaliseDetailText(longTitle).contains("…"))
        assertEquals(longTitle, normaliseDetailText(longTitle))

        bookDetailItems(book()).forEach { row ->
            assertFalse("${row.label} was shortened", row.value.contains("…"))
            assertFalse("${row.label} was shortened", row.label.contains("…"))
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
        assertEquals(
            "No table of contents",
            bookDetailItems(book()).first { it.label == "Chapters" }.value
        )
    }

    @Test
    fun finishedBooksSayFinishedRatherThanAPercentage() {
        val rows = bookDetailItems(book(finished = true))

        assertEquals("Finished", rows.first { it.label == "Progress" }.value)
    }

    @Test
    fun aRatedBookShowsItsScoreAndAnUnratedBookDoesNot() {
        val unrated = bookDetailItems(book())
        assertEquals(4, unrated.size)
        assertFalse(unrated.any { it.label == "Rating" })

        val rated = bookDetailItems(book(rating = 4.5f))
        assertEquals(5, rated.size)
        assertEquals("4.5 / 5", rated.first { it.label == "Rating" }.value)
        rated.forEach { row ->
            assertTrue("empty value for ${row.label}", row.value.isNotBlank())
            assertFalse("breakable label: ${row.label}", row.label.any { it.isWhitespace() })
        }
    }

    @Test
    fun spacingGrowsWithTheSystemFontScale() {
        val small = detailLayout(1f)
        val medium = detailLayout(1.3f)
        val large = detailLayout(1.5f)

        assertTrue(small.itemGapDp < medium.itemGapDp)
        assertTrue(medium.itemGapDp < large.itemGapDp)
        assertTrue(small.footerClearanceDp < medium.footerClearanceDp)
        assertTrue(medium.footerClearanceDp < large.footerClearanceDp)
        assertEquals(4f, large.labelGapDp, 0f)
    }

    @Test
    fun spacingStopsGrowingAtTwoTimes() {
        val cap = detailLayout(MaxDetailFontScale)
        val beyond = detailLayout(10f)

        assertEquals(cap.itemGapDp, beyond.itemGapDp, 0f)
        assertEquals(cap.footerClearanceDp, beyond.footerClearanceDp, 0f)
        // Sub-1x scales are clamped too, so the sheet cannot collapse into one block.
        assertEquals(detailLayout(1f).itemGapDp, detailLayout(0.5f).itemGapDp, 0f)
    }

    @Test
    fun theLastItemAlwaysHasRoomAboveTheCloseFooter() {
        for (scale in listOf(1f, 1.15f, 1.3f, 1.5f, 2f)) {
            val layout = detailLayout(scale)
            assertTrue("no clearance at $scale", layout.footerClearanceDp >= 28f)
            assertTrue(
                "clearance collapsed at $scale",
                layout.footerClearanceDp > layout.itemGapDp
            )
        }
    }
}

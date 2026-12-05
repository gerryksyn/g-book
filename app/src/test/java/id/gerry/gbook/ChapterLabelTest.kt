package id.gerry.gbook

import id.gerry.gbook.ui.reader.compactChapterLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The media notification's chapter row must stay short: the reader asked for the clean
 * identifier ("10"), not "Chapter 10" and not "Chapter 10 of 24".
 */
class ChapterLabelTest {

    @Test
    fun reducesBareChapterTitleToItsNumber() {
        assertEquals("10", compactChapterLabel("Chapter 10", 10))
    }

    @Test
    fun reducesChapterTitleWithDifferentCasing() {
        assertEquals("10", compactChapterLabel("chapter 10", 10))
        assertEquals("10", compactChapterLabel("CHAPTER 10", 10))
        assertEquals("10", compactChapterLabel("Ch. 10", 10))
        assertEquals("10", compactChapterLabel("Ch 10", 10))
    }

    @Test
    fun keepsAuthoredNameButDropsThePrefix() {
        assertEquals(
            "10: The End",
            compactChapterLabel("Chapter 10: The End", 10)
        )
        assertEquals(
            "Eighteen: A Visit",
            compactChapterLabel("Chapter Eighteen: A Visit", 18)
        )
    }

    @Test
    fun fallsBackToTheNumberWhenThereIsNoTitle() {
        assertEquals("7", compactChapterLabel("", 7))
        assertEquals("7", compactChapterLabel("   ", 7))
    }

    @Test
    fun keepsNonNumericTitlesIntact() {
        assertEquals("Part Two", compactChapterLabel("Part Two", 2))
        assertEquals("Beginning", compactChapterLabel("Beginning", 1))
    }

    @Test
    fun neverProducesAPrefixedLabel() {
        val samples = listOf(
            "Chapter 1", "chapter 2", "CH 3", "Chap. 4", "Ch.5",
            "Chapter 6: Title", "  Chapter 7  ", "Part One", ""
        )
        samples.forEach { sample ->
            val label = compactChapterLabel(sample, 1)
            assertEquals(
                "label '$label' from '$sample' must not start with a Chapter prefix",
                false,
                label.trim().lowercase().startsWith("chapter") ||
                    label.trim().lowercase().startsWith("chap ")
                    || label.trim().lowercase().startsWith("ch ")
            )
        }
    }
}

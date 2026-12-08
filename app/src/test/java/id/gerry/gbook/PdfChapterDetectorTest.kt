package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Heading detection for PDFs with no bookmark outline.
 *
 * The detector now works on reflowed paragraphs rather than raw pages, so the cases here mirror
 * what the reflow actually produces: one heading per paragraph, followed by real prose.
 */
class PdfChapterDetectorTest {

    private val prose =
        "The river was high and the rain kept falling all night without any sign of stopping " +
            "before morning came to the valley and the road turned to mud."

    @Test
    fun `chapter headings are detected and mapped to paragraphs`() {
        val paragraphs = listOf(
            "Front matter.",
            "Chapter 1",
            prose,
            "2. The Old House",
            prose,
            "THE LAST PAGE",
            prose
        )

        val chapters = PdfChapterDetector.detect(paragraphs)

        assertEquals(3, chapters.size)
        assertEquals("Chapter 1", chapters[0].title)
        assertEquals("Chapter 2: The Old House", chapters[1].title)
        assertEquals("The Last Page", chapters[2].title)
        assertEquals(listOf(1, 3, 5), chapters.map { it.paragraphStart })
        assertTrue(chapters[0].paragraphStart < chapters[1].paragraphStart)
    }

    @Test
    fun `bare numbers, page numbers and slugs are ignored`() {
        val paragraphs = listOf(
            "123456",
            "0123456789",
            "page_9",
            "chapter_04",
            "Chapter 4: The Storm",
            "Rain fell all night and the streets were empty by the time the morning came, and "
                + "nobody in the town could remember a storm that had lasted so long."
        )

        val chapters = PdfChapterDetector.detect(paragraphs)

        assertEquals(1, chapters.size)
        assertEquals("Chapter 4: The Storm", chapters.single().title)
    }

    @Test
    fun `a table of contents burst does not become chapters`() {
        val paragraphs = listOf(
            "Contents",
            "1. Alpha",
            "2. Beta",
            "3. Gamma",
            "Chapter 4",
            prose
        )

        val chapters = PdfChapterDetector.detect(paragraphs)

        // The contents entries are followed by more contents entries, never by prose.
        assertEquals(listOf("Chapter 4"), chapters.map { it.title })
    }

    @Test
    fun `heading shapes are recognised individually`() {
        assertEquals("2: The Old House", PdfChapterDetector.headingTitle("2. The Old House"))
        assertEquals("Chapter IV", PdfChapterDetector.headingTitle("CHAPTER IV"))
        assertEquals("Two: The Journey", PdfChapterDetector.headingTitle("Part Two: The Journey"))
        assertEquals(null, PdfChapterDetector.headingTitle("The river was high that night."))
    }
}

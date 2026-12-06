package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfChapterDetectorTest {

    private fun pages(vararg text: String) = text.toList()

    @Test
    fun detectsChapterHeadingsAndMapsThemToParagraphs() {
        val pages = pages(
            "Front matter.\n",
            "Chapter 1\nThe river was high.\n",
            "2. The Old House\nA quiet street.\n",
            "THE LAST PAGE\nAnd then it ended.\n"
        )
        val starts = PdfChapterDetector.paragraphStarts(pages)
        val chapters = PdfChapterDetector.detect(pages, starts)

        assertEquals(3, chapters.size)
        assertEquals("Chapter 1", chapters[0].title)
        assertEquals("Chapter 2: The Old House", chapters[1].title)
        assertEquals("The Last Page", chapters[2].title)
        assertTrue(chapters[0].paragraphStart < chapters[1].paragraphStart)
        assertTrue(chapters[1].paragraphStart < chapters[2].paragraphStart)
    }

    @Test
    fun ignoresBareNumbersPageNumbersAndSlugs() {
        val pages = pages(
            "123456\n0123456789\n",
            "page_9\nchapter_04\n",
            "Chapter 4: The Storm\nRain fell.\n"
        )
        val chapters = PdfChapterDetector.detect(pages, PdfChapterDetector.paragraphStarts(pages))

        assertEquals(1, chapters.size)
        assertEquals("Chapter 4: The Storm", chapters[0].title)
    }

    @Test
    fun takesOnlyOneHeadingPerPage() {
        val pages = pages(
            "Contents\n1. Alpha\n2. Beta\n3. Gamma\n",
            "Chapter 4\nBody text.\n"
        )
        val chapters = PdfChapterDetector.detect(pages, PdfChapterDetector.paragraphStarts(pages))

        assertEquals(listOf("Chapter 1: Alpha", "Chapter 4"), chapters.map { it.title })
    }

    @Test
    fun pageMarkersSplitTheExtractedStream() {
        val raw = "one${PdfChapterDetector.PAGE_MARKER}two${PdfChapterDetector.PAGE_MARKER}three"
        assertEquals(listOf("one", "two", "three"), PdfChapterDetector.splitPages(raw))
    }
}

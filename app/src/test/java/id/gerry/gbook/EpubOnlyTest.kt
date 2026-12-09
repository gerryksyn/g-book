package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** EPUB-only import and upgrade rules, kept as pure functions so they run on the JVM. */
class EpubOnlyTest {

    private fun book(id: String, format: String) = Book(
        id = id,
        title = "Book $id",
        author = "Author",
        format = format,
        textPath = "/books/$id.txt",
        coverPath = null,
        currentParagraph = 17,
        currentSentence = 42,
        paragraphScrollOffset = 88
    )

    @Test
    fun onlyEpubFileNamesPassTheImportGate() {
        assertTrue(isSupportedImportName("Novel.epub"))
        assertTrue(isSupportedImportName("Novel.EPUB"))
        assertFalse(isSupportedImportName("Novel.pdf"))
        assertFalse(isSupportedImportName("Novel.txt"))
        assertFalse(isSupportedImportName("Novel.html"))
        assertFalse(isSupportedImportName("Novel"))
        assertFalse(isSupportedImportName(null))
    }

    @Test
    fun legacyPdfEntriesAreHiddenButEpubBooksKeepTheirProgress() {
        val epub = book("epub-1", "EPUB")
        val pdf = book("pdf-1", "PDF")
        val lower = book("epub-2", "epub")
        val txt = book("txt-1", "TXT")

        val visible = epubLibraryBooks(listOf(pdf, epub, txt, lower))

        assertEquals(listOf("epub-1", "epub-2"), visible.map { it.id })
        assertSame(epub, visible[0])
        assertSame(lower, visible[1])
        assertEquals(17, visible[0].currentParagraph)
        assertEquals(42, visible[0].currentSentence)
        assertEquals(88, visible[0].paragraphScrollOffset)
    }

    @Test
    fun legacyMimeFormatIsStillRecognisedAsEpub() {
        assertTrue(isEpubLibraryBook(book("a", "application/epub+zip")))
        assertTrue(isEpubLibraryBook(book("b", " EPUB ")))
        assertFalse(isEpubLibraryBook(book("c", "application/pdf")))
        assertFalse(isEpubLibraryBook(book("d", "")))
    }

    @Test
    fun anEmptyLibraryStaysEmpty() {
        assertTrue(epubLibraryBooks(emptyList()).isEmpty())
    }
}

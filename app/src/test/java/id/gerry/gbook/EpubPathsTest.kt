package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Path resolution for real-world EPUB illustration hrefs.
 *
 * Every case here once ended with a caption on the page and no illustration above it: the href was
 * relative to the chapter, contained a query or an escape, disagreed with the ZIP about case, or
 * was stale while the OPF manifest still named the real file.
 */
class EpubPathsTest {

    @Test
    fun parentRelativeHrefResolvesAgainstTheChapterDirectory() {
        assertEquals(
            "OEBPS/Images/fig09.jpg",
            EpubPaths.resolve("OEBPS/Text/ch04.xhtml", "../Images/fig09.jpg")
        )
    }

    @Test
    fun dotSegmentsQueryFragmentAndEscapesAreNormalised() {
        assertEquals(
            "OEBPS/img/a b.png",
            EpubPaths.resolve("OEBPS/Text/ch04.xhtml", "./../img/a%20b.png?scale=2#page=9")
        )
        assertEquals("img/one.png", EpubPaths.resolve("chapter.xhtml", "./img/one.png"))
        assertEquals("Images/Plate Nine.jpg", EpubPaths.resolve("OEBPS/ch.xhtml", "/Images/Plate%20Nine.jpg"))
    }

    @Test
    fun caseInsensitiveZipLookupFindsThePublishersSpelling() {
        val entries = listOf(
            "OEBPS/Text/ch04.xhtml",
            "OEBPS/Images/Folder/Fig09.JPG"
        )

        assertEquals(
            "OEBPS/Images/Folder/Fig09.JPG",
            EpubPaths.findEntry(entries, "OEBPS/Text/ch04.xhtml", "../images/folder/fig09.jpg")
        )
    }

    @Test
    fun anOpfManifestHrefRescuesAStaleDocumentHref() {
        val opf = """
            <manifest>
              <item id="plate9" href="Images/Plate%20Nine.jpg" media-type="image/jpeg"/>
              <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml"/>
            </manifest>
        """.trimIndent()
        val entries = listOf(
            "OEBPS/content.opf",
            "OEBPS/Text/ch04.xhtml",
            "OEBPS/Images/Plate Nine.jpg"
        )
        val imageHrefs = EpubPaths.manifestImageHrefs(opf)

        assertEquals(listOf("Images/Plate%20Nine.jpg"), imageHrefs)
        // The document says "Images/..." relative to Text/, which does not exist. The manifest
        // says the same path relative to the OPF, which does.
        assertEquals(
            "OEBPS/Images/Plate Nine.jpg",
            EpubPaths.findEntry(
                entryNames = entries,
                baseEntry = "OEBPS/Text/ch04.xhtml",
                href = "Images/Plate Nine.jpg",
                manifestHrefs = imageHrefs,
                opfEntry = "OEBPS/content.opf"
            )
        )
        assertNull(EpubPaths.findEntry(entries, "OEBPS/Text/ch04.xhtml", "images/missing.jpg"))
    }

    @Test
    fun dotSegmentsCannotEscapeTheArchiveRoot() {
        assertEquals("Images/fig.jpg", EpubPaths.resolve("Text/ch.xhtml", "../../../../Images/fig.jpg"))
    }
}

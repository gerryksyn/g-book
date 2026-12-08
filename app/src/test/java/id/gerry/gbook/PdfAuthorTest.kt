package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfAuthorTest {
    @Test
    fun documentAuthorWinsWhenItIsReal() {
        assertEquals(
            "Ada Lovelace",
            pickPdfAuthor(
                documentAuthor = "  Ada Lovelace ",
                xmp = "<dc:creator><rdf:li>Grace Hopper</rdf:li></dc:creator>",
                firstPages = "by Alan Turing",
                filename = "Notes - Someone Else.pdf"
            )
        )
    }

    @Test
    fun genericDocumentAuthorFallsThroughToXmpCreator() {
        val xmp = """<rdf:RDF><dc:creator><rdf:Seq><rdf:li>Grace Hopper</rdf:li></rdf:Seq></dc:creator></rdf:RDF>"""
        assertEquals(
            "Grace Hopper",
            pickPdfAuthor("Unknown", xmp, null, "notes.pdf")
        )
    }

    @Test
    fun xmpElementsAndAttributesAreBothSupported() {
        assertEquals("Jane Doe", authorFromXmp("<pdf:Author>Jane Doe</pdf:Author>"))
        assertEquals("John Smith", authorFromXmp("""<x xmp:CreatorTool="x" pdf:Author="John Smith" />"""))
    }

    @Test
    fun encodedXmpEntitiesAreDecoded() {
        assertEquals("Ann O'Neil", authorFromXmp("<dc:creator>Ann O&apos;Neil</dc:creator>"))
    }

    @Test
    fun byLineOnTheTitlePageIsUsed() {
        val page = "THE RIVER MAP\n\nby Gerry Santoso\n\nFirst edition"
        assertEquals("Gerry Santoso", authorFromFirstPages(page))
    }

    @Test
    fun copyrightLineIsUsedWhenThereIsNoByline() {
        val page = "Copyright 2019 by Margaret Macauley. All rights reserved."
        assertEquals("Margaret Macauley", authorFromFirstPages(page))
    }

    @Test
    fun bodySentenceIsNotMistakenForAnAuthor() {
        val page = "The map was drawn by the river and carried downstream."
        assertNull(authorFromFirstPages(page))
    }

    @Test
    fun filenameDashAndParenthesesPatternsAreUsed() {
        assertEquals("Jane Austen", authorFromFilename("Pride and Prejudice - Jane Austen.pdf"))
        assertEquals("J. K. Rowling", authorFromFilename("The Prisoner (J. K. Rowling).pdf"))
    }

    @Test
    fun hyphenatedTitleDoesNotBecomeAnAuthor() {
        assertNull(authorFromFilename("cartographers-notebook.pdf"))
    }

    @Test
    fun filenameIsTheLastResort() {
        assertEquals(
            "Gerry Santoso",
            pickPdfAuthor("n/a", null, null, "The River Map (Gerry Santoso).pdf")
        )
        assertNull(pickPdfAuthor("Unknown", null, null, "scan-0001.pdf"))
    }

    @Test
    fun placeholdersAreRecognised() {
        assertTrue(isGenericAuthor(null))
        assertTrue(isGenericAuthor(" UNKNOWN "))
        assertTrue(isGenericAuthor("n/a"))
        assertFalse(isGenericAuthor("Ada Lovelace"))
    }

    @Test
    fun implausibleNamesAreRejected() {
        assertFalse(plausibleName("All Rights Reserved"))
        assertFalse(plausibleName("by the river"))
        assertFalse(plausibleName("Unknown Author"))
        assertTrue(plausibleName("Mrs. Macauley"))
    }
}

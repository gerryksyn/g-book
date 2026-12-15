package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Universal TOC contracts, all built from small synthetic markup.
 *
 * No real book, chapter text or identifier is used here. The fixtures only exercise the
 * structural shapes the parser has to survive: EPUB 2 nesting, EPUB 3 nesting, landmarks,
 * dual TOCs, fragments in one document, encoded relative paths and spine fallbacks.
 */
class UniversalEpubNavigationTest {

    @Test
    fun epub2NestedNavPointsKeepEveryRomanBookAndItsDepth() {
        val points = buildList {
            add("<navPoint id=\"n0\"><navLabel><text>Collected Works</text></navLabel><content src=\"ch.xhtml#all\"/>")
            repeat(12) { index ->
                val numeral = listOf(
                    "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"
                )[index]
                add(
                    "<navPoint id=\"n${index + 1}\"><navLabel><text>$numeral</text></navLabel>" +
                        "<content src=\"ch.xhtml#book${index + 1}\"/></navPoint>"
                )
            }
            add("</navPoint>")
        }.joinToString("")

        val parsed = EpubNavigationParser.parseNcx(
            "<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\"><navMap>$points</navMap></ncx>"
        )

        assertEquals(13, parsed.size)
        assertEquals("Collected Works", parsed.first().title)
        assertEquals(
            listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"),
            parsed.drop(1).map { it.title }
        )
        assertTrue(parsed.drop(1).all { it.depth == 1 })
        assertEquals("ch.xhtml#book12", parsed.last().href)
        assertTrue(parsed.drop(1).all { it.preserveLabel })
        assertFalse(parsed.drop(1).any { it.needsHeadingLookup })
    }

    @Test
    fun nestedOrderedListsKeepLinklessWrappersAndChildAnchors() {
        val parsed = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
            <body><nav epub:type="toc"><ol><li><span>Part One</span><ol>
              <li><a href="p.xhtml#a">Alpha</a><ol>
                <li><a href="p.xhtml#a1">Alpha One</a></li>
                <li><a href="p.xhtml#a2">Alpha Two</a></li>
              </ol></li>
              <li><a href="p.xhtml#b">Beta</a></li>
            </ol></li></ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(
            listOf("Part One", "Alpha", "Alpha One", "Alpha Two", "Beta"),
            parsed.map { it.title }
        )
        assertEquals(listOf(0, 1, 2, 2, 1), parsed.map { it.depth })
        // The wrapper has no link of its own and inherits the first child's target.
        assertEquals("p.xhtml#a", parsed.first().href)
    }

    @Test
    fun landmarksAndPageListsAreNeverSelectedAsTheTableOfContents() {
        val parsed = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
            <body>
              <nav epub:type="landmarks" role="doc-toc"><ol>
                <li><a href="c1.xhtml#start">Start of Content</a></li>
              </ol></nav>
              <nav epub:type="toc" role="doc-toc"><ol>
                <li><a href="c1.xhtml#one">First Chapter</a></li>
                <li><a href="c2.xhtml">Second Chapter</a></li>
              </ol></nav>
              <nav epub:type="page-list" role="doc-pagelist"><ol>
                <li><a href="c1.xhtml#page1">1</a></li>
              </ol></nav>
            </body></html>
            """.trimIndent()
        )

        assertEquals(listOf("First Chapter", "Second Chapter"), parsed.map { it.title })
        assertFalse(parsed.any { it.title.contains("Start of Content") })
        assertFalse(parsed.any { it.title == "1" })
    }

    @Test
    fun bareDocTocRoleIsAcceptedWhenThereIsNoTypeAttribute() {
        val parsed = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav role="doc-toc"><ol>
              <li><a href="one.xhtml">One</a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )
        assertEquals(listOf("One"), parsed.map { it.title })
    }

    @Test
    fun multipleFragmentsInOneDocumentStaySeparateNavigationTargets() {
        val parsed = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav epub:type="toc"><ol>
              <li><a href="body.xhtml#section">Section</a></li>
              <li><a href="body.xhtml#subsection">Subsection</a></li>
              <li><a href="body.xhtml#section">Section Again</a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(3, parsed.size)
        assertEquals("body.xhtml#section", parsed[0].href)
        assertEquals("body.xhtml#subsection", parsed[1].href)
        // Only identical path AND identical fragment are the same target.
        assertEquals(parsed[0].href, parsed[2].href)
        assertFalse(parsed[0].title == parsed[2].title)
    }

    @Test
    fun encodedRelativeNavigationHrefKeepsItsFragment() {
        val resolved = EpubPaths.resolveNavigation(
            baseEntry = "OEBPS/xhtml/00_Nav.xhtml",
            href = "../Text/part%201.xhtml#sec_2"
        )
        assertEquals("OEBPS/Text/part 1.xhtml#sec_2", resolved)
    }

    @Test
    fun leadingSlashAndDotSegmentsNormalizeWithoutLosingTheAnchor() {
        assertEquals(
            "OEBPS/Text/chapter.xhtml#marker",
            EpubPaths.resolveNavigation("OEBPS/toc.ncx", "/OEBPS/Text/./chapter.xhtml#marker")
        )
    }

    @Test
    fun missingTocFallsBackToOneContinuousSectionRatherThanInventedChapters() {
        val map = ChapterCatalog.build(emptyList(), 200)
        assertEquals(1, map.count)
        assertEquals(0, map.start(0))
    }
}

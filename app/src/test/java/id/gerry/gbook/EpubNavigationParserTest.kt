package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubNavigationParserTest {

    @Test
    fun parsesNestedEpub2NcxInAuthoredOrder() {
        val points = EpubNavigationParser.parseNcx(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/">
              <navMap>
                <navPoint id="part"><navLabel><text>Part One</text></navLabel><content src="part.xhtml"/>
                  <navPoint id="one"><navLabel><text>First Chapter</text></navLabel><content src="chapter.xhtml#one"/></navPoint>
                  <navPoint id="two"><navLabel><text>Second Chapter</text></navLabel><content src="chapter.xhtml#two"/></navPoint>
                </navPoint>
              </navMap>
            </ncx>
            """.trimIndent()
        )

        assertEquals(
            listOf(
                EpubNavigationPoint("Part One", "part.xhtml", 0, "0"),
                EpubNavigationPoint("First Chapter", "chapter.xhtml#one", 1, "0/0"),
                EpubNavigationPoint("Second Chapter", "chapter.xhtml#two", 1, "0/1")
            ),
            points
        )
    }

    @Test
    fun parsesNestedEpub3NavigationDocumentWithDoctype() {
        val points = EpubNavigationParser.parseNavDocument(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
              <body><nav epub:type="toc"><ol>
                <li><a href="part.xhtml">Part One</a><ol>
                  <li><a href="chapter.xhtml#one">First Chapter</a></li>
                  <li><a href="chapter.xhtml#two">Second Chapter</a></li>
                </ol></li>
              </ol></nav></body>
            </html>
            """.trimIndent()
        )

        assertEquals(
            listOf(
                EpubNavigationPoint("Part One", "part.xhtml", 0, "0"),
                EpubNavigationPoint("First Chapter", "chapter.xhtml#one", 1, "0/0"),
                EpubNavigationPoint("Second Chapter", "chapter.xhtml#two", 1, "0/1")
            ),
            points
        )
    }

    // ---- Robustness against real-world EPUB quirks --------------------------------
    // Every case below used to produce an EMPTY table of contents. The book then fell back to
    // its spine, which produced generic chapter names — the "all chapters show as Unknown"
    // complaint.

    @Test
    fun parsesNavDocumentWithUnboundEpubNamespacePrefix() {
        // `epub:type` without a matching xmlns:epub declaration is not well-formed XML, so the
        // strict parse throws. The sanitizer must recover the chapter names from it.
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav epub:type="toc"><ol>
              <li><a href="c1.xhtml">Chapter 1</a></li>
              <li><a href="c2.xhtml">Chapter 2</a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Chapter 1", "Chapter 2"), points.map { it.title })
        assertEquals(listOf("c1.xhtml", "c2.xhtml"), points.map { it.href })
    }

    @Test
    fun parsesNavDocumentWithoutAnyTypeAttribute() {
        // Many EPUB 3 files use a bare <nav> with no epub:type and no role.
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav><ol>
              <li><a href="c1.xhtml">First Chapter</a></li>
              <li><a href="c2.xhtml">Second Chapter</a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(listOf("First Chapter", "Second Chapter"), points.map { it.title })
    }

    @Test
    fun parsesNavDocumentWithExternalDoctypeSubset() {
        val points = EpubNavigationParser.parseNavDocument(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav epub:type="toc"><ol>
              <li><a href="c1.xhtml">Opening</a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Opening"), points.map { it.title })
    }

    @Test
    fun parsesNavDocumentWithHtmlEntitiesInLabels() {
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav epub:type="toc"><ol>
              <li><a href="c1.xhtml">Chapter 1 &amp;mdash; The Beginning</a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(1, points.size)
        assertTrue(
            "label should keep a readable dash, got '${points.first().title}'",
            points.first().title.contains("mdash") || points.first().title.contains("—")
        )
    }

    @Test
    fun parsesNavDocumentWithTitleAttributeOnly() {
        // Some publishers put the chapter name only in the anchor's title attribute.
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav epub:type="toc"><ol>
              <li><a href="c1.xhtml" title="Chapter One The Beginning"></a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Chapter One The Beginning"), points.map { it.title })
    }

    @Test
    fun parsesNavDocumentWithImageAltOnly() {
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav epub:type="toc"><ol>
              <li><a href="c1.xhtml"><img src="i.png" alt="Chapter One"/></a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(listOf("Chapter One"), points.map { it.title })
    }

    @Test
    fun parsesNavDocumentWithSpanOnlyParentItem() {
        // A grouping item whose own label is a <span> and whose children carry the chapters.
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml"><body><nav epub:type="toc"><ol>
              <li><span>Part One</span><ol>
                <li><a href="c1.xhtml">Chapter One</a></li>
              </ol></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        // The parent has no link of its own, but it is still an authored section: it now maps
        // to its first child's target and is preserved with its nesting depth.
        assertEquals(listOf("Part One", "Chapter One"), points.map { it.title })
        assertEquals(listOf(0, 1), points.map { it.depth })
    }

    @Test
    fun parsesNcxWithUnboundNamespacePrefix() {
        val points = EpubNavigationParser.parseNcx(
            """
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" epub:version="2005-1">
              <navMap>
                <navPoint id="n1"><navLabel><text>Chapter One</text></navLabel><content src="c1.xhtml"/></navPoint>
              </navMap>
            </ncx>
            """.trimIndent()
        )

        assertEquals(listOf("Chapter One"), points.map { it.title })
    }

    @Test
    fun fallsBackToRegexWhenDocumentIsUnparseable() {
        // Deliberately broken markup: an unclosed tag and a stray prefix. The regex fallback
        // must still surface the chapter names.
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html><body><nav epub:type="toc"><ol>
              <li><a href="c1.xhtml">Chapter One</a>
              <li><a href="c2.xhtml">Chapter Two</a></li>
            </ol></nav></body>
            """.trimIndent()
        )

        assertEquals(listOf("Chapter One", "Chapter Two"), points.map { it.title })
    }

    @Test
    fun keepsXlinkHrefWhenXlinkNamespaceIsDeclared() {
        // The sanitizer must not strip a properly bound xlink:href — that is a real link target.
        val points = EpubNavigationParser.parseNavDocument(
            """
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:xlink="http://www.w3.org/1999/xlink">
            <body><nav epub:type="toc"><ol>
              <li><a href="c1.xhtml" xlink:href="c1.xhtml">Chapter One</a></li>
            </ol></nav></body></html>
            """.trimIndent()
        )

        assertEquals(listOf("c1.xhtml"), points.map { it.href })
    }
}

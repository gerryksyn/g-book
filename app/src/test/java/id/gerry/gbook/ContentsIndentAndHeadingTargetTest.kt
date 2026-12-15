package id.gerry.gbook

import id.gerry.gbook.ui.reader.contentsIndentDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The table of contents, the single-character headings it points at and the indentation that
 * shows nesting. Fixtures are synthetic markup written for this test; no real book is involved.
 */
class ContentsIndentAndHeadingTargetTest {

    @Test
    fun nestedEntriesGetASubtleIncreasingIndentWhileTopLevelStaysAtTheBasePadding() {
        assertEquals(4, contentsIndentDp(0))
        assertEquals(18, contentsIndentDp(1))
        assertEquals(32, contentsIndentDp(2))
        assertEquals(46, contentsIndentDp(3))
        assertTrue(contentsIndentDp(1) > contentsIndentDp(0))
        // Deep nesting is capped so a long hierarchy cannot push a label off a narrow phone.
        assertEquals(contentsIndentDp(6), contentsIndentDp(7))
        assertEquals(contentsIndentDp(6), contentsIndentDp(99))
        assertEquals(4, contentsIndentDp(-3))
    }

    @Test
    fun navEntriesForSingleCharacterHeadingsResolveToThoseVisibleHeads() {
        val nav = """
            <nav epub:type="toc"><ol>
              <li><a href="body.xhtml#lead-i">I</a></li>
              <li><a href="body.xhtml#lead-v">V</a></li>
              <li><a href="body.xhtml#lead-x">X</a></li>
            </ol></nav>
        """.trimIndent()
        val body = """
            <html><body>
              <h2><a id="lead-i"/>I</h2>
              <p>First body paragraph.</p>
              <h2>V<a id="lead-v"/></h2>
              <p>Second body paragraph.</p>
              <h2><a name="lead-x"></a>X</h2>
              <p>Third body paragraph.</p>
            </body></html>
        """.trimIndent()

        val points = EpubNavigationParser.parseNavDocument(nav)
        val stored = splitParagraphs(normalizeText(EpubText.toText(body)))

        assertEquals(listOf("I", "V", "X"), points.map { it.title })
        val targets = points.map { point ->
            val index = EpubAnchorTargets.paragraphIndex(body, point.href.substringAfter('#'))
            stored[index!!]
        }
        // The title the user taps and the stored block shown after the jump are the same block.
        assertEquals(points.map { it.title }, targets)
    }
}

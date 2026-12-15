package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Single-character headings and the anchors that point at them.
 *
 * Every fixture here is synthetic markup invented for this test. It reproduces the structural
 * shapes found in real EPUB files (a numeral heading inside a book, an anchor before or after
 * the numeral, a named anchor inside a heading) without using any book's text or identifiers.
 */
class SingleCharacterHeadingTest {

    private val page = """
        <html><body>
          <h2><a id="sec-one"/>I</h2>
          <p>First numbered paragraph of the opening book.</p>
          <h2>V<a id="sec-five"/></h2>
          <p>Middle numbered paragraph.</p>
          <h2><a name="sec-ten"></a>X</h2>
          <p>Closing numbered paragraph.</p>
          <h2>1</h2>
          <p>Numeric heading paragraph.</p>
          <h2>A</h2>
          <p>Lettered heading paragraph.</p>
        </body></html>
    """.trimIndent()

    private fun paragraphs(html: String): List<String> =
        splitParagraphs(normalizeText(EpubText.toText(html)))

    @Test
    fun oneCharacterHeadingsSurviveTheParagraphSplitter() {
        val split = paragraphs(page)

        for (numeral in listOf("I", "V", "X", "1", "A")) {
            assertTrue("expected a visible $numeral heading", split.contains(numeral))
        }
        assertEquals(
            listOf("I", "First numbered paragraph of the opening book.", "V"),
            split.take(3)
        )
    }

    @Test
    fun whitespaceOnlyAndEmptyBlocksAreStillDropped() {
        val html = """
            <html><body>
              <h2>I</h2>
              <p></p>
              <p>   </p>
              <div>  </div>
              <p>Body text after the empty blocks.</p>
            </body></html>
        """.trimIndent()

        val split = paragraphs(html)

        assertEquals(listOf("I", "Body text after the empty blocks."), split)
        assertFalse(split.any { it.isBlank() })
    }

    @Test
    fun aHorizontalRuleBecomesTheSceneBreakBlockNotAnEmptyParagraph() {
        val html = """
            <html><body>
              <p>Before the divider.</p>
              <hr/>
              <p>After the divider.</p>
            </body></html>
        """.trimIndent()

        val split = paragraphs(html)

        assertEquals(listOf("Before the divider.", EpubText.SCENE_BREAK_TEXT, "After the divider."), split)
        // The scene break is a semantic block; no blank or empty paragraph is left behind.
        assertFalse(split.drop(1).any { it.isEmpty() })
    }

    @Test
    fun anchorsBeforeDuringAndAfterAHeadingTargetThatSameVisibleBlock() {
        // sec-one: empty marker ahead of the numeral; sec-five: marker after the numeral; sec-ten: named
        // anchor wrapping the numeral. All three must resolve to the heading itself.
        assertEquals(0, EpubAnchorTargets.paragraphIndex(page, "sec-one"))
        assertEquals(2, EpubAnchorTargets.paragraphIndex(page, "sec-five"))
        assertEquals(4, EpubAnchorTargets.paragraphIndex(page, "sec-ten"))
    }

    @Test
    fun anchorResolutionLandsOnTheVisibleHeadingNotTheNextParagraph() {
        val split = paragraphs(page)

        val targets = listOf("sec-one" to "I", "sec-five" to "V", "sec-ten" to "X").map { (anchor, numeral) ->
            val index = EpubAnchorTargets.paragraphIndex(page, anchor)
            split[index!!] to numeral
        }

        assertEquals(listOf("I" to "I", "V" to "V", "X" to "X"), targets)
    }

    @Test
    fun unknownFragmentReturnsNullSoCallersFallBackToTheDocumentStart() {
        assertNull(EpubAnchorTargets.paragraphIndex(page, "missing"))
        assertNull(EpubAnchorTargets.paragraphIndex(page, "   "))
        assertNull(EpubAnchorTargets.paragraphIndex("", "sec-one"))
    }

    @Test
    fun anchorInsideAnInlineSpanBelongsToItsEnclosingHeading() {
        val html = """
            <html><body>
              <p>Lead paragraph before the heading.</p>
              <h2><span class="num"><a id="s1"/>S</span>ection</h2>
              <p>After.</p>
            </body></html>
        """.trimIndent()

        assertEquals(1, EpubAnchorTargets.paragraphIndex(html, "s1"))
        assertEquals("Section", paragraphs(html)[1])
    }

    @Test
    fun anchorsOnWrappingSectionsAndOnParagraphsResolveToThemselves() {
        val html = """
            <html><body>
              <section id="one">
                <p>Opening line.</p>
              </section>
              <p id="two">Second line.</p>
              <h3 id="three">T</h3>
            </body></html>
        """.trimIndent()

        assertEquals(0, EpubAnchorTargets.paragraphIndex(html, "one"))
        assertEquals(1, EpubAnchorTargets.paragraphIndex(html, "two"))
        assertEquals(2, EpubAnchorTargets.paragraphIndex(html, "three"))
    }

    @Test
    fun dataAttributesAndNamespacedIdsDoNotCountAsAnchorMatches() {
        val html = """
            <html><body>
              <p data-id="sec-one">Paragraph carrying only a data attribute.</p>
              <h2 xml:id="x2">II</h2>
            </body></html>
        """.trimIndent()

        // Neither a data-id nor a prefixed id is the plain id sec-one.
        assertNull(EpubAnchorTargets.paragraphIndex(html, "sec-one"))
        assertEquals(1, EpubAnchorTargets.paragraphIndex(html, "x2"))
    }
}

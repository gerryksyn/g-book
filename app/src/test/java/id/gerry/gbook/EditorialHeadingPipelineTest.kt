package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end checks for the heading pipeline on synthetic markup: HTML extraction, #fragment
 * anchor landing and the classifier working together.
 */
class EditorialHeadingPipelineTest {

    private fun extract(html: String): Pair<List<String>, List<ParagraphStyle>> {
        val annotated = EpubText.annotated(html)
        val paragraphs = splitParagraphs(annotated.text)
        val semantics = annotated.semanticsFor(paragraphRanges(annotated.text))
        return paragraphs to paragraphs.indices.map { semantics.styleAt(it) }
    }

    @Test
    fun hgroupOrdinalAndTitleParagraphAreBothHeadingBlocks() {
        val html = """
            <html><body>
              <section id="ch1" epub:type="chapter">
                <hgroup>
                  <h2 epub:type="ordinal">I</h2>
                  <p epub:type="title">The Boy Who Lived</p>
                </hgroup>
                <p>Mr. and Mrs. Dursley of number four, Privet Drive, were proud to say that they were perfectly normal.</p>
              </section>
            </body></html>
        """.trimIndent()
        val (paragraphs, styles) = extract(html)
        assertEquals(
            listOf("I", "The Boy Who Lived", "Mr. and Mrs. Dursley of number four, Privet Drive, were proud to say that they were perfectly normal."),
            paragraphs
        )
        assertEquals(
            listOf(ParagraphStyle.HEADING, ParagraphStyle.HEADING, ParagraphStyle.BODY),
            styles
        )
        val roles = HeadingRoles.classify(
            paragraphs,
            styles,
            listOf(Chapter("I: The Boy Who Lived", 0, 2))
        )
        assertEquals(HeadingRole.EYEBROW, roles.roleAt(0))
        assertEquals(HeadingRole.HEADLINE, roles.roleAt(1))
        assertEquals(HeadingRole.NONE, roles.roleAt(2))
    }

    @Test
    fun headerTitleAndSubtitleParagraphsAreHeadingBlocks() {
        val html = """
            <html><body>
              <header>
                <h2>Chapter 1</h2>
                <p epub:type="subtitle">The Beginning</p>
              </header>
              <p>The first sentence of the story begins here.</p>
            </body></html>
        """.trimIndent()
        val (paragraphs, styles) = extract(html)
        assertEquals(listOf("Chapter 1", "The Beginning", "The first sentence of the story begins here."), paragraphs)
        assertEquals(listOf(ParagraphStyle.HEADING, ParagraphStyle.HEADING, ParagraphStyle.BODY), styles)
        val roles = HeadingRoles.classify(paragraphs, styles, listOf(Chapter("Chapter 1: The Beginning", 0, 2)))
        assertEquals(HeadingRole.EYEBROW, roles.roleAt(0))
        assertEquals(HeadingRole.HEADLINE, roles.roleAt(1))
    }

    @Test
    fun ordinaryTitleTypedParagraphOutsideHgroupStaysBodyText() {
        val html = """
            <html><body>
              <p epub:type="title">Not a heading outside a heading group.</p>
              <p>Second paragraph of prose.</p>
            </body></html>
        """.trimIndent()
        val (paragraphs, styles) = extract(html)
        assertEquals(listOf(ParagraphStyle.BODY, ParagraphStyle.BODY), styles)
        val roles = HeadingRoles.classify(paragraphs, styles, emptyList())
        assertEquals(HeadingRole.NONE, roles.roleAt(0))
        assertEquals(HeadingRole.NONE, roles.roleAt(1))
    }

    @Test
    fun pairedHeadingFollowedByMidChapterSubheadingClassifiesBoth() {
        val html = """
            <html><body>
              <hgroup>
                <h2>I</h2>
                <p>Title Line</p>
              </hgroup>
              <p>Opening prose sentence.</p>
              <h3>A Quiet Interval</h3>
              <p>Section prose sentence.</p>
            </body></html>
        """.trimIndent()
        val (paragraphs, styles) = extract(html)
        val roles = HeadingRoles.classify(paragraphs, styles, listOf(Chapter("I: Title Line", 0, 4)))
        assertEquals(
            listOf(
                HeadingRole.EYEBROW, HeadingRole.HEADLINE, HeadingRole.NONE,
                HeadingRole.SUBHEADING, HeadingRole.NONE
            ),
            paragraphs.indices.map { roles.roleAt(it) }
        )
    }

    @Test
    fun fragmentAnchorOnTheChapterSectionLandsAboveTheEyebrow() {
        val html = """
            <html><body>
              <section id="ch1" epub:type="chapter">
                <hgroup>
                  <h2 epub:type="ordinal">I</h2>
                  <p epub:type="title">Title Line</p>
                </hgroup>
                <p>Opening prose sentence.</p>
              </section>
              <section id="ch2" epub:type="chapter">
                <h2>V</h2>
                <p>Second chapter prose.</p>
              </section>
            </body></html>
        """.trimIndent()
        val (paragraphs, styles) = extract(html)
        val first = EpubAnchorTargets.paragraphIndex(html, "ch1")
        val second = EpubAnchorTargets.paragraphIndex(html, "ch2")
        assertNotNull(first)
        assertNotNull(second)
        assertEquals(0, first)
        assertEquals(3, second)

        val chapters = listOf(
            Chapter("I: Title Line", first!!, second!! - 1),
            Chapter("V", second!!, paragraphs.lastIndex)
        )
        val roles = HeadingRoles.classify(paragraphs, styles, chapters)
        // Both chapter starts open on their first heading block, above any eyebrow.
        for (chapter in chapters) {
            val start = chapter.startParagraph
            assertEquals("chapter ${chapter.title} must start on its heading", start, roles.runStart(start))
            assertTrue(
                "chapter ${chapter.title} must start on an eyebrow or headline",
                roles.roleAt(start) == HeadingRole.EYEBROW || roles.roleAt(start) == HeadingRole.HEADLINE
            )
        }
        assertEquals(HeadingRole.EYEBROW, roles.roleAt(0))
        assertEquals(HeadingRole.HEADLINE, roles.roleAt(1))
        assertEquals(HeadingRole.HEADLINE, roles.roleAt(3))
    }

    @Test
    fun fragmentAnchorOnANumeralHeadingLandsOnThatHeading() {
        val html = """
            <html><body>
              <h2>I</h2>
              <p>First paragraph of prose.</p>
              <h2 id="sec-v">V</h2>
              <p>Second paragraph of prose.</p>
              <h2>X</h2>
              <p>Third paragraph of prose.</p>
            </body></html>
        """.trimIndent()
        val (paragraphs, styles) = extract(html)
        assertEquals(2, EpubAnchorTargets.paragraphIndex(html, "sec-v"))
        val roles = HeadingRoles.classify(
            paragraphs,
            styles,
            listOf(
                Chapter("I", 0, 1),
                Chapter("V", 2, 3),
                Chapter("X", 4, 5)
            )
        )
        assertEquals(
            listOf(
                HeadingRole.HEADLINE, HeadingRole.NONE, HeadingRole.HEADLINE,
                HeadingRole.NONE, HeadingRole.HEADLINE, HeadingRole.NONE
            ),
            paragraphs.indices.map { roles.roleAt(it) }
        )
    }

    @Test
    fun chapterStartAnchoredOnTheTitleParagraphStillOpensAboveTheEyebrow() {
        // An older import anchored the chapter on the title line; the numeral above it is the
        // eyebrow. runStart brings the jump back to the top of the paired heading.
        val paragraphs = listOf("I", "Title Line", "Prose.")
        val styles = listOf(ParagraphStyle.HEADING, ParagraphStyle.BODY, ParagraphStyle.BODY)
        val roles = HeadingRoles.classify(paragraphs, styles, listOf(Chapter("I: Title Line", 1, 2)))
        assertEquals(HeadingRole.EYEBROW, roles.roleAt(0))
        assertEquals(HeadingRole.HEADLINE, roles.roleAt(1))
        assertEquals(0, roles.runStart(1))
    }
}

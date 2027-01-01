package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic fixtures for the universal Editorial Minimal heading classifier.
 *
 * Every paragraph, label and title here is invented for this test. The shapes cover the heading
 * patterns real EPUB files use (paired numeral and title, standalone numerals, combined headings,
 * three-level stacks, mid-chapter subheadings, short dialogue) without any book's text.
 */
class HeadingRolesTest {

    private fun classify(
        paragraphs: List<String>,
        headings: Set<Int> = emptySet(),
        toc: List<Pair<String, Int>> = emptyList()
    ): List<HeadingRole> {
        val styles = paragraphs.indices.map {
            if (it in headings) ParagraphStyle.HEADING else ParagraphStyle.BODY
        }
        val chapters = toc.map { (title, start) -> Chapter(title, start, start) }
        val roles = HeadingRoles.classify(paragraphs, styles, chapters)
        return paragraphs.indices.map { roles.roleAt(it) }
    }

    private fun roleMap(
        paragraphs: List<String>,
        headings: Set<Int> = emptySet(),
        toc: List<Pair<String, Int>> = emptyList()
    ): HeadingRoles {
        val styles = paragraphs.indices.map {
            if (it in headings) ParagraphStyle.HEADING else ParagraphStyle.BODY
        }
        return HeadingRoles.classify(
            paragraphs,
            styles,
            toc.map { (title, start) -> Chapter(title, start, start) }
        )
    }

    @Test
    fun pairedNumeralAndTitleBecomesEyebrowAndHeadline() {
        val roles = classify(
            listOf("I", "The Boy Who Lived", "Prose sentence one.", "Prose sentence two."),
            headings = setOf(0, 1),
            toc = listOf("I: The Boy Who Lived" to 0)
        )
        assertEquals(
            listOf(HeadingRole.EYEBROW, HeadingRole.HEADLINE, HeadingRole.NONE, HeadingRole.NONE),
            roles
        )
    }

    @Test
    fun everyPairedLabelShapeBecomesEyebrowPlusHeadline() {
        val pairs = listOf(
            "Chapter 1" to "A Beginning",
            "CHAPTER IV" to "The Storm",
            "1" to "Introduction",
            "Book II" to "The Journey",
            "Letter 1" to "To a Friend"
        )
        pairs.forEach { (label, title) ->
            val roles = classify(
                listOf(label, title, "Prose sentence."),
                headings = setOf(0, 1),
                toc = listOf("$label: $title" to 0)
            )
            assertEquals("label=$label", HeadingRole.EYEBROW, roles[0])
            assertEquals("title=$title", HeadingRole.HEADLINE, roles[1])
            assertEquals(HeadingRole.NONE, roles[2])
        }
    }

    @Test
    fun standaloneNumeralsAndLabelsArePromotedToHeadline() {
        val labels = listOf(
            "I", "V", "X", "II", "Chapter 3", "Prologue", "Epilogue", "Preface",
            "Introduction", "Appendix", "Appendix B", "Part One"
        )
        labels.forEach { label ->
            val withToc = classify(
                listOf(label, "Prose sentence follows."),
                headings = setOf(0),
                toc = listOf(label to 0)
            )
            assertEquals("toc label=$label", listOf(HeadingRole.HEADLINE, HeadingRole.NONE), withToc)

            val withoutToc = classify(
                listOf(label, "Prose sentence follows."),
                headings = setOf(0)
            )
            assertEquals("plain label=$label", listOf(HeadingRole.HEADLINE, HeadingRole.NONE), withoutToc)
        }
    }

    @Test
    fun standaloneSingleCharacterHeadingsGetTheChapterRule() {
        val roles = roleMap(
            listOf("I", "First paragraph.", "V", "Second paragraph.", "X", "Third paragraph."),
            headings = setOf(0, 2, 4)
        )
        for (index in listOf(0, 2, 4)) {
            assertEquals(HeadingRole.HEADLINE, roles.roleAt(index))
            assertTrue("heading $index should draw the hairline", roles.hasChapterRule(index))
        }
        assertFalse(roles.hasChapterRule(1))
    }

    @Test
    fun combinedSingleBlockHeadingsAreHeadlinesWithoutBreakingTheSentence() {
        val combined = listOf(
            "Chapter 1: The Beginning",
            "I. The Beginning",
            "12 — The Final Clue",
            "CHAPTER IV. The Storm"
        )
        combined.forEach { heading ->
            val roles = classify(
                listOf(heading, "The opening sentence of the chapter."),
                headings = setOf(0),
                toc = listOf(heading to 0)
            )
            assertEquals(heading, listOf(HeadingRole.HEADLINE, HeadingRole.NONE), roles)
        }
    }

    @Test
    fun titleWithAColonButNoLabelStaysASingleHeadline() {
        val roles = classify(
            listOf("The Beginning: A Novel", "Prose sentence."),
            headings = setOf(0),
            toc = listOf("The Beginning: A Novel" to 0)
        )
        assertEquals(listOf(HeadingRole.HEADLINE, HeadingRole.NONE), roles)
    }

    @Test
    fun threeLevelStackDrawsExactlyOneHairlineBelowTheFinalBlock() {
        val paragraphs = listOf("PART I", "Chapter 1", "The Beginning", "Prose sentence.")
        val roles = roleMap(paragraphs, headings = setOf(0, 1, 2))
        assertEquals(
            listOf(HeadingRole.EYEBROW, HeadingRole.EYEBROW, HeadingRole.HEADLINE, HeadingRole.NONE),
            paragraphs.indices.map { roles.roleAt(it) }
        )
        val hairlines = paragraphs.indices.count { roles.hasChapterRule(it) }
        assertEquals(1, hairlines)
        assertTrue(roles.hasChapterRule(2))
    }

    @Test
    fun midChapterH3IsASubheadingWithoutAHairline() {
        val paragraphs = listOf("Chapter 1", "Opening prose.", "The Storm", "Later prose.")
        val roles = roleMap(paragraphs, headings = setOf(0, 2), toc = listOf("Chapter 1" to 0))
        assertEquals(
            listOf(HeadingRole.HEADLINE, HeadingRole.NONE, HeadingRole.SUBHEADING, HeadingRole.NONE),
            paragraphs.indices.map { roles.roleAt(it) }
        )
        assertFalse(roles.hasChapterRule(2))
    }

    @Test
    fun shortDialogueAndProseAreNeverMisclassified() {
        val paragraphs = listOf(
            "Chapter 1",
            "\"Yes.\"",
            "\"Come in.\"",
            "Yes",
            "It was a quiet morning in the valley.",
            "He said nothing more."
        )
        val roles = classify(paragraphs, headings = setOf(0), toc = listOf("Chapter 1" to 0))
        assertEquals(
            listOf(
                HeadingRole.HEADLINE, HeadingRole.NONE, HeadingRole.NONE,
                HeadingRole.NONE, HeadingRole.NONE, HeadingRole.NONE
            ),
            roles
        )
    }

    @Test
    fun shortDialogueAfterALabelHeadingIsNotPromotedWithoutATocMatch() {
        val roles = classify(
            listOf("I", "Yes", "Come in.", "The rest of the story."),
            headings = setOf(0),
            toc = listOf("I" to 0)
        )
        assertEquals(
            listOf(HeadingRole.HEADLINE, HeadingRole.NONE, HeadingRole.NONE, HeadingRole.NONE),
            roles
        )
    }

    @Test
    fun existingLibraryPromotesAnHgroupTitleStoredAsBodyText() {
        // Older imports stored the <p epub:type="title"> line as BODY. The TOC says "I: Title".
        val paragraphs = listOf("I", "The Boy Who Lived", "Prose sentence.")
        val roles = classify(
            paragraphs,
            headings = setOf(0),
            toc = listOf("I: The Boy Who Lived" to 0)
        )
        assertEquals(
            listOf(HeadingRole.EYEBROW, HeadingRole.HEADLINE, HeadingRole.NONE),
            roles
        )
    }

    @Test
    fun existingLibraryPromotesWhenTheTocAnchorSitsOnTheTitleParagraph() {
        val paragraphs = listOf("I", "The Boy Who Lived", "Prose sentence.")
        val roles = classify(
            paragraphs,
            headings = setOf(0),
            toc = listOf("I: The Boy Who Lived" to 1)
        )
        assertEquals(
            listOf(HeadingRole.EYEBROW, HeadingRole.HEADLINE, HeadingRole.NONE),
            roles
        )
    }

    @Test
    fun existingLibraryPromotesWhenTheTocNamesOnlyTheTitle() {
        val paragraphs = listOf("Chapter 1", "The Beginning", "Prose sentence.")
        val roles = classify(
            paragraphs,
            headings = setOf(0),
            toc = listOf("The Beginning" to 0)
        )
        assertEquals(
            listOf(HeadingRole.EYEBROW, HeadingRole.HEADLINE, HeadingRole.NONE),
            roles
        )
    }

    @Test
    fun tocTargetedShortTitleBlockStoredAsBodyBecomesHeadline() {
        val roles = classify(
            listOf("Prologue", "Prose sentence."),
            headings = emptySet(),
            toc = listOf("Prologue" to 0)
        )
        assertEquals(listOf(HeadingRole.HEADLINE, HeadingRole.NONE), roles)
    }

    @Test
    fun normalProseAndUnrelatedTocTitlesAreNeverPromoted() {
        val paragraphs = listOf(
            "Chapter 1",
            "It was a bright cold day in April, and the clocks were striking thirteen.",
            "He was born in a small town and never left it."
        )
        val roles = classify(
            paragraphs,
            headings = setOf(0),
            toc = listOf("Chapter 1: The Beginning" to 0)
        )
        assertEquals(
            listOf(HeadingRole.HEADLINE, HeadingRole.NONE, HeadingRole.NONE),
            roles
        )
    }

    @Test
    fun aBookWithoutATocTreatsHeadingsAsChapterLevel() {
        val paragraphs = listOf("The Beginning", "Prose.", "Another Title", "More prose.")
        val roles = classify(paragraphs, headings = setOf(0, 2))
        assertEquals(
            listOf(HeadingRole.HEADLINE, HeadingRole.NONE, HeadingRole.HEADLINE, HeadingRole.NONE),
            roles
        )
    }

    @Test
    fun eyebrowBelongsToTheChapterItsHeadlineStarts() {
        val roles = roleMap(
            listOf("I", "The Boy Who Lived", "Prose."),
            headings = setOf(0, 1),
            toc = listOf("I: The Boy Who Lived" to 0)
        )
        assertEquals(1, roles.chapterParagraph(0))
        assertEquals(1, roles.chapterParagraph(1))
        assertEquals(2, roles.chapterParagraph(2))
    }

    @Test
    fun runStartLandsAboveAPairedEyebrow() {
        val roles = roleMap(
            listOf("Prose.", "I", "The Boy Who Lived", "More prose."),
            headings = setOf(1, 2)
        )
        assertEquals(1, roles.runStart(2))
        assertEquals(1, roles.runStart(1))
        assertEquals(3, roles.runStart(3))
        assertEquals(0, roles.runStart(0))
    }

    @Test
    fun indexGuardsTolerateEmptyAndOutOfRangeInput() {
        val empty = HeadingRoles.classify(emptyList(), emptyList(), emptyList())
        assertEquals(0, empty.size)
        assertEquals(HeadingRole.NONE, empty.roleAt(0))
        assertEquals(0, empty.runStart(0))
        assertEquals(0, empty.chapterParagraph(0))

        val roles = roleMap(listOf("Chapter 1", "Prose."), headings = setOf(0))
        assertEquals(HeadingRole.NONE, roles.roleAt(-1))
        assertEquals(HeadingRole.NONE, roles.roleAt(99))
        assertEquals(1, roles.runStart(99))
        assertEquals(99, roles.chapterParagraph(99))
    }

    @Test
    fun stylesShorterThanParagraphsAreTolerated() {
        val roles = HeadingRoles.classify(
            listOf("Chapter 1", "Prose."),
            listOf(ParagraphStyle.HEADING),
            emptyList()
        )
        assertEquals(HeadingRole.HEADLINE, roles.roleAt(0))
        assertEquals(HeadingRole.NONE, roles.roleAt(1))
    }
}

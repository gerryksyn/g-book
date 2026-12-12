package id.gerry.gbook.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reading page splits a paragraph into one line per sentence, and the voice speaks one
 * sentence per utterance. A wrong split is therefore visible twice: a line containing nothing but
 * "Dr." and a voice that pauses in the middle of a name.
 */
class TextSentencesTest {

    private fun split(text: String): List<String> =
        TextSentences.ranges(text).map { text.substring(it.first, it.last + 1) }

    @Test
    fun honorificsDoNotEndASentence() {
        assertEquals(
            listOf(
                "Dr. Smith arrived at nine.",
                "Mrs. Hale was already there.",
                "Prof. Aditi spoke first.",
                "Mr. and Ms. Bell left early."
            ),
            split(
                "Dr. Smith arrived at nine. Mrs. Hale was already there. " +
                    "Prof. Aditi spoke first. Mr. and Ms. Bell left early."
            )
        )
    }

    @Test
    fun mrsMacauleyStaysInOneSentence() {
        assertEquals(
            listOf(
                "Mrs. Macauley was waiting in the hall.",
                "She held a letter."
            ),
            split("Mrs. Macauley was waiting in the hall. She held a letter.")
        )
        assertEquals(
            listOf("Dr. Mrs. Macauley arrived.", "Nobody spoke."),
            split("Dr. Mrs. Macauley arrived. Nobody spoke.")
        )
    }

    @Test
    fun initialsStayWithTheNameTheyBelongTo() {
        assertEquals(
            listOf("J. K. Rowling wrote the foreword.", "It was three pages long."),
            split("J. K. Rowling wrote the foreword. It was three pages long.")
        )
    }

    @Test
    fun dottedAcronymsAndAbbreviationsAreNotSentenceEnds() {
        assertEquals(
            listOf(
                "The U.S. Army arrived.",
                "They carried pens, paper, etc. and left.",
                "Use the short form, e.g. this one.",
                "The value, i.e. the total, was wrong."
            ),
            split(
                "The U.S. Army arrived. They carried pens, paper, etc. and left. " +
                    "Use the short form, e.g. this one. The value, i.e. the total, was wrong."
            )
        )
    }

    @Test
    fun indonesianProseUsesTheSameBoundaries() {
        assertEquals(
            listOf("Dr. Siti masuk.", "Dia membawa buku."),
            split("Dr. Siti masuk. Dia membawa buku.")
        )
        assertEquals(
            listOf("Prof. Bakri berkata, e.g. seperti ini.", "Semua setuju."),
            split("Prof. Bakri berkata, e.g. seperti ini. Semua setuju.")
        )
    }

    @Test
    fun decimalsAndVersionNumbersAreNotSentenceEnds() {
        assertEquals(
            listOf("Pi is 3.14 to two places.", "The build is v1.2 now."),
            split("Pi is 3.14 to two places. The build is v1.2 now.")
        )
    }

    @Test
    fun aTitlePeriodIsKeptWhenItEndsTheParagraph() {
        assertEquals(listOf("Dr."), split("Dr."))
        assertEquals(listOf("St. Ives"), split("St. Ives"))
    }

    @Test
    fun anEllipsisEndsTheLineWhenANewThoughtFollows() {
        assertEquals(listOf("Wait...", "What did you say?"), split("Wait... What did you say?"))
        // The Unicode ellipsis is a pause inside one sentence to BreakIterator, which is fine:
        // speech still renders it as a short pause through forSpeech().
        assertEquals(listOf("I thought… Then I stopped."), split("I thought… Then I stopped."))
        // A pause inside one sentence stays inside that sentence.
        assertEquals(listOf("I waited… then he spoke."), split("I waited… then he spoke."))
    }

    @Test
    fun closingQuotesStayWithTheirSentence() {
        assertEquals(
            listOf("\"Go.\"", "He left without a word."),
            split("\"Go.\" He left without a word.")
        )
        assertEquals(
            listOf("‘Not now.’", "She turned away."),
            split("‘Not now.’ She turned away.")
        )
    }

    @Test
    fun questionAndExclamationMarksEndSentences() {
        assertEquals(
            listOf("Really?!", "I could not believe it."),
            split("Really?! I could not believe it.")
        )
    }

    @Test
    fun aParagraphWithoutTerminalPunctuationIsOneSentence() {
        assertEquals(listOf("Chapter One"), split("Chapter One"))
        assertEquals(emptyList<String>(), split("   "))
    }

    @Test
    fun rangesAreOrderedNonOverlappingAndCoverTheText() {
        val paragraph = "Dr. Smith spoke. Then Mrs. Hale left... Nobody followed. Fine."
        val ranges = TextSentences.ranges(paragraph)

        assertEquals(4, ranges.size)
        ranges.zipWithNext { first, second -> assertTrue(first.last < second.first) }
        for (range in ranges) {
            val slice = paragraph.substring(range.first, range.last + 1)
            assertEquals(slice, slice.trim())
        }
        // Every non-whitespace character belongs to exactly one sentence.
        val covered = BooleanArray(paragraph.length)
        ranges.forEach { range -> for (i in range) covered[i] = true }
        paragraph.forEachIndexed { index, char ->
            if (!char.isWhitespace()) assertTrue("offset $index is not covered", covered[index])
        }
    }

    @Test
    fun speechTextTurnsAnEllipsisIntoAPause() {
        assertEquals("Wait", TextSentences.forSpeech("Wait…"))
        assertEquals("I thought, maybe we should go.", TextSentences.forSpeech("I thought... maybe we should go."))
        assertEquals("Then it ended", TextSentences.forSpeech("Then it ended...."))
    }

    @Test
    fun speechTextDropsFragmentsThatCannotBeSpoken() {
        assertEquals("", TextSentences.forSpeech("…"))
        assertEquals("", TextSentences.forSpeech("***"))
        assertEquals("", TextSentences.forSpeech("—"))
        assertEquals("He said nothing.", TextSentences.forSpeech("  He said nothing.  "))
    }

    @Test
    fun visibleTextIsNeverRewritten() {
        val paragraph = "I waited… then he spoke. Fine."
        // Splitting reports offsets into the original text; the characters are untouched.
        val rebuilt = TextSentences.ranges(paragraph).joinToString("") { range ->
            paragraph.substring(range.first, range.last + 1)
        }
        assertEquals("I waited… then he spoke.Fine.", rebuilt)
    }

    @Test
    fun anEmbeddedLineBreakDoesNotSplitAnAbbreviation() {
        assertEquals(
            listOf("Mrs.\nMacauley was waiting.", "She held a letter."),
            split("Mrs.\nMacauley was waiting. She held a letter.")
        )
        assertEquals(
            listOf("Dr.\r\nSiti arrived.", "Dia membawa buku."),
            split("Dr.\r\nSiti arrived. Dia membawa buku.")
        )
    }

    @Test
    fun nonBreakingSpacesAndEntitiesDoNotSplitAnAbbreviation() {
        assertEquals(
            listOf("Mrs.\u00A0Macauley was waiting.", "She held a letter."),
            split("Mrs.\u00A0Macauley was waiting. She held a letter.")
        )
        assertEquals(
            listOf("Prof.&nbsp;Bakri berkata.", "Semua setuju."),
            split("Prof.&nbsp;Bakri berkata. Semua setuju.")
        )
    }

    @Test
    fun inlineHtmlWhitespaceDoesNotSplitAnAbbreviation() {
        assertEquals(
            listOf("Mrs.<br>Macauley was waiting.", "She held a letter."),
            split("Mrs.<br>Macauley was waiting. She held a letter.")
        )
        assertEquals(
            listOf("Mr.<span> Hale left.", "Nobody followed."),
            split("Mr.<span> Hale left.</span> Nobody followed.")
        )
    }

    @Test
    fun smartQuotesKeepTheAbbreviatedNameWithItsSentence() {
        assertEquals(
            listOf("“Mrs. Macauley was waiting.”", "She held a letter."),
            split("“Mrs. Macauley was waiting.” She held a letter.")
        )
    }

    @Test
    fun normalizedOffsetsStillPointAtTheOriginalCharacters() {
        val paragraph = "Mrs.\nMacauley\u00A0left. She stayed."
        val ranges = TextSentences.ranges(paragraph)

        assertEquals(2, ranges.size)
        assertEquals("Mrs.\nMacauley\u00A0left.", paragraph.substring(ranges[0]))
        assertEquals("She stayed.", paragraph.substring(ranges[1]))
        assertTrue(ranges[0].last < ranges[1].first)
    }

    @Test
    fun speechTextStripsResidualMarkupAndEntities() {
        assertEquals("Mrs. Macauley left", TextSentences.forSpeech("Mrs.<br>Macauley&nbsp;left…"))
        assertEquals(
            "Dr. Siti masuk.",
            TextSentences.forSpeech("Dr.\u00A0Siti masuk.")
        )
    }

    @Test
    fun aLeadingFigureLabelStaysWithItsDescription() {
        val cases = listOf(
            "9. Poster dramatizing the prisoners, 1910.",
            "(2) A second view of the same room.",
            "1.2. A detail of the binding.",
            "IV. A Roman numbered plate.",
            "Fig. 2.1: A diagram of the press.",
            "Plate IV. A full page plate.",
            "Gambar 1: Ilustrasi pertama.",
            "Map 3 - The route taken."
        )
        cases.forEach { caption ->
            assertEquals("caption must stay one sentence: $caption", listOf(caption), split(caption))
        }
    }

    @Test
    fun aNumberInsideProseStillEndsItsSentence() {
        assertEquals(
            listOf("The committee met in 1910.", "Nine members attended."),
            split("The committee met in 1910. Nine members attended.")
        )
    }
}

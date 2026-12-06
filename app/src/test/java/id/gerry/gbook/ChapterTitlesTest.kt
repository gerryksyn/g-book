package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterTitlesTest {

    @Test
    fun recognisesMeaninglessLabels() {
        listOf(
            "", "   ", "1", "001", "12:30", "2.4.1", "iv", "XX",
            "chapter_01", "ch01", "d3f8a9c1", "1234567890", "page_9"
        ).forEach { label ->
            assertTrue("expected placeholder: $label", ChapterTitles.isPlaceholder(label))
        }
    }

    @Test
    fun keepsAuthoredNames() {
        listOf(
            "The Silent Patient", "Chapter 10: The End", "Part Two: A Journey",
            "1. What the River Said", "Epilogue", "CHAPTER ONE"
        ).forEach { label ->
            assertFalse("expected real title: $label", ChapterTitles.isPlaceholder(label))
        }
    }

    @Test
    fun normalisesBareNumbersAndIdsToChapterNumbers() {
        assertEquals("Chapter 4", ChapterTitles.normalize("4", 3))
        assertEquals("Chapter 4", ChapterTitles.normalize("chapter_03", 3))
        assertEquals("Chapter 4", ChapterTitles.normalize("   ", 3))
        assertEquals("Chapter 4", ChapterTitles.normalize("d3f8a9c1", 3))
        assertEquals("Chapter 4", ChapterTitles.normalize("2.4.1", 3))
    }

    @Test
    fun normalisesAbbreviationsAndShouting() {
        assertEquals("Chapter 7", ChapterTitles.normalize("Ch. 7", 0))
        assertEquals("Chapter 7", ChapterTitles.normalize("CH VII", 0))
        assertEquals("The Old House", ChapterTitles.normalize("THE OLD HOUSE", 0))
        assertEquals("Chapter 10: The End", ChapterTitles.normalize("Chapter 10: The End", 9))
    }

    @Test
    fun pickerDropsOnlyTheAddedChapterPrefix() {
        // Display-only: the stored title keeps its prefix for backup/restore matching.
        assertEquals("10: The End", ChapterTitles.menuTitle("Chapter 10: The End", 9))
        assertEquals("3", ChapterTitles.menuTitle("Chapter 3", 9))
        assertEquals("The Beginning", ChapterTitles.menuTitle("The Beginning", 0))
        assertEquals("4", ChapterTitles.menuTitle("chapter_04", 3))
        assertEquals("Alicia Berenson’s Diary", ChapterTitles.menuTitle("Alicia Berenson&#x2019;s Diary", 0))
        // The catalogue title itself is unaffected.
        assertEquals("Chapter 3", ChapterTitles.normalize("Chapter 3", 9))
    }

    @Test
    fun stripsMarkupAndTrailingPunctuation() {
        assertEquals("A Quiet Place", ChapterTitles.clean("A <i>Quiet</i> Place :"))
        assertEquals("The Road", ChapterTitles.normalize("  The   Road — ", 0))
    }

    @Test
    fun decodesEntitiesLeftInNavLabels() {
        assertEquals("Alicia Berenson’s Diary", ChapterTitles.clean("Alicia Berenson&#x2019;s Diary"))
        assertEquals("Tom & Jerry", ChapterTitles.clean("Tom &amp; Jerry"))
        assertEquals("One — Two", ChapterTitles.clean("One &#8212; Two"))
    }
}

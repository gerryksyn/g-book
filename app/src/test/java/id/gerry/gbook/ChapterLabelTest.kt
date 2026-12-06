package id.gerry.gbook

import id.gerry.gbook.ui.reader.compactChapterLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The media notification shows chapter names, not sequential indexes. Front matter makes an
 * index unreliable, and the reader, Stats and share cards all show the authored title.
 */
class ChapterLabelTest {

    @Test
    fun keepsTheAuthoredChapterTitle() {
        assertEquals("Chapter 10", compactChapterLabel("Chapter 10", 10))
        assertEquals("Chapter 10: The End", compactChapterLabel("Chapter 10: The End", 10))
        assertEquals("Part Two", compactChapterLabel("Part Two", 2))
        assertEquals("Beginning", compactChapterLabel("Beginning", 1))
    }

    @Test
    fun decodesEntitiesAndTrimsWhitespace() {
        assertEquals("Alicia Berenson’s Diary", compactChapterLabel("  Alicia Berenson&#x2019;s Diary ", 67))
    }

    @Test
    fun neverInventsANumericLabel() {
        listOf("Chapter 1", "chapter 2", "CH 3", "Chap. 4", "Part One", "10")
            .forEach { label ->
                assertEquals("unexpected label from '$label'", label, compactChapterLabel(label, 1))
            }
    }

    @Test
    fun fallsBackWhenThereIsNoTitle() {
        assertEquals("Reading", compactChapterLabel("", 7))
        assertEquals("Reading", compactChapterLabel("   ", 7))
    }
}

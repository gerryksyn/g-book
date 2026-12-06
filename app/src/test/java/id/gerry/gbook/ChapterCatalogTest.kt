package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterCatalogTest {

    private fun chapter(title: String, start: Int, depth: Int = 0, id: String = "") =
        Chapter(title, start, start + 9, depth, id)

    @Test
    fun repeatedAnchorsForOneChapterBecomeOneChapter() {
        val raw = listOf(
            chapter("Cover", 0),
            chapter("Title Page", 1),
            chapter("Chapter One", 2, id = "first"),
            chapter("Chapter One", 2, id = "duplicate"),
            chapter("chapter one", 3, id = "case-variant"),
            chapter("Chapter Two", 12, id = "second")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(listOf("Chapter One", "Chapter Two"), map.labels)
        assertEquals(2, map.count)
        assertEquals(listOf("first", "second"), map.navigationIds)
    }

    @Test
    fun nestedAuthoredEntriesStillCountTowardsTheTotal() {
        val raw = mutableListOf(
            chapter("Part One", 0, 0, "part1"),
            chapter("Part Two", 200, 0, "part2")
        )
        repeat(24) { index -> raw += chapter("Chapter ${index + 1}", index * 8 + 1, 1, "ch$index") }

        val map = ChapterCatalog.build(raw, 400)

        assertEquals(26, map.count)
        assertEquals("Part One", map.title(0))
        assertEquals("Chapter 24", map.title(24))
    }

    @Test
    fun aBookWithoutAnAuthoredTocIsOneChapter() {
        val map = ChapterCatalog.build(emptyList(), 300)

        assertEquals(1, map.count)
        assertEquals("Beginning", map.title(0))
        assertEquals(0, map.start(0))
    }

    @Test
    fun boundariesComeOnlyFromSurvivingChapters() {
        val raw = listOf(
            chapter("Chapter One", 2, id = "a"),
            chapter("Chapter One", 2, id = "b"),
            chapter("Chapter Two", 12, id = "c"),
            chapter("Chapter Three", 22, id = "d")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(3, map.count)
        assertEquals(11, map.endExclusive(0, 40) - 1)
        assertEquals(21, map.endExclusive(1, 40) - 1)
    }

    @Test
    fun nearDuplicatesAtTheSameTargetKeepTheDescriptiveTitle() {
        val raw = listOf(
            chapter("Chapter Thirteen: Alicia", 120, id = "ch13-full"),
            chapter("Chapter Thirteen", 124, id = "ch13-short"),
            chapter("Chapter Fourteen", 130, id = "ch14")
        )
        val map = ChapterCatalog.build(raw, 200)

        assertEquals(listOf("Chapter Thirteen: Alicia", "Chapter Fourteen"), map.labels)
        assertEquals("ch13-full", map.navigationId(0))
        assertEquals(2, map.count)
    }

    @Test
    fun numericPrefixesDoNotMergeDifferentChapters() {
        val raw = listOf(
            chapter("Chapter 1", 0, id = "one"),
            chapter("Chapter 10", 80, id = "ten"),
            chapter("Chapter 11", 160, id = "eleven")
        )
        assertEquals(3, ChapterCatalog.build(raw, 240).count)
    }

    @Test
    fun frontAndBackMatterAreNotCountedAsStoryChapters() {
        val raw = listOf(
            chapter("Cover", 0),
            chapter("Cover Page", 0),
            chapter("Title Page", 1),
            chapter("Copyright", 2),
            chapter("Dedication", 3),
            chapter("Table of Contents", 4),
            chapter("Introduction", 5),
            chapter("Acknowledgments", 6),
            chapter("Chapter One", 7, id = "one"),
            chapter("Chapter Two", 17, id = "two"),
            chapter("About the Author", 27)
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(listOf("Chapter One", "Chapter Two"), map.labels)
        assertEquals(2, map.count)
    }

    @Test
    fun repeatedCallsReuseTheSameCatalog() {
        val raw = listOf(chapter("Chapter One", 0), chapter("Chapter Two", 10))
        val first = ChapterCatalog.build(raw, 30)
        val second = ChapterCatalog.build(raw, 30)

        assertEquals(true, first === second)
    }

    @Test
    fun normalizedTitlesAreWhatEverySurfaceReads() {
        val raw = listOf(
            chapter("chapter_01", 0, id = "a"),
            chapter("Alicia Berenson&#x2019;s Diary", 10, id = "b")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals("Chapter 1", map.title(0))
        assertEquals("Alicia Berenson’s Diary", map.title(1))
    }
}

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
    fun technicalFrontAndBackMatterAreNotCountedAsChapters() {
        val raw = listOf(
            chapter("Cover", 0),
            chapter("Cover Page", 0),
            chapter("Title Page", 1),
            chapter("Copyright", 2),
            chapter("Dedication", 3),
            chapter("Table of Contents", 4),
            chapter("Introduction", 5, id = "intro"),
            chapter("Acknowledgments", 6),
            chapter("Chapter One", 7, id = "one"),
            chapter("Chapter Two", 17, id = "two"),
            chapter("Index", 25),
            chapter("About the Author", 27)
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(listOf("Introduction", "Chapter One", "Chapter Two"), map.labels)
        assertEquals(3, map.count)
        assertEquals(listOf("intro", "one", "two"), map.navigationIds)
    }

    @Test
    fun readableFrontAndBackSectionsAreChapters() {
        val raw = listOf(
            chapter("Preface", 0, id = "preface"),
            chapter("Foreword to the Second Edition", 2, id = "foreword"),
            chapter("Introduction: A Personal History", 4, id = "intro"),
            chapter("Prologue", 6, id = "prologue"),
            chapter("Chapter One", 8, id = "one"),
            chapter("Interlude", 18, id = "interlude"),
            chapter("Epilogue", 20, id = "epilogue"),
            chapter("Afterword", 22, id = "afterword"),
            chapter("Appendix A: The Letters", 24, id = "appendix"),
            chapter("Author's Note", 26, id = "note")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(10, map.count)
        assertEquals(
            listOf(
                "Preface", "Foreword to the Second Edition", "Introduction: A Personal History",
                "Prologue", "Chapter One", "Interlude", "Epilogue", "Afterword",
                "Appendix A: The Letters", "Author's Note"
            ),
            map.labels
        )
    }

    @Test
    fun everyPartKeepsItsOwnChaptersWhenNumberingRestarts() {
        // The Silent Patient shape: each part restarts at "Chapter One". Deduplicating titles
        // across the whole TOC deleted every part after the first.
        val raw = listOf(
            chapter("Part One", 0, depth = 0, id = "p1"),
            chapter("Chapter One", 2, depth = 1, id = "p1c1"),
            chapter("Chapter Two", 10, depth = 1, id = "p1c2"),
            chapter("Chapter Three", 18, depth = 1, id = "p1c3"),
            chapter("Part Two", 26, depth = 0, id = "p2"),
            chapter("Chapter One", 28, depth = 1, id = "p2c1"),
            chapter("Chapter Two", 36, depth = 1, id = "p2c2"),
            chapter("Chapter Three", 44, depth = 1, id = "p2c3")
        )
        val map = ChapterCatalog.build(raw, 60)

        assertEquals(8, map.count)
        assertEquals(
            listOf(
                "Part One", "Chapter One", "Chapter Two", "Chapter Three",
                "Part Two", "Chapter One", "Chapter Two", "Chapter Three"
            ),
            map.labels
        )
        assertEquals(
            listOf("p1", "p1c1", "p1c2", "p1c3", "p2", "p2c1", "p2c2", "p2c3"),
            map.navigationIds
        )
        // Each entry still owns its own span of the book.
        assertEquals(28, map.start(5))
        assertEquals(35, map.endExclusive(5, 60) - 1)
    }

    @Test
    fun partsMarkedOnlyByTheirHeadingAlsoSeparateRestartedChapters() {
        // A flat TOC: every entry at depth 0, parts marked only by the word "Part".
        val raw = listOf(
            chapter("Part One", 0, id = "part1"),
            chapter("Chapter 1", 2, id = "a1"),
            chapter("Chapter 2", 10, id = "a2"),
            chapter("Part Two", 20, id = "part2"),
            chapter("Chapter 1", 22, id = "b1"),
            chapter("Chapter 2", 30, id = "b2")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(6, map.count)
        assertEquals(listOf("a1", "a2", "b1", "b2"), map.navigationIds.filter { it.length == 2 })
    }

    @Test
    fun aRepeatedTitleInsideOnePartIsStillOneChapter() {
        // Same part, so this is the publisher repeating one chapter, not a new part starting.
        val raw = listOf(
            chapter("Part One", 0, id = "p1"),
            chapter("Chapter One", 2, depth = 1, id = "a"),
            chapter("Chapter One", 3, depth = 1, id = "b"),
            chapter("Chapter Two", 12, depth = 1, id = "c")
        )
        val map = ChapterCatalog.build(raw, 30)

        assertEquals(listOf("Part One", "Chapter One", "Chapter Two"), map.labels)
    }

    @Test
    fun chapterTitlesDoNotMergeAcrossParts() {
        val raw = listOf(
            chapter("Part One", 0, id = "p1"),
            chapter("Chapter Thirteen: Alicia", 2, depth = 1, id = "a"),
            chapter("Part Two", 20, id = "p2"),
            chapter("Chapter Thirteen", 22, depth = 1, id = "b")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(4, map.count)
        assertEquals("Chapter Thirteen", map.title(3))
    }

    @Test
    fun consecutivePartHeadingsAreFoldedButTheirChaptersSurvive() {
        // Some EPUBs emit a wrapper nav entry with the same name as the part it contains.
        val raw = listOf(
            chapter("Part One", 0, depth = 0, id = "p1"),
            chapter("Part One", 0, depth = 1, id = "p1-wrapper"),
            chapter("Chapter One", 2, depth = 2, id = "a"),
            chapter("Chapter Two", 10, depth = 2, id = "b"),
            chapter("Part Two", 20, depth = 0, id = "p2"),
            chapter("Chapter One", 22, depth = 1, id = "c")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(
            listOf("Part One", "Chapter One", "Chapter Two", "Part Two", "Chapter One"),
            map.labels
        )
        assertEquals(1, map.depth(1)) // lifted out of the discarded wrapper level
        assertEquals(
            listOf("p1", "a", "b", "p2", "c"),
            map.navigationIds
        )
    }

    @Test
    fun sameDepthPartCopiesWithDifferentAnchorsAreAlsoFolded() {
        val raw = listOf(
            chapter("PART ONE", 0, id = "first"),
            chapter("Part One", 1, id = "copy"),
            chapter("Chapter One", 2, depth = 1, id = "a"),
            chapter("Chapter Two", 12, depth = 1, id = "b")
        )
        val map = ChapterCatalog.build(raw, 30)

        assertEquals(listOf("Part One", "Chapter One", "Chapter Two"), map.labels)
        assertEquals(listOf("first", "a", "b"), map.navigationIds)
    }

    @Test
    fun aPartNameThatReturnsLaterIsStillANewDivision() {
        val raw = listOf(
            chapter("Part One", 0, id = "p1"),
            chapter("Chapter One", 2, depth = 1, id = "a"),
            chapter("Part Two", 10, id = "p2"),
            chapter("Chapter One", 12, depth = 1, id = "b"),
            chapter("Part One", 20, id = "p3"),
            chapter("Chapter One", 22, depth = 1, id = "c")
        )
        val map = ChapterCatalog.build(raw, 40)

        assertEquals(6, map.count)
        assertEquals(listOf("p1", "a", "p2", "b", "p3", "c"), map.navigationIds)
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

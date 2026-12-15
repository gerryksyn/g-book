package id.gerry.gbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Character-weighted progress tests using only synthetic paragraph strings. */
class WeightedReadingProgressTest {

    private fun book(weights: String, count: Int = weights.split(',').size) = Book(
        id = "synthetic",
        title = "Synthetic",
        author = "Tester",
        format = "EPUB",
        textPath = "unused",
        coverPath = null,
        paragraphCount = count,
        charWeights = weights,
        chapters = listOf(Chapter("Body", 0, count - 1))
    )

    @Test
    fun tinyFrontmatterNeverJumpsThePercentage() {
        // A 40 character cover and a 100 character colophon around real reading text.
        val b = book("40,50000,100")
        val atCover = readingProgress(b, currentParagraph = 0)
        val atBody = readingProgress(b, currentParagraph = 1)

        assertEquals(0, atCover.percent)
        assertEquals(0f, atCover.fraction, 0.0001f)
        assertEquals(0, atBody.percent)
        assertTrue(atBody.fraction < 0.01f)
    }

    @Test
    fun longChapterAdvancesSmoothlyInsideOneBlock() {
        val b = book("40,1000,100")
        val steps = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { fraction ->
            readingProgress(b, currentParagraph = 1, scrollFraction = fraction).fraction
        }

        assertTrue(steps.zipWithNext().all { (a, c) -> c > a })
        // At the top of the big block the 40-character frontmatter is all that has been read.
        assertEquals(40f / 1140f, steps.first(), 0.001f)
        assertTrue(steps.last() > 0.9f)
    }

    @Test
    fun unevenChaptersAreWeightedByRealCharactersNotTocCount() {
        val b = book("40,50000,100")
        val early = readingProgress(b, currentParagraph = 1, scrollFraction = 0.1f)
        val late = readingProgress(b, currentParagraph = 1, scrollFraction = 0.9f)

        assertTrue(late.fraction > early.fraction)
        assertTrue(late.percent > early.percent)
        // Half of a 50,000 character chapter is almost half the book, not one third.
        val half = readingProgress(b, currentParagraph = 1, scrollFraction = 0.5f)
        assertTrue(half.fraction in 0.45f..0.55f)
    }

    @Test
    fun firstBlockTopIsZeroAndLastBlockBottomIsOneHundred() {
        val b = book("120,880")
        assertEquals(0, readingProgress(b, currentParagraph = 0, scrollFraction = 0f).percent)
        val end = readingProgress(b, currentParagraph = 1, scrollFraction = 1f)
        assertEquals(100, end.percent)
        assertEquals(1f, end.fraction, 0.0001f)
    }

    @Test
    fun shortFinalChapterStillCompletesAtItsBottom() {
        val b = book("5000,10")
        val before = readingProgress(b, currentParagraph = 1, scrollFraction = 0f)
        val after = readingProgress(b, currentParagraph = 1, scrollFraction = 1f)

        assertTrue(after.percent >= before.percent)
        assertEquals(100, after.percent)
    }

    @Test
    fun imageOnlyFallbackNeverDividesByZero() {
        val weights = ReadingWeights.fromCounts(intArrayOf(0, 0, 0))
        val b = book("0,0,0")
        val middle = readingProgress(b, currentParagraph = 1, scrollFraction = 0.5f)

        assertTrue(middle.fraction.isFinite())
        assertTrue(middle.fraction in 0f..1f)
        assertEquals(0.5f, weights.fractionAt(1, 0.5f), 0.001f)
        assertEquals(1f, weights.fractionAt(2, 1f), 0.001f)
    }

    @Test
    fun legacyBookWithoutWeightsKeepsSpineInterpolation() {
        val b = book("", 4).copy(
            charWeights = "",
            chapters = listOf(
                Chapter("A", 0, 1),
                Chapter("B", 2, 3)
            )
        )
        val first = readingProgress(b, currentParagraph = 0)
        val second = readingProgress(b, currentParagraph = 2)

        assertEquals(0, first.percent)
        assertEquals(50, second.percent)
    }

    @Test
    fun reindexingPreservesPositionRatingReviewAndFinishedStatus() {
        val saved = book("40,50000,100").copy(
            currentParagraph = 42,
            currentSentence = 7,
            paragraphScrollOffset = 123,
            finished = true,
            category = BookCategory.Finished,
            rating = 4.5f,
            review = "A stored review",
            savedQuote = "A stored quote",
            currentChapterId = "old:2"
        )
        val reindexed = saved.copy(
            chapters = listOf(Chapter("Book One", 0, 40), Chapter("Book Two", 41, 99)),
            charWeights = ReadingWeights.encode(ReadingWeights.fromText("alpha".repeat(8))),
            paragraphCount = 3,
            currentChapterId = null
        )

        assertEquals(42, reindexed.currentParagraph)
        assertEquals(7, reindexed.currentSentence)
        assertEquals(123, reindexed.paragraphScrollOffset)
        assertTrue(reindexed.finished)
        assertEquals(BookCategory.Finished, reindexed.category)
        assertEquals(4.5f, reindexed.rating)
        assertEquals("A stored review", reindexed.review)
        assertEquals("A stored quote", reindexed.savedQuote)
        assertTrue(bookIsComplete(reindexed))
    }

    @Test
    fun restoredBackupKeepsWeightsWhenTocEntryCountChanges() {
        val destination = File(System.getProperty("java.io.tmpdir"), "gbook-weight-restore")
        val original = book("40,50000,100").copy(
            currentParagraph = 1,
            rating = 5f,
            finished = false,
            category = BookCategory.CurrentlyReading
        )
        val restored = restoredBooks(
            listOf(original.copy(chapters = listOf(Chapter("Only Section", 0, 2)))),
            destination
        ).single()

        assertEquals("40,50000,100", restored.charWeights)
        assertEquals(1, restored.currentParagraph)
        assertEquals(5f, restored.rating)
        assertFalse(restored.finished)
        assertEquals(BookCategory.CurrentlyReading, restored.category)
    }
}

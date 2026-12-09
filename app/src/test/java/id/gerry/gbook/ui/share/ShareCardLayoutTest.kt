package id.gerry.gbook.ui.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure layout rules for the larger story cards and the dynamic Finished-card review block.
 * The canvas renderer and the Compose preview both consume these numbers, so the exported PNG
 * and what the reader sees before sharing cannot drift apart.
 */
class ShareCardLayoutTest {

    @Test
    fun allThreeCardsShareWideSafeMargins() {
        val quote = storyCardFrame(StoryCardKind.Quote)
        val progress = storyCardFrame(StoryCardKind.Progress)
        val finished = storyCardFrame(StoryCardKind.Finished)

        listOf(quote, progress, finished).forEach { frame ->
            assertEquals(48f, frame.left, 0f)
            assertEquals(1032f, frame.right, 0f)
            assertEquals(984f, frame.width, 0f)
            assertEquals(1856f, frame.bottomLimit, 0f)
            // Wider than the old 936px progress card and 972px quote card.
            assertTrue(frame.width > 972f)
        }
        assertEquals(264f, quote.top, 0f)
        assertEquals(320f, progress.top, 0f)
        assertEquals(progress.top, finished.top, 0f)
        // 64px below the card, clear of the story UI.
        assertTrue(ShareCanvasHeight - quote.bottomLimit >= 64f)
    }

    @Test
    fun shortMediumAndLongReviewsStepDownInSize() {
        val short = reviewLayout(12)
        val medium = reviewLayout(45)
        val long = reviewLayout(400)

        assertEquals(ReviewLength.Short, short.length)
        assertEquals(ReviewLength.Medium, medium.length)
        assertEquals(ReviewLength.Long, long.length)
        assertTrue(short.textSize > medium.textSize)
        assertTrue(medium.textSize > long.textSize)
        assertTrue(short.labelGap < long.labelGap)
        assertTrue(short.labelToBody < long.labelToBody)
    }

    @Test
    fun longReviewBlockGrowsButStaysInsideTheAvailableHeight() {
        val short = reviewLayout(12)
        val long = reviewLayout(400)

        assertTrue(long.estimatedLines > short.estimatedLines)
        assertTrue(longBlockHeight(long) > longBlockHeight(short))
        assertTrue(longBlockHeight(long) <= ReviewAvailableHeight)
        assertTrue(long.maxLines >= long.estimatedLines)
    }

    @Test
    fun aTightHeightBudgetStillProducesAFittingReview() {
        val plan = reviewLayout(300, availableHeight = 180f)

        assertTrue(plan.estimatedLines * plan.lineHeight <= 180f + 0.01f)
        assertEquals(24f, plan.textSize, 0f)
    }

    @Test
    fun blankReviewsAreCountedAsZeroWords() {
        assertEquals(0, reviewWordCount(null))
        assertEquals(0, reviewWordCount("   \n  "))
        assertEquals(4, reviewWordCount("  a  small   note here "))
    }

    private fun longBlockHeight(plan: ReviewLayout): Float =
        plan.labelGap + plan.estimatedLines * plan.lineHeight + plan.floor
}

package id.gerry.gbook.ui.library

import androidx.compose.ui.graphics.Color
import id.gerry.gbook.MaxRating
import id.gerry.gbook.ratingCardScore
import id.gerry.gbook.MinRating
import id.gerry.gbook.ratingReadout
import id.gerry.gbook.ratingScore
import id.gerry.gbook.snapRating
import id.gerry.gbook.ui.theme.RatingStarEmpty
import id.gerry.gbook.ui.theme.RatingStarGold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Half-star contract shared by persistence, the rating control and the share card. */
class RatingTest {

    @Test
    fun ratingsSnapToHalfStars() {
        assertEquals(0.5f, snapRating(0.4f))
        assertEquals(0.5f, snapRating(0.6f))
        assertEquals(1.0f, snapRating(1.0f))
        assertEquals(4.5f, snapRating(4.4f))
        assertEquals(4.5f, snapRating(4.6f))
        assertEquals(5.0f, snapRating(5.0f))
        listOf(MinRating, 1f, 1.5f, 2f, 2.5f, 3f, 3.5f, 4f, 4.5f, MaxRating).forEach {
            assertEquals(it, snapRating(it))
        }
    }

    @Test
    fun ratingsAreClampedAndUnratedValuesBecomeNull() {
        assertEquals(MaxRating, snapRating(9.7f))
        assertEquals(MinRating, snapRating(0.1f))
        assertNull(snapRating(0f))
        assertNull(snapRating(-3f))
        assertNull(snapRating(null))
        assertNull(snapRating(Float.NaN))
        assertNull(snapRating(Float.POSITIVE_INFINITY))
    }

    @Test
    fun scoresUseOneLocaleFreeDecimal() {
        assertEquals("0.5", ratingScore(0.5f))
        assertEquals("4.5", ratingScore(4.5f))
        assertEquals("5", ratingScore(5f))
        assertEquals("4.5 / 5", ratingReadout(4.5f))
        assertEquals("5 / 5", ratingReadout(9f))
        assertNull(ratingScore(null))
        assertNull(ratingReadout(null))
    }

    @Test
    fun theShareCardScoreAlwaysShowsTheOutOfFiveDenominator() {
        assertEquals("4/5", ratingCardScore(4f))
        assertEquals("4.5/5", ratingCardScore(4.5f))
        assertEquals("5/5", ratingCardScore(5f))
        assertEquals("0.5/5", ratingCardScore(0.4f))
        // A corrupt value is snapped before it is formatted.
        assertEquals("5/5", ratingCardScore(9.7f))
        assertNull(ratingCardScore(null))
        assertNull(ratingCardScore(0f))
    }

    @Test
    fun tappingEitherHalfOfAStarPicksTheRightIncrement() {
        val width = 250f // 50px per star
        assertEquals(0.5f, ratingFromOffset(0f, width))
        assertEquals(0.5f, ratingFromOffset(24f, width))
        assertEquals(1.0f, ratingFromOffset(25f, width))
        assertEquals(1.0f, ratingFromOffset(49f, width))
        assertEquals(1.5f, ratingFromOffset(50f, width))
        assertEquals(4.5f, ratingFromOffset(224f, width))
        assertEquals(5.0f, ratingFromOffset(249f, width))
        assertEquals(5.0f, ratingFromOffset(1000f, width))
        assertEquals(0.5f, ratingFromOffset(-20f, width))
        assertNull(ratingFromOffset(10f, 0f))
    }

    @Test
    fun aHapticFiresOnlyWhenTheSnappedValueActuallyChanges() {
        // A drag can deliver many pointer events inside one half-star cell. Only the first one
        // may buzz; the rest must be filtered before they reach the haptic API.
        assertEquals(null, ratingChange(4.5f, 4.5f))
        assertEquals(null, ratingChange(null, null))
        assertEquals(4.5f, ratingChange(null, 4.5f))
        assertEquals(4.5f, ratingChange(4f, 4.5f))
        assertEquals(5f, ratingChange(4.5f, 5f))

        val width = 250f
        var last: Float? = null
        var haptics = 0
        (0..width.toInt()).forEach { x ->
            val candidate = ratingFromOffset(x.toFloat(), width)
            ratingChange(last, candidate)?.let { changed ->
                last = changed
                haptics++
            }
        }
        // Ten half-star values across the row, never more than one pulse per cell.
        assertEquals(10, haptics)
        assertEquals(5f, last)
    }

    @Test
    fun theStarColoursMatchTheAmoledSpec() {
        assertEquals(Color(0xFFF5C451), RatingStarGold)
        assertEquals(Color(0xFF3E3A47), RatingStarEmpty)
    }

    @Test
    fun everyDraggablePositionIsAValidHalfStar() {
        val width = 260f
        (0..width.toInt() step 7).forEach { x ->
            val rating = ratingFromOffset(x.toFloat(), width)
            assertTrue("invalid rating at $x: $rating", rating != null)
            assertTrue("out of range at $x", rating!! in MinRating..MaxRating)
            assertEquals(rating, snapRating(rating))
        }
    }
}

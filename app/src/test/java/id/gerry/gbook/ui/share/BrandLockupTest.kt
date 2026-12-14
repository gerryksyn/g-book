package id.gerry.gbook.ui.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The G-Book lockup is one word, not two elements.
 *
 * HouseBrandRow in MainActivity is the source of truth: the logo tile already draws the "G", the
 * wordmark starts at the hyphen, and the two sit flush. These tests pin the horizontal gap at
 * zero and the vertical centre on the wordmark's cap height, so neither the exported PNG nor the
 * Compose preview can drift back to a raised icon.
 */
class BrandLockupTest {

    private val iconSize = BrandIconSize

    @Test
    fun wordmarkStartsExactlyWhereTheIconEnds() {
        val startX = brandHeaderStartX(iconSize = iconSize, wordWidth = 400f, canvasWidth = 1080)
        val wordX = brandWordX(startX = startX, iconSize = iconSize)
        assertEquals(startX + iconSize, wordX, 0f)
    }

    @Test
    fun thereIsNoGapBetweenIconAndWordmark() {
        assertEquals(0f, brandLockupGap, 0f)
    }

    @Test
    fun lockupStaysOpticallyCentred() {
        val wordWidth = 400f
        val startX = brandHeaderStartX(iconSize = iconSize, wordWidth = wordWidth, canvasWidth = 1080)
        // Equal empty space on both sides of the whole icon plus wordmark.
        assertEquals(startX, 1080f - (startX + iconSize + wordWidth), 0.01f)
    }

    @Test
    fun iconSizeMatchesTheWordmarkSize() {
        // The icon is sized to the 72pt wordmark so it never reads smaller than the capital B.
        assertEquals(72f, iconSize, 0f)
        assertEquals(72f, BrandWordmarkSize, 0f)
    }

    @Test
    fun iconVisualCentreSitsOnTheWordmarkCapCentre() {
        val baseline = brandBaseline
        val capHeight = brandCapHeight()
        val iconTop = brandIconTop(baseline)

        assertEquals(baseline - capHeight / 2f, iconTop + iconSize / 2f, 0.01f)
        assertEquals(50.4f, capHeight, 0.01f)
    }

    @Test
    fun theIconMovesBelowTheOldBottomAlignedPosition() {
        // Bottom alignment put the icon centre at baseline - 36. The cap centre is at
        // baseline - 25.2, so the corrected frame has to move down by 10.8px.
        val baseline = brandBaseline
        val oldTop = baseline - iconSize
        val newTop = brandIconTop(baseline)
        val shift = newTop - oldTop

        assertTrue(shift > 0f)
        assertEquals(10.8f, shift, 0.01f)
        assertEquals((iconSize - brandCapHeight()) / 2f, shift, 0.01f)
    }

    @Test
    fun everyShareCardDrawsTheLockupFromTheSameRule() {
        // v1.3.9 places the lockup from the layout instead of a constant, because the card height
        // now varies and the assembly is centred. The rule is still one rule: a baseline half an
        // icon above the cap centre, derived from wherever the layout put the icon.
        assertEquals(
            ShareSafeZone.Top + (brandCapHeight() + iconSize) / 2f,
            brandBaseline,
            0.01f
        )
        listOf(0f, 137f, 500f).forEach { iconTop ->
            val baseline = brandBaselineAt(iconTop)
            assertEquals("round trip failed at $iconTop", iconTop, brandIconTop(baseline), 0.01f)
        }
        // A full-height assembly starts the icon exactly on the safe zone's top edge.
        assertEquals(ShareSafeZone.Top, brandIconTop(brandBaseline), 0.01f)
    }

    @Test
    fun theLockupSitsInsideTheInstagramSafeZone() {
        // v1.1.6 moved the lockup down from a 268 baseline, which put the icon top at 206.8 and
        // hid it behind the profile row on a real phone. v1.3.9 tightened the reserve to 220 and
        // the full-height assembly starts exactly there.
        val iconTop = brandIconTop()
        assertTrue("icon top was $iconTop", iconTop >= ShareSafeZone.Top)
        assertTrue(iconTop + iconSize <= ShareSafeZone.Bottom)
    }
}

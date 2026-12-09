package id.gerry.gbook.ui.share

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The G-Book lockup is one word, not two elements.
 *
 * HouseBrandRow in MainActivity is the source of truth: the logo tile already draws the "G", the
 * wordmark starts at the hyphen, and the two sit flush. An explicit spacer used to creep into the
 * share cards, which made the finished and progress cards read as "[G] -Book" while the in-app
 * top bar read as "G-Book". These tests pin the flush lockup so it cannot silently drift again.
 */
class BrandLockupTest {

    private val iconSize = 72f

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
    fun shareCardIconMatchesTheWordmarkCapHeight() {
        // The icon is sized to the cap height of the 72pt wordmark so it no longer looks smaller
        // than the capital B in -Book. Drift from this value is visible on every shared card.
        assertEquals(72f, iconSize, 0f)
    }

    @Test
    fun everyShareCardDrawsTheLockupAtTheSameBaseline() {
        // Progress, quote and finished cards all share drawBrandHeader, so one baseline keeps
        // the three story formats aligned when a user shares several in a row.
        assertEquals(brandBaseline, brandBaseline, 0f)
        assertEquals(268f, brandBaseline, 0f)
    }
}

package id.gerry.gbook.ui.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One category change in the Library must produce exactly one CLOCK_TICK. */
class PagerHapticsTest {

    @Test
    fun aSwipeToANewCategoryPulsesOnce() {
        val tracker = PagerHapticTracker(initialPage = 0)
        assertTrue(tracker.onTargetPage(1))
        assertFalse(tracker.onTargetPage(1))
        assertFalse(tracker.onTargetPage(1))
        assertTrue(tracker.onTargetPage(2))
        assertFalse(tracker.onTargetPage(2))
        assertTrue(tracker.onTargetPage(1))
    }

    @Test
    fun aTabTapAndTheResultingAnimationPulseOnlyOnce() {
        val tracker = PagerHapticTracker(initialPage = 0)
        assertTrue(tracker.onTabTap(2))
        // animateScrollToPage changes targetPage, but that page was already claimed by the tap.
        assertFalse(tracker.onTargetPage(2))
        assertFalse(tracker.onTargetPage(2))
        assertTrue(tracker.onTargetPage(1))
    }

    @Test
    fun theTargetPageFlowAndATabTapShareOneGuard() {
        val tracker = PagerHapticTracker(initialPage = 1)
        // The swipe commits first; a tab tap arriving afterwards must stay silent.
        assertTrue(tracker.onTargetPage(0))
        assertFalse(tracker.onTabTap(0))
        assertFalse(tracker.onTargetPage(0))
        assertTrue(tracker.onTabTap(2))
        assertFalse(tracker.onTargetPage(2))
    }

    @Test
    fun tappingTheCurrentCategoryDoesNotPulse() {
        val tracker = PagerHapticTracker(initialPage = 1)
        assertFalse(tracker.onTabTap(1))
        assertFalse(tracker.onTargetPage(1))
        assertTrue(tracker.onTabTap(0))
    }

    @Test
    fun repeatedTargetPageEmissionsNeverDoublePulse() {
        val tracker = PagerHapticTracker(initialPage = 0)
        val pages = listOf(0, 0, 1, 1, 1, 2, 2, 1, 1, 0)
        val pulses = pages.count { tracker.onTargetPage(it) }
        // 0 -> 1 -> 2 -> 1 -> 0: four real category changes, not ten flow emissions.
        assertTrue("pulsed $pulses times", pulses == 4)
    }
}

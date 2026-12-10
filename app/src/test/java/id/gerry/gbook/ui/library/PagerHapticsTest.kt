package id.gerry.gbook.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One category change in the Library must produce exactly one CLOCK_TICK. */
class PagerHapticsTest {

    /** A clock the test moves by hand, so the cooldown never depends on wall time. */
    private class FakeClock(var now: Long = 0L) : () -> Long {
        override fun invoke(): Long = now
        fun advance(ms: Long) {
            now += ms
        }
    }

    private fun tracker(
        initialPage: Int,
        clock: FakeClock = FakeClock()
    ) = PagerHapticTracker(
        initialPage = initialPage,
        cooldownMillis = PagerHapticTracker.DefaultCooldownMillis,
        nowMillis = clock
    )

    @Test
    fun aSwipeToANewCategoryPulsesOnce() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 0, clock = clock)

        assertTrue(tracker.onPage(1))
        clock.advance(500)
        assertTrue(tracker.onPage(2))
        clock.advance(500)
        assertTrue(tracker.onPage(1))
    }

    @Test
    fun repeatedEmissionsOfTheSamePageNeverDoublePulse() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 0, clock = clock)

        val pages = listOf(0, 0, 1, 1, 1, 2, 2, 1, 1, 0)
        val pulses = pages.count {
            clock.advance(500)
            tracker.onPage(it)
        }

        // 0 -> 1 -> 2 -> 1 -> 0: four real category changes, not ten emissions.
        assertEquals(4, pulses)
    }

    @Test
    fun aJitterAroundTheHalfwayPointPulsesOnlyOnce() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 0, clock = clock)

        // The finger sits on the midpoint and the pager bounces 0 -> 1 -> 0 -> 1 within a few frames.
        val pulses = listOf(1, 0, 1, 0, 1).count {
            clock.advance(8)
            tracker.onPage(it)
        }

        assertEquals("a jitter must buzz once, not five times", 1, pulses)
        // The gesture ended on page 1, which is the page the one pulse already announced.
        clock.advance(500)
        assertFalse(tracker.onPage(1))
        assertFalse(tracker.onTabTap(1))
    }

    @Test
    fun aDroppedPageStillTicksOnceAfterTheCooldown() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 0, clock = clock)

        assertTrue(tracker.onPage(1))
        clock.advance(20)
        // Page 2 arrives inside the cooldown, so it is settled but its pulse is dropped.
        assertFalse(tracker.onPage(2))
        clock.advance(500)
        // Nothing new happened for page 2, so it stays silent rather than buzzing late.
        assertFalse(tracker.onPage(2))
        // A later deliberate move still ticks normally.
        assertTrue(tracker.onPage(0))
    }

    @Test
    fun aSecondPulseInsideTheCooldownWindowIsDropped() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 0, clock = clock)

        assertTrue(tracker.onPage(1))
        clock.advance(PagerHapticTracker.DefaultCooldownMillis - 1)
        // Inside the window the page is settled silently and its pulse is spent.
        assertFalse("inside the window", tracker.onPage(2))
        clock.advance(1)
        assertFalse("a dropped pulse does not fire late", tracker.onPage(2))
        // One millisecond past the window a genuinely new page ticks as normal.
        assertTrue("the window has passed", tracker.onPage(0))
    }

    @Test
    fun theFirstPulseIsNeverTreatedAsBeingInACooldown() {
        val clock = FakeClock(now = Long.MIN_VALUE + 1)
        val tracker = tracker(initialPage = 0, clock = clock)

        assertTrue(tracker.onPage(1))
    }

    @Test
    fun aTabTapAndTheResultingAnimationPulseOnlyOnce() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 0, clock = clock)

        assertTrue(tracker.onTabTap(2))
        // animateScrollToPage moves currentPage through 1 to 2; the tap already claimed it.
        clock.advance(60)
        assertFalse(tracker.onPage(1))
        clock.advance(60)
        assertFalse(tracker.onPage(2))
        clock.advance(500)
        assertFalse(tracker.onPage(2))
    }

    @Test
    fun thePageFlowAndATabTapShareOneGuard() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 1, clock = clock)

        // The swipe commits first; a tab tap arriving afterwards must stay silent.
        assertTrue(tracker.onPage(0))
        assertFalse(tracker.onTabTap(0))
        clock.advance(500)
        assertTrue(tracker.onTabTap(2))
        assertFalse(tracker.onPage(2))
    }

    @Test
    fun tappingTheCurrentCategoryDoesNotPulse() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 1, clock = clock)

        assertFalse(tracker.onTabTap(1))
        assertFalse(tracker.onPage(1))
        assertTrue(tracker.onTabTap(0))
    }

    @Test
    fun deliberateSwipesFarApartAlwaysPulse() {
        val clock = FakeClock()
        val tracker = tracker(initialPage = 0, clock = clock)

        // 0 -> 1 -> 2 -> 1 -> 0 with a human pause between each: every one should be felt.
        listOf(1, 2, 1, 0).forEach { page ->
            clock.advance(400)
            assertTrue("page $page", tracker.onPage(page))
        }
    }
}

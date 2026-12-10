package id.gerry.gbook.ui.library

/**
 * Single gatekeeper for Library category haptics.
 *
 * A swipe is observed through `pagerState.currentPage` and a tab tap through its click callback.
 * Both paths call this one object, so a single category change can only ever produce one pulse.
 *
 * Three rules make that hold in practice:
 *
 * 1. **One settled page.** A page is remembered as settled the first time it is seen. Every later
 *    event for that page is ignored, which covers the `currentPage` emission that follows a tab
 *    tap's animation and any repeated emission of an unchanged page.
 * 2. **A cooldown.** Around the halfway point a pager can report `0 -> 1 -> 0 -> 1` inside a few
 *    frames while the finger is still deciding. `currentPage` makes that far less likely than
 *    `targetPage` did, but it is still possible. A pulse that would land within
 *    [cooldownMillis] of the previous one is dropped, so a jitter cannot buzz twice.
 * 3. **A dropped page stays owed.** Dropping a pulse does not consume it. If the pager later
 *    settles on a page whose pulse was dropped, the next event for that page fires once the
 *    cooldown has passed, so the user still feels one tick for the category they ended up on.
 *
 * The clock is injected as a `() -> Long` so the cooldown can be unit tested without waiting.
 * This class has no Compose or Android dependency on purpose.
 */
internal class PagerHapticTracker(
    initialPage: Int,
    private val cooldownMillis: Long = DefaultCooldownMillis,
    private val nowMillis: () -> Long = { System.currentTimeMillis() }
) {

    /** The last page the pager settled on, shared by swipes and tab taps. */
    private var settledPage: Int = initialPage

    /** The page whose pulse was accepted, so re-emissions of it stay silent. */
    private var pulsedPage: Int = initialPage

    /** When the last accepted pulse happened, or [NeverPulsed] before the first one. */
    private var lastPulseAt: Long = NeverPulsed

    /** Called when the pager's visible page changes during a swipe. */
    fun onPage(page: Int): Boolean = claim(page)

    /** Called when a category tab is tapped. */
    fun onTabTap(page: Int): Boolean = claim(page)

    /**
     * Returns true only when this event should fire the `CLOCK_TICK`.
     *
     * A page inside the cooldown window is recorded as settled but left owed, so the pulse the
     * user already felt stands for the jitter and the final page can still tick exactly once.
     */
    private fun claim(page: Int): Boolean {
        if (page == settledPage) return false
        settledPage = page
        if (page == pulsedPage) return false
        val now = nowMillis()
        if (lastPulseAt != NeverPulsed && now - lastPulseAt < cooldownMillis) return false
        pulsedPage = page
        lastPulseAt = now
        return true
    }

    internal companion object {
        /** Long enough to swallow a jitter, far shorter than any deliberate second swipe. */
        const val DefaultCooldownMillis = 100L

        /** Sentinel so the first pulse is never treated as being inside a cooldown. */
        private const val NeverPulsed = Long.MIN_VALUE
    }
}

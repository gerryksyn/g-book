package id.gerry.gbook.ui.library

/**
 * Single source of truth for Library category haptics.
 *
 * A swipe is observed through `pagerState.targetPage` and a tab tap through its click callback.
 * Both used to call `performHapticFeedback` directly, with two separate guards, which is how one
 * category change could buzz twice when the tap's animation also moved `targetPage`. Routing both
 * events through one object and one `lastPage` value makes a double pulse impossible: whichever
 * event claims a page first wins, and every later event for that page is ignored.
 *
 * The class has no Compose or Android dependencies so the transition rules can be unit tested.
 */
internal class PagerHapticTracker(initialPage: Int) {

    /** The last page we already pulsed for. One value, shared by swipes and taps. */
    private var lastPage: Int = initialPage

    /** Called when the pager's target page changes during a swipe. */
    fun onTargetPage(page: Int): Boolean = claim(page)

    /** Called when a category tab is tapped. */
    fun onTabTap(page: Int): Boolean = claim(page)

    /**
     * Returns true only for the first event that actually moves to a different category.
     * Repeated flow emissions for the same page, and a tap followed by the resulting animation,
     * both return false.
     */
    private fun claim(page: Int): Boolean {
        if (page == lastPage) return false
        lastPage = page
        return true
    }
}

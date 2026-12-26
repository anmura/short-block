package io.github.anmura.shortblock

/**
 * Decides when to switch Instagram's home feed from "For you" to "Following": once,
 * soon after the user comes back to Instagram from somewhere else. If they switch
 * back to "For you" themselves, it is left alone until the next visit.
 */
class FollowingTabSwitcher(
    private val awayMs: Long = 2000,
    private val tryMs: Long = 5000,
) {
    private var instagramInFront = false
    private var leftInstagramAt = Long.MIN_VALUE / 2
    private var tryUntil = 0L
    private var scrolledToTop = false

    /** Called with the package of the window in front. */
    fun onWindowInFront(packageName: String, now: Long) {
        if (packageName == INSTAGRAM_PACKAGE) {
            if (!instagramInFront && now - leftInstagramAt >= awayMs) {
                tryUntil = now + tryMs
                scrolledToTop = false
            }
            instagramInFront = true
        } else if (instagramInFront) {
            instagramInFront = false
            leftInstagramAt = now
        }
    }

    /** Whether to look for the tab now; the feed may take a moment to appear. */
    fun shouldSwitch(now: Long): Boolean = now < tryUntil

    /**
     * Instagram reopens the feed where it was left, and the bar with the tabs hides while
     * the feed is scrolled down. Returns true once per visit: time to scroll to the top.
     */
    fun takeScrollToTop(): Boolean {
        if (scrolledToTop) return false
        scrolledToTop = true
        return true
    }

    /** The tab was pressed or is already selected. */
    fun onDone() {
        tryUntil = 0L
    }
}

package io.github.anmura.shortblock

import org.junit.Assert.assertEquals
import org.junit.Test

class FollowingTabSwitcherTest {

    private val switcher = FollowingTabSwitcher(awayMs = 2000, tryMs = 5000)

    @Test
    fun `first visit switches the feed`() {
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 1000)

        assertEquals(true, switcher.shouldSwitch(now = 2000))
        assertEquals(false, switcher.shouldSwitch(now = 7000))
    }

    @Test
    fun `switches only once per visit`() {
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 1000)
        switcher.onDone()
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 1500)

        assertEquals(false, switcher.shouldSwitch(now = 1600))
    }

    @Test
    fun `coming back after a while switches again`() {
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 1000)
        switcher.onDone()
        switcher.onWindowInFront("com.android.launcher", now = 2000)
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 10_000)

        assertEquals(true, switcher.shouldSwitch(now = 10_100))
    }

    @Test
    fun `a short look at another window does not switch again`() {
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 1000)
        switcher.onDone()
        switcher.onWindowInFront("com.android.systemui", now = 2000)
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 3000)

        assertEquals(false, switcher.shouldSwitch(now = 3100))
    }

    @Test
    fun `feed is scrolled to the top once per visit`() {
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 1000)
        assertEquals(true, switcher.takeScrollToTop())
        assertEquals(false, switcher.takeScrollToTop())

        switcher.onWindowInFront("com.android.launcher", now = 2000)
        switcher.onWindowInFront(INSTAGRAM_PACKAGE, now = 5000)
        assertEquals(true, switcher.takeScrollToTop())
    }
}

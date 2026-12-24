package io.github.anmura.shortblock

import org.junit.Assert.assertEquals
import org.junit.Test

class FollowingTabLabelTest {

    @Test
    fun `tab names count`() {
        assertEquals(true, FeedReader.isFollowingTabLabel("Following"))
        assertEquals(true, FeedReader.isFollowingTabLabel("Подписки"))
        assertEquals(true, FeedReader.isFollowingTabLabel("Following, tab 2 of 2"))
        assertEquals(true, FeedReader.isFollowingTabLabel("following tab"))
    }

    @Test
    fun `buttons and other texts do not count`() {
        assertEquals(false, FeedReader.isFollowingTabLabel("Following noofy.dog"))
        assertEquals(false, FeedReader.isFollowingTabLabel("13 following"))
        assertEquals(false, FeedReader.isFollowingTabLabel(null))
    }
}

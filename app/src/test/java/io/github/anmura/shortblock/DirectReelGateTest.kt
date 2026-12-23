package io.github.anmura.shortblock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectReelGateTest {

    private val chat = screen("direct_thread_toolbar", "row_thread_composer_edittext")
    private val feed = screen(*Array(20) { "row_feed_item_$it" })
    private val transition = screen("action_bar")

    @Test
    fun `reel opened from the feed is not allowed`() {
        val gate = DirectReelGate()
        gate.onOtherScreen(feed)

        assertFalse(gate.allowsReel(reel("meme.page"), now = 0))
    }

    @Test
    fun `reel opened from a chat is allowed until another author appears`() {
        val gate = DirectReelGate()
        gate.onOtherScreen(chat)
        gate.onOtherScreen(transition)

        assertTrue(gate.allowsReel(reel(author = null), now = 0))
        assertTrue(gate.allowsReel(reel("meme.page"), now = 100))
        assertTrue(gate.allowsReel(reel("meme.page"), now = 5000))
        assertFalse(gate.allowsReel(reel("another.page"), now = 6000))
    }

    @Test
    fun `scrolling the reel pager counts as a swipe after the grace period`() {
        val gate = DirectReelGate()
        gate.onOtherScreen(chat)
        gate.allowsReel(reel("meme.page"), now = 0)

        assertFalse(gate.isSwipeToNextReel(now = 500))
        assertTrue(gate.isSwipeToNextReel(now = 3000))
    }

    @Test
    fun `after a block the next reel from the same chat is allowed again`() {
        val gate = DirectReelGate()
        gate.onOtherScreen(chat)
        gate.allowsReel(reel("meme.page"), now = 0)

        gate.onReelBlocked()
        gate.onOtherScreen(chat)

        assertTrue(gate.allowsReel(reel("another.page"), now = 10_000))
    }

    @Test
    fun `leaving the chat for another screen cancels the permission`() {
        val gate = DirectReelGate()
        gate.onOtherScreen(chat)
        gate.onOtherScreen(feed)

        assertFalse(gate.allowsReel(reel("meme.page"), now = 0))
        assertFalse(gate.isSwipeToNextReel(now = 10_000))
    }

    private fun screen(vararg ids: String) = ScreenSnapshot(INSTAGRAM_PACKAGE, ids.toSet(), emptyList())

    private fun reel(author: String?) = ScreenSnapshot(
        INSTAGRAM_PACKAGE,
        setOf("clips_viewer_view_pager", "clips_author_username"),
        emptyList(),
        texts = listOfNotNull(author?.let { "clips_author_username" to it }),
    )
}

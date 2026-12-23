package io.github.anmura.shortblock

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenDetectorTest {

    private val blockEverything = BlockSettings(instagramReels = true, instagramFeedReels = true, youtubeShorts = true)
    private val blockNothing = BlockSettings(instagramReels = false, instagramFeedReels = false, youtubeShorts = false)

    @Test
    fun `instagram stories are allowed`() {
        val story = instagram("reel_viewer_root", "reel_viewer_media_container", "clips_tab")

        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(story, blockEverything))
    }

    @Test
    fun `instagram reels viewer is closed`() {
        val reels = instagram("clips_viewer_view_pager", "clips_tab")

        assertEquals(Verdict.FULLSCREEN_SHORT_VIDEO, ScreenDetector.verdict(reels, blockEverything))
    }

    @Test
    fun `instagram feed with only the reels tab is allowed`() {
        val feed = instagram("row_feed_photo_imageview", "clips_tab", "feed_tab")

        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(feed, blockEverything))
    }

    @Test
    fun `instagram reel inside the feed is skipped`() {
        val feedWithReelView = instagram("row_feed_photo_imageview", "clips_media_component", "clips_tab")
        val feedWithReelDescription = instagram("row_feed_photo_imageview", descriptions = listOf("reel by someone"))

        assertEquals(Verdict.FEED_SHORT_VIDEO, ScreenDetector.verdict(feedWithReelView, blockEverything))
        assertEquals(Verdict.FEED_SHORT_VIDEO, ScreenDetector.verdict(feedWithReelDescription, blockEverything))
    }

    @Test
    fun `instagram reels tab description alone is not a feed reel`() {
        val feed = instagram("row_feed_photo_imageview", descriptions = listOf("reels"))

        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(feed, blockEverything))
    }

    @Test
    fun `reel previews inside a direct chat are not scrolled away`() {
        val chat = instagram("direct_thread_toolbar", "row_thread_composer_edittext", "clips_media_component")

        assertEquals(true, ScreenDetector.isInstagramDirectChat(chat))
        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(chat, blockEverything))
    }

    @Test
    fun `reel signature is the author shown in the reels viewer`() {
        val reel = ScreenSnapshot(
            INSTAGRAM_PACKAGE,
            setOf("clips_viewer_view_pager", "clips_author_username"),
            emptyList(),
            texts = listOf("clips_author_username" to "meme.page", "row_comment_username" to "someone"),
        )

        assertEquals("meme.page", ScreenDetector.reelSignature(reel))
        assertEquals(null, ScreenDetector.reelSignature(instagram("clips_viewer_view_pager")))
    }

    @Test
    fun `youtube shorts player is closed`() {
        val shorts = youtube("reel_player_page_container", "reel_recycler")

        assertEquals(Verdict.FULLSCREEN_SHORT_VIDEO, ScreenDetector.verdict(shorts, blockEverything))
    }

    @Test
    fun `youtube home with a shorts shelf and regular videos are allowed`() {
        val home = youtube("results", "reel_shelf_items", "thumbnail")
        val watch = youtube("watch_player", "player_view")

        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(home, blockEverything))
        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(watch, blockEverything))
    }

    @Test
    fun `disabled settings allow everything`() {
        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(instagram("clips_viewer_view_pager"), blockNothing))
        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(instagram("clips_media_component"), blockNothing))
        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(youtube("reel_player_page_container"), blockNothing))
    }

    @Test
    fun `other apps are allowed`() {
        val other = ScreenSnapshot("com.example", setOf("clips_viewer_view_pager"), emptyList())

        assertEquals(Verdict.ALLOW, ScreenDetector.verdict(other, blockEverything))
    }

    private fun instagram(vararg ids: String, descriptions: List<String> = emptyList()) =
        ScreenSnapshot(INSTAGRAM_PACKAGE, ids.toSet(), descriptions)

    private fun youtube(vararg ids: String) = ScreenSnapshot(YOUTUBE_PACKAGE, ids.toSet(), emptyList())
}

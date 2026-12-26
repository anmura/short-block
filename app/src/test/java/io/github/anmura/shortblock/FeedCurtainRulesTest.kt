package io.github.anmura.shortblock

import org.junit.Assert.assertEquals
import org.junit.Test

class FeedCurtainRulesTest {

    private val rules = FeedCurtainRules(tolerancePx = 50)

    private fun header(top: Int, author: String, offersFollow: Boolean) =
        FeedPostHeader(Box(0, top, 1080, top + 150), author, offersFollow)

    private fun video(top: Int, key: String? = null) = FeedVideo(Box(0, top, 1080, top + 1300), key)

    private fun buttons(top: Int) = Box(0, top, 1080, top + 120)

    @Test
    fun `video from a followed account stays visible`() {
        val decisions = rules.decide(listOf(video(450)), listOf(header(300, "mono.tallinn", offersFollow = false)))

        assertEquals(false, decisions.single().covered)
    }

    @Test
    fun `video under a follow button is covered`() {
        val decisions = rules.decide(listOf(video(450)), listOf(header(300, "goodlystore.ua", offersFollow = true)))

        assertEquals(true, decisions.single().covered)
    }

    @Test
    fun `header is found even with a gap above the video`() {
        // Suggested reels and carousels leave space between the header and the media.
        val decisions = rules.decide(listOf(video(700)), listOf(header(300, "mono.tallinn", offersFollow = false)))

        assertEquals(false, decisions.single().covered)
    }

    @Test
    fun `header of an earlier post is not used`() {
        val decisions = rules.decide(
            listOf(video(1200)),
            listOf(header(0, "mono.tallinn", offersFollow = false)),
            buttonRows = listOf(buttons(1000)),
        )

        assertEquals(true, decisions.single().covered)
    }

    @Test
    fun `each video is judged by its own header`() {
        val decisions = rules.decide(
            listOf(video(450), video(2100)),
            listOf(header(300, "mono.tallinn", offersFollow = false), header(1950, "goodlystore.ua", offersFollow = true)),
            buttonRows = listOf(buttons(1750)),
        )

        assertEquals(listOf(false, true), decisions.map { it.covered })
    }

    @Test
    fun `nested video containers count as one video`() {
        val outer = video(450)
        val inner = FeedVideo(Box(0, 500, 1080, 1700))
        val decisions = rules.decide(
            listOf(outer, inner, outer),
            listOf(header(300, "mono.tallinn", offersFollow = false)),
        )

        assertEquals(listOf(outer), decisions.map { it.video })
    }

    @Test
    fun `suggested and sponsored videos are covered without a header`() {
        val decisions = rules.decide(
            listOf(video(0, "suggested reel by Goodly Store, 21 313 likes"), video(1400, "Sponsored video by Fever")),
            emptyList(),
        )

        assertEquals(listOf(true, true), decisions.map { it.covered })
    }

    @Test
    fun `posts are remembered after their header scrolls away`() {
        rules.decide(listOf(video(450, "reel by Mono, 10 likes")), listOf(header(300, "mono.tallinn", offersFollow = false)))

        val decisions = rules.decide(listOf(video(0, "reel by Mono, 10 likes")), emptyList())

        assertEquals(false, decisions.single().covered)
    }

    @Test
    fun `video without a header or known post is covered`() {
        assertEquals(true, rules.decide(listOf(video(0)), emptyList()).single().covered)
    }

    @Test
    fun `decisions follow their videos while the feed scrolls`() {
        val decided = rules.decide(
            listOf(video(450), video(2100)),
            listOf(header(300, "mono.tallinn", offersFollow = false), header(1950, "goodlystore.ua", offersFollow = true)),
            buttonRows = listOf(buttons(1750)),
        )

        val moved = rules.follow(listOf(Box(0, 2000, 1080, 3300), Box(0, 350, 1080, 1650)), decided, maxShiftPx = 400)

        assertEquals(listOf(true, false), moved?.map { it.covered })
        assertEquals(listOf(2000, 350), moved?.map { it.video.box.top })
    }

    @Test
    fun `a new video on screen needs a fresh decision`() {
        val decided = rules.decide(listOf(video(450)), listOf(header(300, "mono.tallinn", offersFollow = false)))

        assertEquals(null, rules.follow(listOf(video(450).box, video(2100).box), decided, maxShiftPx = 400))
        assertEquals(null, rules.follow(listOf(video(1500).box), decided, maxShiftPx = 400))
    }

    @Test
    fun `header inside the video container decides and is covered too`() {
        // Positions from a diagnostics report: Instagram puts the header inside video_container.
        val post = FeedVideo(Box(0, 1285, 1080, 2728))
        val decisions = rules.decide(listOf(post), listOf(header(1285, "thoughts.head", offersFollow = true)))

        assertEquals(true, decisions.single().covered)
        assertEquals(Box(0, 1285, 1080, 2728), decisions.single().cover)
    }

    @Test
    fun `header clipped at the top of the screen still belongs to its video`() {
        val post = FeedVideo(Box(0, 151, 1080, 2387))
        val clippedHeader = FeedPostHeader(Box(0, 135, 1080, 317), "penita_weasel", offersFollow = true)

        val decision = rules.decide(listOf(post), listOf(clippedHeader)).single()

        assertEquals(true, decision.covered)
        assertEquals(135, decision.cover.top)
    }

    @Test
    fun `cover starts at a header above the video`() {
        val decision = rules.decide(listOf(video(450)), listOf(header(300, "noofy.dog", offersFollow = true))).single()

        assertEquals(300, decision.cover.top)
    }

    @Test
    fun `cover of a video without a header starts at the video`() {
        assertEquals(450, rules.decide(listOf(video(450)), emptyList()).single().cover.top)
    }

    @Test
    fun `button row inside the video container ends the cover`() {
        val post = FeedVideo(Box(0, 300, 1080, 2400))
        val decision = rules.decide(
            listOf(post),
            listOf(header(300, "goodlystore.ua", offersFollow = true)),
            buttonRows = listOf(buttons(2200)),
        ).single()

        assertEquals(Box(0, 300, 1080, 2200), decision.cover)
    }

    @Test
    fun `cover keeps the header while the feed scrolls`() {
        val decided = rules.decide(listOf(FeedVideo(Box(0, 1285, 1080, 2728))), listOf(header(1285, "thoughts.head", offersFollow = true)))

        // The box is clipped at the bottom of the screen, so only its top edge moves.
        val moved = rules.follow(listOf(Box(0, 1185, 1080, 2728)), decided, maxShiftPx = 400)

        assertEquals(Box(0, 1185, 1080, 2728), moved?.single()?.cover)
    }

    @Test
    fun `post liked by a friend is covered without a follow button`() {
        val headers = FeedCurtainRules.markFriendActivity(
            listOf(header(300, "natali", offersFollow = false)),
            labels = listOf(Box(40, 220, 900, 290)),
        )

        val decision = rules.decide(listOf(video(450)), headers).single()

        assertEquals(true, decision.covered)
    }

    @Test
    fun `friend activity line marks only its own post`() {
        val headers = FeedCurtainRules.markFriendActivity(
            listOf(header(300, "mono.tallinn", offersFollow = false), header(2000, "natali", offersFollow = false)),
            labels = listOf(Box(40, 1900, 900, 1970)),
        )

        assertEquals(listOf(false, true), headers.map { it.likedByFriend })
    }

    @Test
    fun `friend activity line below the header belongs to that post`() {
        val headers = FeedCurtainRules.markFriendActivity(
            listOf(header(300, "natali", offersFollow = false)),
            labels = listOf(Box(40, 1700, 900, 1770)),
        )

        assertEquals(true, headers.single().likedByFriend)
    }

    @Test
    fun `friend activity line at the bottom edge belongs to the next post`() {
        // From a diagnostics report: "karumets liked this reel" at the bottom of the screen.
        val headers = FeedCurtainRules.markFriendActivity(
            listOf(header(1309, "ss_petrogradskaya", offersFollow = false)),
            labels = listOf(Box(40, 2692, 900, 2728)),
            feedBottom = 2728,
        )

        assertEquals(false, headers.single().likedByFriend)
    }

    @Test
    fun `photo post under a follow header is covered from the header`() {
        // From a diagnostics report: a suggested carousel of photos, header above media_group.
        val photos = FeedVideo(Box(0, 1491, 1264, 2600), key = "photo 1 of 6 by скалодром северная стена")
        val decision = rules.decide(listOf(photos), listOf(header(1309, "ss_petrogradskaya", offersFollow = true))).single()

        assertEquals(true, decision.covered)
        assertEquals(1309, decision.cover.top)
    }

    @Test
    fun `sponsored photo is covered without a header`() {
        val ad = FeedVideo(Box(0, 135, 1264, 704), key = "Sponsored Photo by Candlelight Concerts")

        assertEquals(true, rules.decide(listOf(ad), emptyList()).single().covered)
    }
}

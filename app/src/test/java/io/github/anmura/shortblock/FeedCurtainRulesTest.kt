package io.github.anmura.shortblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedCurtainRulesTest {

    private val rules = FeedCurtainRules(maxHeaderGapPx = 100)

    private fun header(top: Int, author: String, offersFollow: Boolean) =
        FeedPostHeader(Box(0, top, 1080, top + 150), author, offersFollow)

    private fun video(top: Int, author: String? = null) = FeedVideo(Box(0, top, 1080, top + 1300), author)

    @Test
    fun `video from a followed account stays visible`() {
        val decisions = rules.decide(listOf(video(450)), listOf(header(300, "mono.tallinn", offersFollow = false)))

        assertEquals(false, decisions.single().covered)
    }

    @Test
    fun `video under a follow button is covered`() {
        val decisions = rules.decide(
            listOf(video(450)),
            listOf(header(300, "barsik_in_the_mountains", offersFollow = true)),
        )

        assertEquals(true, decisions.single().covered)
    }

    @Test
    fun `each video is judged by its own header`() {
        val followed = video(450)
        val suggested = video(2100)
        val decisions = rules.decide(
            listOf(followed, suggested),
            listOf(header(300, "mono.tallinn", offersFollow = false), header(1950, "barsik", offersFollow = true)),
        )

        assertEquals(listOf(false, true), decisions.map { it.covered })
    }

    @Test
    fun `a header far above the video belongs to another post`() {
        val decisions = rules.decide(listOf(video(1200, "stranger")), listOf(header(0, "mono.tallinn", offersFollow = false)))

        assertEquals(true, decisions.single().covered)
    }

    @Test
    fun `authors are remembered after their header scrolls away`() {
        rules.decide(listOf(video(450)), listOf(header(300, "mono.tallinn", offersFollow = false)))
        rules.decide(listOf(video(450)), listOf(header(300, "barsik", offersFollow = true)))

        val decisions = rules.decide(listOf(video(0, "mono.tallinn"), video(1400, "barsik")), emptyList())

        assertEquals(listOf(false, true), decisions.map { it.covered })
    }

    @Test
    fun `video without a header or known author is covered`() {
        assertEquals(true, rules.decide(listOf(video(0)), emptyList()).single().covered)
    }

    @Test
    fun `author is read from the video description`() {
        assertEquals(
            "barsik_in_the_mountains",
            FeedCurtainRules.authorFromDescription("barsik_in_the_mountains posted a video in чегет 3463м 16 hours ago"),
        )
        assertNull(FeedCurtainRules.authorFromDescription("turn sound on"))
    }
}

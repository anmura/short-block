package io.github.anmura.shortblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurtainTrackerTest {

    private val tracker = CurtainTracker(keepMs = 350, latencyMs = 150, staleMs = 300)
    private val video = Box(0, 1000, 1080, 2000)

    @Test
    fun `curtain stretches ahead while the feed scrolls up`() {
        tracker.update(listOf(video), mapOf("mono" to 800), now = 1000)
        tracker.update(listOf(video.shiftedVertically(-500)), mapOf("mono" to 300), now = 1100)

        val curtain = tracker.boxesAt(now = 1150, maxLead = 5000).single()

        // 5 px/ms for 50 ms since the update plus 150 ms of delivery delay.
        assertEquals(-5f, tracker.velocity)
        assertEquals(500 - 1000, curtain.top)
        assertEquals(1500, curtain.bottom)
    }

    @Test
    fun `curtain stretches downwards while the feed scrolls down`() {
        tracker.update(listOf(video), mapOf("mono" to 800), now = 1000)
        tracker.update(listOf(video.shiftedVertically(200)), mapOf("mono" to 1000), now = 1100)

        val curtain = tracker.boxesAt(now = 1100, maxLead = 5000).single()

        assertEquals(1200, curtain.top)
        assertEquals(2200 + 300, curtain.bottom)
    }

    @Test
    fun `resting feed gets an exact curtain`() {
        tracker.update(listOf(video), mapOf("mono" to 800), now = 1000)
        tracker.update(listOf(video), mapOf("mono" to 800), now = 1100)

        assertEquals(video, tracker.boxesAt(now = 1200, maxLead = 5000).single())
    }

    @Test
    fun `lead is dropped when updates stop coming`() {
        tracker.update(listOf(video), mapOf("mono" to 800), now = 1000)
        tracker.update(listOf(video.shiftedVertically(-500)), mapOf("mono" to 300), now = 1100)

        assertEquals(video.shiftedVertically(-500), tracker.boxesAt(now = 1500, maxLead = 5000).single())
    }

    @Test
    fun `curtain survives one update without its video and then goes away`() {
        tracker.update(listOf(video), emptyMap(), now = 1000)
        tracker.update(emptyList(), emptyMap(), now = 1100)

        assertEquals(1, tracker.boxesAt(now = 1200, maxLead = 0).size)
        assertTrue(tracker.boxesAt(now = 1400, maxLead = 0).isEmpty())
    }

    @Test
    fun `lead is limited`() {
        val moved = video.shiftedVertically(-900)
        tracker.update(listOf(video), mapOf("mono" to 1900), now = 1000)
        tracker.update(listOf(moved), mapOf("mono" to 1000), now = 1100)

        assertEquals(moved.top - 300, tracker.boxesAt(now = 1100, maxLead = 300).single().top)
    }

    @Test
    fun `speed is measured on the moving edge of a clipped curtain`() {
        // The top is clipped at the screen edge and stands still; the bottom moves up.
        tracker.update(listOf(Box(0, 135, 1080, 2000)), emptyMap(), now = 1000)
        tracker.update(listOf(Box(0, 135, 1080, 1900)), emptyMap(), now = 1100)

        assertEquals(-1f, tracker.velocity)
    }
}

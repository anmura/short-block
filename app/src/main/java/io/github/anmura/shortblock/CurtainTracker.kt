package io.github.anmura.shortblock

import kotlin.math.abs

/**
 * Keeps curtains over feed videos between accessibility updates, which Android
 * sends only about ten times a second while the feed scrolls.
 *
 * A curtain is stretched ahead in the scroll direction by how far the feed can
 * move before the next update, so the video does not peek out. A curtain whose
 * video drops out of one update is kept for a moment instead of blinking.
 */
class CurtainTracker(
    private val keepMs: Long = 350,
    private val latencyMs: Long = 150,
    private val staleMs: Long = 300,
) {
    private class Tracked(val box: Box, val seenAt: Long)

    private var tracked: List<Tracked> = emptyList()
    private var anchors: Map<String, Int> = emptyMap()
    private var updatedAt = 0L

    /** Feed speed in pixels per millisecond; negative while the content moves up. */
    var velocity = 0f
        private set

    /**
     * @param covered videos to cover, in screen pixels.
     * @param anchorTops tops of fully visible feed elements by a stable key, to measure the scroll speed.
     */
    fun update(covered: List<Box>, anchorTops: Map<String, Int>, now: Long) {
        val elapsed = now - updatedAt
        velocity = estimateVelocity(covered, anchorTops, elapsed)
        val shift = (velocity * elapsed).toInt()
        val kept = tracked
            .filter { now - it.seenAt < keepMs }
            .map { Tracked(it.box.shiftedVertically(shift), it.seenAt) }
            .filter { old -> covered.none(old.box::overlapsVertically) }
        tracked = covered.map { Tracked(it, now) } + kept
        anchors = anchorTops
        updatedAt = now
    }

    fun clear() {
        tracked = emptyList()
        anchors = emptyMap()
        velocity = 0f
    }

    /** Where curtains are drawn at [now], each stretched by at most [maxLead] pixels. */
    fun boxesAt(now: Long, maxLead: Int): List<Box> {
        val elapsed = now - updatedAt
        val lead = if (elapsed > staleMs) 0 else (abs(velocity) * (elapsed + latencyMs)).toInt().coerceAtMost(maxLead)
        return tracked
            .filter { it.seenAt == updatedAt || now - it.seenAt < keepMs }
            .map { it.box }
            .map { box -> if (velocity < 0) box.copy(top = box.top - lead) else box.copy(bottom = box.bottom + lead) }
    }

    /** Whether the drawing still changes over time and needs new frames. */
    fun isAnimating(now: Long): Boolean = tracked.isNotEmpty() && now - updatedAt < maxOf(staleMs, keepMs)

    private fun estimateVelocity(covered: List<Box>, anchorTops: Map<String, Int>, elapsed: Long): Float {
        if (elapsed <= 0 || elapsed > MAX_VELOCITY_GAP_MS) return 0f
        val anchorShifts = anchorTops.mapNotNull { (key, top) -> anchors[key]?.let { top - it } }
        val shifts = anchorShifts.ifEmpty { coveredShifts(covered) }
        // No common element between two updates: keep the last speed rather than drop the lead.
        if (shifts.isEmpty()) return velocity
        return shifts.sorted()[shifts.size / 2].toFloat() / elapsed
    }

    private fun coveredShifts(covered: List<Box>): List<Int> {
        val previous = tracked.filter { it.seenAt == updatedAt }.map { it.box }
        return covered.mapNotNull { box ->
            previous.minByOrNull { abs(it.top - box.top) }?.let { box.top - it.top }
        }
    }

    private companion object {
        const val MAX_VELOCITY_GAP_MS = 250L
    }
}

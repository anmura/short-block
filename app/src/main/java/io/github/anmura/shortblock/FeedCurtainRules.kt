package io.github.anmura.shortblock

import kotlin.math.abs

/** A rectangle in screen pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0

    fun containsCenterOf(other: Box): Boolean {
        val centerX = (other.left + other.right) / 2
        val centerY = (other.top + other.bottom) / 2
        return centerX in left..right && centerY in top..bottom
    }

    fun overlapsHorizontally(other: Box): Boolean = left < other.right && other.left < right

    fun contains(other: Box): Boolean =
        other.left >= left && other.right <= right && other.top >= top && other.bottom <= bottom

    val centerY: Int get() = (top + bottom) / 2

    /**
     * How far content moved from [previous] to this box. Boxes are clipped at the
     * screen edges, where one edge stands still, so the edge that moved more is right.
     */
    fun movementFrom(previous: Box): Int {
        val topShift = top - previous.top
        val bottomShift = bottom - previous.bottom
        return if (abs(topShift) >= abs(bottomShift)) topShift else bottomShift
    }

    fun overlapsVertically(other: Box): Boolean = top < other.bottom && other.top < bottom

    fun shiftedVertically(dy: Int): Box = copy(top = top + dy, bottom = bottom + dy)

    fun intersect(other: Box): Box? =
        Box(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))
            .takeUnless { it.isEmpty }
}

/** The header of a feed post: its author and whether Instagram offers to follow them. */
data class FeedPostHeader(val box: Box, val author: String?, val offersFollow: Boolean)

/**
 * A video inside the feed.
 *
 * @param key the media description, e.g. "suggested reel by Name, 21 313 likes"; it
 *   identifies the post while its header is off screen.
 */
data class FeedVideo(val box: Box, val key: String? = null) {
    /** Instagram marks recommended and paid media in its description. */
    val promoted: Boolean
        get() = key?.lowercase()?.let { text -> promotedPrefixes.any(text::startsWith) } == true

    private companion object {
        val promotedPrefixes = listOf("suggested ", "sponsored ")
    }
}

/**
 * @param mediaTop where the media starts: Instagram puts the post header inside the
 *   video container, and the header stays visible. In screen pixels, may lie off screen.
 * @param mediaBottom where the like/comment row below the media starts.
 */
data class FeedVideoDecision(
    val video: FeedVideo,
    val author: String?,
    val covered: Boolean,
    val reason: String,
    val mediaTop: Int = NO_LIMIT_ABOVE,
    val mediaBottom: Int = NO_LIMIT_BELOW,
) {
    /** The part of the video container to cover. */
    val cover: Box
        get() = video.box.copy(top = maxOf(video.box.top, mediaTop), bottom = minOf(video.box.bottom, mediaBottom))

    fun movedTo(box: Box): FeedVideoDecision {
        val dy = box.movementFrom(video.box)
        return copy(
            video = video.copy(box = box),
            mediaTop = if (mediaTop == NO_LIMIT_ABOVE) mediaTop else mediaTop + dy,
            mediaBottom = if (mediaBottom == NO_LIMIT_BELOW) mediaBottom else mediaBottom + dy,
        )
    }

    private companion object {
        const val NO_LIMIT_ABOVE = Int.MIN_VALUE
        const val NO_LIMIT_BELOW = Int.MAX_VALUE
    }
}

/**
 * Decides which feed videos get a curtain.
 *
 * Recommended and paid videos are covered: their description starts with
 * "suggested" or "sponsored", and their post header has a Follow button.
 * Videos from followed accounts stay visible.
 */
class FeedCurtainRules(private val tolerancePx: Int) {

    // Decisions by media description, for videos whose header has scrolled off screen.
    private val coveredByKey = mutableMapOf<String, Boolean>()

    /**
     * @param buttonRows like/comment rows, which close a post: a header above one of them
     *   belongs to an earlier post.
     */
    fun decide(
        videos: List<FeedVideo>,
        headers: List<FeedPostHeader>,
        buttonRows: List<Box> = emptyList(),
    ): List<FeedVideoDecision> = outermost(videos).map { video ->
        val headerInside = headerInside(video, headers)
        val header = headerInside ?: headerAbove(video, headers, buttonRows)
        val decision = when {
            video.promoted -> FeedVideoDecision(video, header?.author, covered = true, reason = "помечено suggested/sponsored")
            header != null -> decideByHeader(video, header)
            else -> decideByMemory(video)
        }
        video.key?.let { coveredByKey[it] = decision.covered }

        val mediaTop = headerInside?.box?.bottom ?: decision.mediaTop
        val mediaBottom = buttonRows
            .filter { it.overlapsHorizontally(video.box) && it.top > maxOf(video.box.top, mediaTop) && it.top < video.box.bottom }
            .minOfOrNull { it.top }
            ?: decision.mediaBottom
        decision.copy(mediaTop = mediaTop, mediaBottom = mediaBottom)
    }

    private fun decideByHeader(video: FeedVideo, header: FeedPostHeader): FeedVideoDecision =
        if (header.offersFollow) {
            FeedVideoDecision(video, header.author, covered = true, reason = "в шапке кнопка Follow")
        } else {
            FeedVideoDecision(video, header.author, covered = false, reason = "подписка")
        }

    private fun decideByMemory(video: FeedVideo): FeedVideoDecision =
        when (video.key?.let(coveredByKey::get)) {
            false -> FeedVideoDecision(video, null, covered = false, reason = "подписка, шапка за экраном")
            true -> FeedVideoDecision(video, null, covered = true, reason = "не подписка, шапка за экраном")
            // Unknown post: better to hide a friend's video for a moment than to show a stranger's.
            null -> FeedVideoDecision(video, null, covered = true, reason = "шапка не видна")
        }

    /**
     * Moves the last decisions to the same videos at their new positions, without
     * reading headers again. Returns null when a video on screen is new and needs [decide].
     */
    fun follow(boxes: List<Box>, previous: List<FeedVideoDecision>, maxShiftPx: Int): List<FeedVideoDecision>? {
        val remaining = previous.toMutableList()
        return outermost(boxes.map { FeedVideo(it) }).map { current ->
            val match = remaining.minByOrNull { shiftBetween(it.video.box, current.box) }
                ?.takeIf { shiftBetween(it.video.box, current.box) <= maxShiftPx }
                ?: return null
            remaining.remove(match)
            match.movedTo(current.box)
        }
    }

    /** Boxes are clipped at the screen edges, so compare whichever edge moved less. */
    private fun shiftBetween(a: Box, b: Box): Int = minOf(abs(a.top - b.top), abs(a.bottom - b.bottom))

    /** One post holds several nested video containers; keep the outer one. */
    private fun outermost(videos: List<FeedVideo>): List<FeedVideo> {
        val distinct = videos.filterNot { it.box.isEmpty }.distinctBy { it.box }
        return distinct.filter { video ->
            distinct.none { other -> other !== video && other.box.contains(video.box) }
        }
    }

    /** Instagram often puts the post header inside the video container. */
    private fun headerInside(video: FeedVideo, headers: List<FeedPostHeader>): FeedPostHeader? = headers
        .filter { it.box.overlapsHorizontally(video.box) && it.box.centerY in video.box.top..video.box.bottom }
        .minByOrNull { it.box.top }

    /** The nearest header above the video, unless another post's buttons lie between them. */
    private fun headerAbove(video: FeedVideo, headers: List<FeedPostHeader>, buttonRows: List<Box>): FeedPostHeader? {
        val header = headers
            .filter { it.box.overlapsHorizontally(video.box) && it.box.bottom <= video.box.top + tolerancePx }
            .maxByOrNull { it.box.bottom }
            ?: return null
        val closedByButtons = buttonRows.any { row ->
            row.top >= header.box.bottom - tolerancePx && row.bottom <= video.box.top + tolerancePx
        }
        return header.takeUnless { closedByButtons }
    }
}

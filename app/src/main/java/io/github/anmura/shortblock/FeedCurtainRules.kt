package io.github.anmura.shortblock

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

    fun overlapsVertically(other: Box): Boolean = top < other.bottom && other.top < bottom

    fun shiftedVertically(dy: Int): Box = copy(top = top + dy, bottom = bottom + dy)

    fun intersect(other: Box): Box? =
        Box(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))
            .takeUnless { it.isEmpty }
}

/** The header of a feed post: its author and whether Instagram offers to follow them. */
data class FeedPostHeader(val box: Box, val author: String?, val offersFollow: Boolean)

/** A video inside the feed, with the author named in its description when there is one. */
data class FeedVideo(val box: Box, val author: String?)

data class FeedVideoDecision(val video: FeedVideo, val author: String?, val covered: Boolean, val reason: String)

/**
 * Decides which feed videos get a curtain.
 *
 * Instagram puts a Follow button into the header of posts from accounts the user
 * does not follow (suggested posts and ads). Videos under such a header are
 * covered; videos from followed accounts stay visible.
 */
class FeedCurtainRules(private val maxHeaderGapPx: Int) {

    // Remembered while the service runs, for videos whose header has scrolled off screen.
    private val followedAuthors = mutableSetOf<String>()
    private val notFollowedAuthors = mutableSetOf<String>()

    fun decide(videos: List<FeedVideo>, headers: List<FeedPostHeader>): List<FeedVideoDecision> =
        videos.filterNot { it.box.isEmpty }.map { video ->
            val header = headerOf(video, headers)
            if (header != null) decideByHeader(video, header) else decideByMemory(video)
        }

    private fun decideByHeader(video: FeedVideo, header: FeedPostHeader): FeedVideoDecision {
        val author = header.author ?: video.author
        if (author != null) remember(author, header.offersFollow)
        return if (header.offersFollow) {
            FeedVideoDecision(video, author, covered = true, reason = "в шапке кнопка Follow")
        } else {
            FeedVideoDecision(video, author, covered = false, reason = "подписка")
        }
    }

    private fun decideByMemory(video: FeedVideo): FeedVideoDecision {
        val author = video.author
        return when {
            author == null -> FeedVideoDecision(video, null, covered = true, reason = "шапка не видна")
            author in followedAuthors -> FeedVideoDecision(video, author, covered = false, reason = "подписка, шапка за экраном")
            author in notFollowedAuthors -> FeedVideoDecision(video, author, covered = true, reason = "не подписка, шапка за экраном")
            // Unknown author: better to hide a friend's video for a moment than to show a stranger's.
            else -> FeedVideoDecision(video, author, covered = true, reason = "шапка не видна")
        }
    }

    /** The header right above the video, if it is on screen. */
    private fun headerOf(video: FeedVideo, headers: List<FeedPostHeader>): FeedPostHeader? = headers
        .filter { header ->
            header.box.overlapsHorizontally(video.box) &&
                header.box.bottom in (video.box.top - maxHeaderGapPx)..(video.box.top + maxHeaderGapPx)
        }
        .maxByOrNull { it.box.bottom }

    private fun remember(author: String, offersFollow: Boolean) {
        if (offersFollow) {
            notFollowedAuthors.add(author)
            followedAuthors.remove(author)
        } else {
            followedAuthors.add(author)
            notFollowedAuthors.remove(author)
        }
    }

    companion object {
        private val authorPattern = Regex("""^(\S+) (posted|shared|опубликовал)""", RegexOption.IGNORE_CASE)

        /** Reads the author from descriptions like "name posted a video in place 16 hours ago". */
        fun authorFromDescription(description: String): String? =
            authorPattern.find(description.trim())?.groupValues?.get(1)
    }
}

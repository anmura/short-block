package io.github.anmura.shortblock

const val INSTAGRAM_PACKAGE = "com.instagram.android"
const val YOUTUBE_PACKAGE = "com.google.android.youtube"

/** The visible part of a screen, reduced to what the detector needs. */
data class ScreenSnapshot(
    val packageName: String,
    /** Short view ids without the package prefix, e.g. `clips_viewer_view_pager`. */
    val viewIds: Set<String>,
    /** Content descriptions, lower-cased. */
    val descriptions: List<String>,
    /** Texts of views that have an id, as (short id, text). */
    val texts: List<Pair<String, String>> = emptyList(),
)

data class BlockSettings(
    val instagramReels: Boolean,
    val instagramFeedReels: Boolean,
    val youtubeShorts: Boolean,
)

enum class Verdict {
    ALLOW,

    /** A full-screen short-video player: close it and show the shame screen. */
    FULLSCREEN_SHORT_VIDEO,

    /** A short video playing inside a feed: scroll past it. */
    FEED_SHORT_VIDEO,
}

/**
 * Decides whether a screen shows short videos.
 *
 * The rules rely on internal view ids of Instagram and YouTube. Those apps change
 * them from time to time; the diagnostics mode in the app shows the ids of the
 * current screen so the rules can be updated.
 */
object ScreenDetector {

    // Instagram calls Stories "reel" internally and Reels "clips".
    private val instagramStoryIdPrefixes = listOf("reel_viewer")
    private val instagramFullscreenReelIdPrefixes = listOf("clips_viewer", "root_clips_layout")
    private val instagramReelPagerIdPrefixes = listOf("clips_viewer")
    private val instagramReelDescriptionPrefixes = listOf("reel by ", "reels by ", "reel от ", "видео reels")
    private val instagramChatIdPrefixes = listOf("direct_thread", "row_thread", "thread_composer", "direct_composer")
    private val instagramReelAuthorIdMarkers = listOf("username", "author")

    private val youtubeShortsIdPrefixes = listOf(
        "reel_player",
        "reel_recycler",
        "reel_watch",
        "reel_progress_bar",
        "shorts_player",
    )

    fun verdict(screen: ScreenSnapshot, settings: BlockSettings): Verdict = when (screen.packageName) {
        INSTAGRAM_PACKAGE -> instagramVerdict(screen, settings)
        YOUTUBE_PACKAGE -> youtubeVerdict(screen, settings)
        else -> Verdict.ALLOW
    }

    /** A Direct chat with someone; Reels previews there are never scrolled away. */
    fun isInstagramDirectChat(screen: ScreenSnapshot): Boolean =
        screen.packageName == INSTAGRAM_PACKAGE && screen.hasIdWithPrefix(instagramChatIdPrefixes)

    /** Identifies the Reel on screen by its author, or null when no author is visible. */
    fun reelSignature(screen: ScreenSnapshot): String? = screen.texts
        .filter { (id, text) ->
            id.startsWith("clips_") && text.isNotBlank() && instagramReelAuthorIdMarkers.any { id.contains(it) }
        }
        .map { (_, text) -> text.trim() }
        .distinct()
        .sorted()
        .joinToString("|")
        .ifEmpty { null }

    /** Whether a view id belongs to the vertical pager of full-screen Reels. */
    fun isInstagramReelPager(viewId: String): Boolean = instagramReelPagerIdPrefixes.any { viewId.startsWith(it) }

    private fun instagramVerdict(screen: ScreenSnapshot, settings: BlockSettings): Verdict {
        if (screen.hasIdWithPrefix(instagramStoryIdPrefixes)) return Verdict.ALLOW

        if (settings.instagramReels && screen.hasIdWithPrefix(instagramFullscreenReelIdPrefixes)) {
            return Verdict.FULLSCREEN_SHORT_VIDEO
        }

        if (isInstagramDirectChat(screen)) return Verdict.ALLOW

        if (settings.instagramFeedReels && screen.showsReelInFeed()) return Verdict.FEED_SHORT_VIDEO

        return Verdict.ALLOW
    }

    private fun ScreenSnapshot.showsReelInFeed(): Boolean {
        // The bottom navigation always contains a Reels tab ("clips_tab"); ignore it.
        val hasReelView = viewIds.any { it.startsWith("clips_") && !it.contains("tab") }
        val hasReelDescription = descriptions.any { description ->
            instagramReelDescriptionPrefixes.any { description.startsWith(it) }
        }
        return hasReelView || hasReelDescription
    }

    private fun youtubeVerdict(screen: ScreenSnapshot, settings: BlockSettings): Verdict {
        if (settings.youtubeShorts && screen.hasIdWithPrefix(youtubeShortsIdPrefixes)) {
            return Verdict.FULLSCREEN_SHORT_VIDEO
        }
        return Verdict.ALLOW
    }

    private fun ScreenSnapshot.hasIdWithPrefix(prefixes: List<String>): Boolean =
        viewIds.any { id -> prefixes.any { id.startsWith(it) } }
}

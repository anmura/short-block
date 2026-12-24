package io.github.anmura.shortblock

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Finds feed posts and videos in Instagram by their view ids. */
object FeedReader {

    private const val ID_PREFIX = "$INSTAGRAM_PACKAGE:id/"
    private const val MAX_DESCRIPTION_ANCESTORS = 4
    private const val MAX_DESCRIPTION_DESCENDANTS = 40
    private val mediaDescription = Regex("""\b(reel|video|clip|photo)( \d+ of \d+)? by """, RegexOption.IGNORE_CASE)

    // A single video post and a video inside a carousel.
    private val videoIds = listOf("video_container", "carousel_video_media_group")

    // Labels of the home feed tab with posts from followed accounts only.
    private val followingTabLabels = setOf("following", "подписки")

    // "kskelv liked this reel": Instagram's reason to show a post from an account the user does not follow.
    private val friendActivityPhrases = listOf("liked this", "commented on this")

    // Ids seen in diagnostics reports from Instagram (December 2026).
    private val feedMarkerIds = listOf("row_feed_profile_header", "row_feed_photo_profile_name", "row_feed_button_like")

    fun isFeed(root: AccessibilityNodeInfo): Boolean = feedMarkerIds.any { visibleNodes(root, it).isNotEmpty() }

    fun headers(root: AccessibilityNodeInfo): List<FeedPostHeader> {
        val followButtons = visibleNodes(root, "inline_follow_button").map(::boxOf)
        val names = visibleNodes(root, "row_feed_photo_profile_name").map { boxOf(it) to it.text?.toString()?.trim() }
        val headers = visibleNodes(root, "row_feed_profile_header").map { node ->
            val box = boxOf(node)
            FeedPostHeader(
                box = box,
                author = names.firstOrNull { (nameBox, _) -> box.containsCenterOf(nameBox) }?.second,
                offersFollow = followButtons.any(box::containsCenterOf),
            )
        }
        return FeedCurtainRules.markFriendActivity(headers, friendActivityLabels(root))
    }

    /** The "Following" tab at the top of the home feed, if it is on screen. */
    fun followingTab(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val screen = boxOf(root)
        val topQuarter = screen.top + screen.height / 4
        return followingTabLabels
            .flatMap { root.findAccessibilityNodeInfosByText(it) }
            .filter { it.isVisibleToUser && boxOf(it).top < topQuarter }
            .firstOrNull { node ->
                // Exact label only: "Following" also appears as a button state on profiles and posts.
                val label = (node.text ?: node.contentDescription)?.toString()?.trim()?.lowercase()
                label in followingTabLabels
            }
    }

    /** The node itself or the nearest parent that reacts to taps. */
    fun clickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(MAX_DESCRIPTION_ANCESTORS + 1) {
            val candidate = current ?: return null
            if (candidate.isClickable) return candidate
            current = candidate.parent
        }
        return null
    }

    /** Lines like "kskelv liked this reel" above posts; matched in text and descriptions. */
    fun friendActivityLabels(root: AccessibilityNodeInfo): List<Box> = friendActivityPhrases
        .flatMap { root.findAccessibilityNodeInfosByText(it) }
        .filter { it.isVisibleToUser }
        .map(::boxOf)
        .distinct()

    /**
     * The screen above Instagram's bottom tab bar and above a bottom sheet such as
     * Share or Comments. Sheets live in Instagram's own window, under our curtains,
     * so curtains stop where a sheet begins.
     */
    fun feedArea(root: AccessibilityNodeInfo): Box {
        val screen = boxOf(root)
        val bottoms = (visibleNodes(root, "tab_bar") + visibleNodes(root, "bottom_sheet_container"))
            .map { boxOf(it).top }
            .filter { it > screen.top }
        return screen.copy(bottom = (bottoms + screen.bottom).min())
    }

    /** Instagram dims the feed behind a bottom sheet or dialog. */
    fun isDimmed(root: AccessibilityNodeInfo): Boolean = visibleNodes(root, "background_dimmer").isNotEmpty()

    fun videos(root: AccessibilityNodeInfo): List<FeedVideo> =
        videoIds.flatMap { visibleNodes(root, it) }.map { FeedVideo(boxOf(it), mediaDescriptionNear(it)) }

    /** Only the positions of videos: one cheap query, made on every frame while the feed moves. */
    fun videoBoxes(root: AccessibilityNodeInfo): List<Box> = videoIds.flatMap { visibleNodes(root, it) }.map(::boxOf)

    fun buttonRows(root: AccessibilityNodeInfo): List<Box> = visibleNodes(root, "row_feed_view_group_buttons").map(::boxOf)

    /**
     * The media description, e.g. "suggested reel by Name, 21 313 likes". It sits on a
     * view inside the video container, or on one of its parents.
     */
    private fun mediaDescriptionNear(node: AccessibilityNodeInfo): String? {
        val queue = ArrayDeque(listOf(node))
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_DESCRIPTION_DESCENDANTS) {
            val current = queue.removeFirst()
            visited++
            mediaDescriptionOf(current)?.let { return it }
            for (index in 0 until current.childCount) current.getChild(index)?.let(queue::add)
        }
        var ancestor = node.parent
        repeat(MAX_DESCRIPTION_ANCESTORS) {
            val current = ancestor ?: return null
            mediaDescriptionOf(current)?.let { return it }
            ancestor = current.parent
        }
        return null
    }

    private fun mediaDescriptionOf(node: AccessibilityNodeInfo): String? =
        node.contentDescription?.toString()?.trim()?.takeIf(mediaDescription::containsMatchIn)

    private fun visibleNodes(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> =
        root.findAccessibilityNodeInfosByViewId(ID_PREFIX + id).filter { it.isVisibleToUser }

    private fun boxOf(node: AccessibilityNodeInfo): Box {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return Box(rect.left, rect.top, rect.right, rect.bottom)
    }
}

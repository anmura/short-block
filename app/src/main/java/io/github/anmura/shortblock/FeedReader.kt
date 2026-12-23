package io.github.anmura.shortblock

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Finds feed posts and videos in Instagram by their view ids. */
object FeedReader {

    private const val ID_PREFIX = "$INSTAGRAM_PACKAGE:id/"
    private const val MAX_DESCRIPTION_ANCESTORS = 4
    private val mediaDescription = Regex("""\b(reel|video|clip) by """, RegexOption.IGNORE_CASE)

    // Ids seen in diagnostics reports from Instagram (December 2026).
    private val feedMarkerIds = listOf("row_feed_profile_header", "row_feed_photo_profile_name", "row_feed_button_like")

    fun isFeed(root: AccessibilityNodeInfo): Boolean = feedMarkerIds.any { visibleNodes(root, it).isNotEmpty() }

    fun headers(root: AccessibilityNodeInfo): List<FeedPostHeader> {
        val followButtons = visibleNodes(root, "inline_follow_button").map(::boxOf)
        val names = visibleNodes(root, "row_feed_photo_profile_name").map { boxOf(it) to it.text?.toString()?.trim() }
        return visibleNodes(root, "row_feed_profile_header").map { node ->
            val box = boxOf(node)
            FeedPostHeader(
                box = box,
                author = names.firstOrNull { (nameBox, _) -> box.containsCenterOf(nameBox) }?.second,
                offersFollow = followButtons.any(box::containsCenterOf),
            )
        }
    }

    /** The screen above Instagram's bottom tab bar. */
    fun feedArea(root: AccessibilityNodeInfo): Box {
        val screen = boxOf(root)
        val tabBarTop = visibleNodes(root, "tab_bar").minOfOrNull { boxOf(it).top } ?: return screen
        return screen.copy(bottom = minOf(screen.bottom, tabBarTop))
    }

    fun videos(root: AccessibilityNodeInfo): List<FeedVideo> =
        visibleNodes(root, "video_container").map { FeedVideo(boxOf(it), mediaDescriptionNear(it)) }

    /** Only the positions of videos: one cheap query, made on every frame while the feed moves. */
    fun videoBoxes(root: AccessibilityNodeInfo): List<Box> = visibleNodes(root, "video_container").map(::boxOf)

    fun buttonRows(root: AccessibilityNodeInfo): List<Box> = visibleNodes(root, "row_feed_view_group_buttons").map(::boxOf)

    /** The video or one of its parents describes the media, e.g. "suggested reel by Name, 21 313 likes". */
    private fun mediaDescriptionNear(node: AccessibilityNodeInfo): String? {
        var current: AccessibilityNodeInfo? = node
        repeat(MAX_DESCRIPTION_ANCESTORS + 1) {
            val description = current?.contentDescription?.toString()?.trim()
            if (description != null && mediaDescription.containsMatchIn(description)) return description
            current = current?.parent ?: return null
        }
        return null
    }

    private fun visibleNodes(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> =
        root.findAccessibilityNodeInfosByViewId(ID_PREFIX + id).filter { it.isVisibleToUser }

    private fun boxOf(node: AccessibilityNodeInfo): Box {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return Box(rect.left, rect.top, rect.right, rect.bottom)
    }
}

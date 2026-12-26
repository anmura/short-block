package io.github.anmura.shortblock

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Finds feed posts and videos in Instagram by their view ids. */
object FeedReader {

    private const val ID_PREFIX = "$INSTAGRAM_PACKAGE:id/"
    private const val MAX_DESCRIPTION_ANCESTORS = 4
    private const val MAX_DESCRIPTION_DESCENDANTS = 40
    private const val MAX_TOP_BAR_NODES = 600
    private const val MAX_TOP_BAR_LINES = 25
    private val mediaDescription = Regex("""\b(reel|video|clip|photo)( \d+ of \d+)? by """, RegexOption.IGNORE_CASE)

    // Media of a post: a video, a photo, and videos and photos inside a carousel.
    // Nested ones are merged into the outermost by FeedCurtainRules.
    private val mediaIds = listOf("video_container", "media_group", "carousel_video_media_group", "carousel_image_media_group")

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
        return FeedCurtainRules.markFriendActivity(headers, friendActivityLabels(root), feedArea(root).bottom)
    }

    /** The "Following" tab at the top of the home feed, if it is on screen. */
    fun followingTab(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val topLimit = topBarLimit(root)
        return followingTabLabels
            .flatMap { root.findAccessibilityNodeInfosByText(it) }
            .filter { it.isVisibleToUser && boxOf(it).top < topLimit }
            .firstOrNull { node -> isFollowingTabLabel(labelOf(node)) }
    }

    /**
     * "Following" also appears as a button state on profiles and posts, so only a label
     * that is the tab name itself counts, optionally followed by tab details:
     * "Following", "Following, tab 2 of 2".
     */
    fun isFollowingTabLabel(label: String?): Boolean {
        val text = label?.trim()?.lowercase() ?: return false
        return followingTabLabels.any { name -> text == name || text.startsWith("$name,") || text.startsWith("$name ") && "tab" in text }
    }

    /** Every labelled or tappable view at the top of the screen, for the diagnostics report. */
    fun topBarLines(root: AccessibilityNodeInfo): List<String> {
        val topLimit = topBarLimit(root)
        val lines = mutableListOf<String>()
        val queue = ArrayDeque(listOf(root))
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_TOP_BAR_NODES && lines.size < MAX_TOP_BAR_LINES) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            for (index in 0 until node.childCount) node.getChild(index)?.let(queue::add)
            val box = boxOf(node)
            if (box.top >= topLimit || box.isEmpty) continue
            val text = node.text?.toString()?.trim()?.take(40)
            val description = node.contentDescription?.toString()?.trim()?.take(40)
            if (text.isNullOrEmpty() && description.isNullOrEmpty() && !node.isClickable) continue
            val parts = listOfNotNull(
                "y=${box.top}..${box.bottom} x=${box.left}..${box.right}",
                node.viewIdResourceName?.substringAfter(":id/"),
                node.className?.toString()?.substringAfterLast('.'),
                text?.takeIf { it.isNotEmpty() }?.let { "текст «$it»" },
                description?.takeIf { it.isNotEmpty() }?.let { "описание «$it»" },
                "нажимается".takeIf { node.isClickable },
                "выбрано".takeIf { node.isSelected },
            )
            lines += parts.joinToString(", ")
        }
        return lines
    }

    private fun topBarLimit(root: AccessibilityNodeInfo): Int {
        val screen = boxOf(root)
        return screen.top + screen.height / 4
    }

    private fun labelOf(node: AccessibilityNodeInfo): String? = (node.text ?: node.contentDescription)?.toString()

    /** Instagram's Home button in the bottom tab bar; tapping it on the feed scrolls to the top. */
    fun homeTab(root: AccessibilityNodeInfo): AccessibilityNodeInfo? = visibleNodes(root, "feed_tab").firstOrNull()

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
        mediaIds.flatMap { visibleNodes(root, it) }.map { FeedVideo(boxOf(it), mediaDescriptionNear(it)) }

    /** Only the positions of videos: one cheap query, made on every frame while the feed moves. */
    fun videoBoxes(root: AccessibilityNodeInfo): List<Box> = mediaIds.flatMap { visibleNodes(root, it) }.map(::boxOf)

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

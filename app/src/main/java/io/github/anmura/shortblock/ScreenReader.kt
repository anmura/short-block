package io.github.anmura.shortblock

import android.view.accessibility.AccessibilityNodeInfo

/** Turns the accessibility node tree of a window into a [ScreenSnapshot]. */
object ScreenReader {

    private const val MAX_NODES = 2000
    private const val MAX_DESCRIPTION_LENGTH = 80

    fun read(root: AccessibilityNodeInfo): ScreenSnapshot {
        val viewIds = mutableSetOf<String>()
        val descriptions = mutableListOf<String>()

        visitVisibleNodes(root) { node ->
            node.viewIdResourceName?.let { viewIds.add(it.substringAfter(":id/")) }
            node.contentDescription?.let {
                descriptions.add(it.toString().take(MAX_DESCRIPTION_LENGTH).lowercase())
            }
            false
        }

        return ScreenSnapshot(
            packageName = root.packageName?.toString().orEmpty(),
            viewIds = viewIds,
            descriptions = descriptions,
        )
    }

    /** The first visible node that can scroll forward, usually the feed list. */
    fun findScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        visitVisibleNodes(root) { node ->
            if (node.isScrollable) found = node
            found != null
        }
        return found
    }

    /** Breadth-first walk over visible nodes; stops when [visit] returns true. */
    private fun visitVisibleNodes(root: AccessibilityNodeInfo, visit: (AccessibilityNodeInfo) -> Boolean) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue
            if (visit(node)) return
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::add)
            }
        }
    }
}

package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Watches Instagram and YouTube screens. Full-screen Reels and Shorts are closed
 * with the Back action and replaced by the shame screen; Reels inside the
 * Instagram feed are scrolled past. A Reel opened from a Direct chat may play,
 * but swiping to the next one closes it.
 */
class BlockerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val directReels = DirectReelGate()
    private lateinit var prefs: Prefs
    private lateinit var overlay: ShameOverlay

    private var inspectionScheduled = false
    private var lastBlockAt = 0L

    private val inspection = Runnable {
        inspectionScheduled = false
        inspectActiveWindow()
    }

    override fun onServiceConnected() {
        prefs = Prefs(this)
        // After the shame screen closes, check again in case the video is still open.
        overlay = ShameOverlay(this, onDismiss = ::scheduleInspection)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val packageName = event.packageName?.toString() ?: return
        if (packageName !in WATCHED_PACKAGES) return
        if (isSwipeToNextDirectReel(event)) {
            blockFullscreenVideo(SystemClock.elapsedRealtime())
            return
        }
        scheduleInspection()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (::overlay.isInitialized) overlay.hide()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Content events arrive in bursts; inspect the screen once per burst. */
    private fun scheduleInspection() {
        if (inspectionScheduled) return
        inspectionScheduled = true
        handler.postDelayed(inspection, INSPECTION_DELAY_MS)
    }

    private fun isSwipeToNextDirectReel(event: AccessibilityEvent): Boolean {
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return false
        if (event.packageName?.toString() != INSTAGRAM_PACKAGE || overlay.isShowing) return false
        val now = SystemClock.elapsedRealtime()
        if (now - lastBlockAt < BLOCK_COOLDOWN_MS) return false
        val viewId = event.source?.viewIdResourceName?.substringAfter(":id/") ?: return false
        return ScreenDetector.isInstagramReelPager(viewId) && directReels.isSwipeToNextReel(now)
    }

    private fun inspectActiveWindow() {
        if (overlay.isShowing) return
        val root = rootInActiveWindow ?: return
        val packageName = root.packageName?.toString() ?: return
        if (packageName !in WATCHED_PACKAGES) return

        val screen = ScreenReader.read(root)
        val verdict = ScreenDetector.verdict(screen, prefs.blockSettings())
        if (prefs.diagnosticsEnabled) prefs.saveDiagnostics(screen, verdict)
        if (packageName == INSTAGRAM_PACKAGE && verdict != Verdict.FULLSCREEN_SHORT_VIDEO) {
            directReels.onOtherScreen(screen)
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastBlockAt < BLOCK_COOLDOWN_MS) return

        when (verdict) {
            Verdict.ALLOW -> Unit
            Verdict.FULLSCREEN_SHORT_VIDEO -> {
                val fromChat = packageName == INSTAGRAM_PACKAGE &&
                    prefs.allowReelsFromChats &&
                    directReels.allowsReel(screen, now)
                if (!fromChat) blockFullscreenVideo(now)
            }
            Verdict.FEED_SHORT_VIDEO -> {
                lastBlockAt = now
                skipFeedItem(root)
            }
        }
    }

    private fun blockFullscreenVideo(now: Long) {
        lastBlockAt = now
        directReels.onReelBlocked()
        performGlobalAction(GLOBAL_ACTION_BACK)
        overlay.show(prefs.recordBlock())
    }

    private fun skipFeedItem(root: AccessibilityNodeInfo) {
        val feed = ScreenReader.findScrollable(root) ?: return
        if (!feed.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return
        prefs.recordBlock()
        Toast.makeText(this, "Рилс в ленте пропущен", Toast.LENGTH_SHORT).show()
    }

    private companion object {
        val WATCHED_PACKAGES = setOf(INSTAGRAM_PACKAGE, YOUTUBE_PACKAGE)
        const val INSPECTION_DELAY_MS = 250L
        const val BLOCK_COOLDOWN_MS = 1200L
    }
}

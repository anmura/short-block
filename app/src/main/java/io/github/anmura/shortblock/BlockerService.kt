package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * Watches Instagram and YouTube screens. Full-screen Reels and Shorts are covered
 * by the shame screen and closed with the Back action. Videos in the Instagram
 * feed from accounts the user does not follow get a curtain. A Reel opened from
 * a Direct chat may play, but swiping to the next one closes it.
 */
class BlockerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val directReels = DirectReelGate()
    private lateinit var prefs: Prefs
    private lateinit var overlay: ShameOverlay
    private lateinit var curtains: FeedCurtains
    private lateinit var curtainRules: FeedCurtainRules
    private lateinit var sound: SoundGuard

    private var inspectionScheduled = false
    private var lastInspectionAt = 0L
    private var curtainUpdateScheduled = false
    private var lastBlockAt = 0L
    private var feedDecisions: List<FeedVideoDecision> = emptyList()
    private var feedHeaders: List<FeedPostHeader> = emptyList()

    private val inspection = Runnable {
        inspectionScheduled = false
        lastInspectionAt = SystemClock.uptimeMillis()
        inspectActiveWindow()
    }

    private val curtainUpdate = Runnable {
        curtainUpdateScheduled = false
        updateCurtains()
    }

    override fun onServiceConnected() {
        prefs = Prefs(this)
        sound = SoundGuard(this)
        curtains = FeedCurtains(this)
        curtainRules = FeedCurtainRules(tolerancePx = (HEADER_TOLERANCE_DP * resources.displayMetrics.density).toInt())
        overlay = ShameOverlay(this) {
            sound.release(SoundGuard.Reason.SHAME_SCREEN)
            // Check again in case the video is still open, and bring the curtains back.
            scheduleInspection()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val eventPackage = event.packageName?.toString() ?: return
        // Our own windows; any other app may mean the user left Instagram.
        if (eventPackage == packageName) return
        if (eventPackage == INSTAGRAM_PACKAGE) scheduleCurtainUpdate()
        if (isSwipeToNextDirectReel(event)) {
            blockFullscreenVideo(SystemClock.elapsedRealtime())
            return
        }
        scheduleInspection()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (::overlay.isInitialized) {
            curtains.hide()
            overlay.hide()
            sound.releaseAll()
        }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /**
     * Inspects at once on the first event, then at most every [MIN_INSPECTION_INTERVAL_MS]
     * while events keep coming, so a Reel is caught within a fraction of a second.
     */
    private fun scheduleInspection() {
        if (inspectionScheduled) return
        inspectionScheduled = true
        val wait = lastInspectionAt + MIN_INSPECTION_INTERVAL_MS - SystemClock.uptimeMillis()
        handler.postDelayed(inspection, wait.coerceAtLeast(0))
    }

    /** Curtains follow the feed on every scroll event. */
    private fun scheduleCurtainUpdate() {
        if (curtainUpdateScheduled) return
        curtainUpdateScheduled = true
        handler.post(curtainUpdate)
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
        scheduleCurtainUpdate()
        val root = rootInActiveWindow ?: return
        val windowPackage = root.packageName?.toString() ?: return
        if (windowPackage !in WATCHED_PACKAGES) return

        val screen = ScreenReader.read(root)
        val verdict = ScreenDetector.verdict(screen, prefs.blockSettings())
        val isInstagram = windowPackage == INSTAGRAM_PACKAGE
        if (prefs.diagnosticsEnabled) {
            prefs.saveDiagnostics(screen, verdict, if (isInstagram) feedReport() else emptyList())
        }
        if (isInstagram && verdict != Verdict.FULLSCREEN_SHORT_VIDEO) directReels.onOtherScreen(screen)
        if (verdict != Verdict.FULLSCREEN_SHORT_VIDEO) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastBlockAt < BLOCK_COOLDOWN_MS) return
        val fromChat = isInstagram && prefs.allowReelsFromChats && directReels.allowsReel(screen, now)
        if (!fromChat) blockFullscreenVideo(now)
    }

    private fun blockFullscreenVideo(now: Long) {
        lastBlockAt = now
        directReels.onReelBlocked()
        hideCurtains()
        // Cover the video first; Back still reaches Instagram because the overlay never takes focus.
        sound.hold(SoundGuard.Reason.SHAME_SCREEN)
        overlay.show(prefs.recordBlock())
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun updateCurtains() {
        if (!prefs.blockInstagramFeedReels || overlay.isShowing) return hideCurtains()
        // The window may be briefly unavailable while Instagram redraws; keep the curtains.
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != INSTAGRAM_PACKAGE) return hideCurtains()
        val now = SystemClock.uptimeMillis()
        if (!FeedReader.isFeed(root)) {
            // Curtains fade out on their own, so a feed that flickers out of one read does not blink.
            curtains.update(emptyList(), emptyMap(), feedArea = null, now)
            return sound.release(SoundGuard.Reason.FEED_CURTAIN)
        }

        val area = FeedReader.feedArea(root)
        val headers = FeedReader.headers(root)
        feedDecisions = curtainRules.decide(FeedReader.videos(root), headers, FeedReader.buttonRows(root))
        feedHeaders = headers
        val covered = feedDecisions.filter { it.covered }.map { it.video.box }
        val anchorTops = headers
            .filter { it.author != null && it.box.top > area.top && it.box.bottom < area.bottom }
            .associate { requireNotNull(it.author) to it.box.top }
        curtains.update(covered, anchorTops, area, now)
        if (covered.isEmpty()) {
            sound.release(SoundGuard.Reason.FEED_CURTAIN)
        } else {
            sound.hold(SoundGuard.Reason.FEED_CURTAIN)
        }
    }

    private fun feedReport(): List<String> {
        val videos = feedDecisions.map { decision ->
            val action = if (decision.covered) "шторка" else "показано"
            val name = decision.author ?: decision.video.key ?: "без описания"
            "  видео y=${decision.video.box.top}..${decision.video.box.bottom}: $name → $action (${decision.reason})"
        }
        val headers = feedHeaders.map { header ->
            "  шапка y=${header.box.top}..${header.box.bottom}: ${header.author ?: "?"}, Follow: ${header.offersFollow}"
        }
        return videos + headers
    }

    private fun hideCurtains() {
        curtains.hide()
        sound.release(SoundGuard.Reason.FEED_CURTAIN)
    }

    private companion object {
        val WATCHED_PACKAGES = setOf(INSTAGRAM_PACKAGE, YOUTUBE_PACKAGE)
        const val MIN_INSPECTION_INTERVAL_MS = 120L
        const val BLOCK_COOLDOWN_MS = 1200L
        const val HEADER_TOLERANCE_DP = 24
    }
}

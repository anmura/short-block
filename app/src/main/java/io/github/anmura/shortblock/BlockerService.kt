package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Watches Instagram and YouTube screens. Full-screen Reels and Shorts are covered
 * by the shame screen and closed with the Back action. Videos in the Instagram
 * feed from accounts the user does not follow get a curtain. A Reel opened from
 * a Direct chat may play, but swiping to the next one closes it.
 */
class BlockerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val directReels = DirectReelGate()
    private val followingTab = FollowingTabSwitcher()
    private var followingTabStatus = "не искали"
    private var topBarLines = emptyList<String>()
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
    private var feedLabels: List<Box> = emptyList()
    private var feedArea: Box? = null
    private var feedDimmed = false

    private var polling = false
    private var lastPollAt = 0L
    private var lastFeedMotionAt = 0L
    private val pollFrame = Choreographer.FrameCallback { pollFeed() }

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
        if (eventPackage == INSTAGRAM_PACKAGE) {
            // While polling, curtains follow every frame and new videos are decided there.
            if (!polling) scheduleCurtainUpdate()
            if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) startPolling()
        }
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
        Choreographer.getInstance().removeFrameCallback(pollFrame)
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

    /**
     * Android reports scrolling only about ten times a second. While the feed moves,
     * ask Instagram where the videos are on every frame instead, so curtains keep up.
     */
    private fun startPolling() {
        lastFeedMotionAt = SystemClock.uptimeMillis()
        if (polling) return
        polling = true
        Choreographer.getInstance().postFrameCallback(pollFrame)
    }

    private fun pollFeed() {
        val now = SystemClock.uptimeMillis()
        if (now - lastFeedMotionAt > POLL_IDLE_MS) {
            polling = false
            return
        }
        // Displays may run at 120 Hz; 60 queries a second are enough and spare Instagram.
        if (now - lastPollAt >= MIN_POLL_INTERVAL_MS) {
            lastPollAt = now
            if (!followFeed(now)) {
                polling = false
                return
            }
        }
        Choreographer.getInstance().postFrameCallback(pollFrame)
    }

    /** Moves curtains to where the videos are now; false when there is no feed to follow. */
    private fun followFeed(now: Long): Boolean {
        if (!prefs.blockInstagramFeedReels || overlay.isShowing) return false
        val root = rootInActiveWindow ?: return true
        if (root.packageName?.toString() != INSTAGRAM_PACKAGE) return false

        val boxes = FeedReader.videoBoxes(root)
        val moved = curtainRules.follow(boxes, feedDecisions, maxShiftPx = resources.displayMetrics.heightPixels / 3)
        if (moved == null) {
            // A video came into view: decide about it with its header.
            updateCurtains()
            lastFeedMotionAt = now
            return true
        }
        if (moved.map { it.video.box } != feedDecisions.map { it.video.box }) lastFeedMotionAt = now
        feedDecisions = moved
        showCurtains(emptyMap(), now)
        return true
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
        followingTab.onWindowInFront(windowPackage, SystemClock.uptimeMillis())
        if (windowPackage !in WATCHED_PACKAGES) return
        if (windowPackage == INSTAGRAM_PACKAGE) switchToFollowingFeed(root)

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

    private fun switchToFollowingFeed(root: AccessibilityNodeInfo) {
        if (!prefs.openFollowingFeed || !followingTab.shouldSwitch(SystemClock.uptimeMillis())) return
        if (!FeedReader.isFeed(root)) return
        val tab = FeedReader.followingTab(root) ?: run {
            if (prefs.diagnosticsEnabled) topBarLines = FeedReader.topBarLines(root)
            val home = FeedReader.homeTab(root)?.let(FeedReader::clickableSelfOrParent)
            followingTabStatus = if (home != null && followingTab.takeScrollToTop() && home.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                "не видна, лента прокручена наверх"
            } else {
                "не найдена"
            }
            return
        }
        topBarLines = emptyList()
        val target = FeedReader.clickableSelfOrParent(tab)
        followingTabStatus = when {
            tab.isSelected || target?.isSelected == true -> "уже выбрана"
            target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true -> "нажата"
            else -> "найдена, но не нажимается"
        }
        followingTab.onDone()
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
            curtains.update(emptyList(), emptyMap(), feedArea = null, dimmed = false, now = now)
            return sound.release(SoundGuard.Reason.FEED_CURTAIN)
        }

        val area = FeedReader.feedArea(root)
        val headers = FeedReader.headers(root)
        feedDecisions = curtainRules.decide(FeedReader.videos(root), headers, FeedReader.buttonRows(root))
        feedHeaders = headers
        if (prefs.diagnosticsEnabled) feedLabels = FeedReader.friendActivityLabels(root)
        feedArea = area
        feedDimmed = FeedReader.isDimmed(root)
        val anchorTops = headers
            .filter { it.author != null && it.box.top > area.top && it.box.bottom < area.bottom }
            .associate { requireNotNull(it.author) to it.box.top }
        showCurtains(anchorTops, now)
    }

    private fun showCurtains(anchorTops: Map<String, Int>, now: Long) {
        val covered = feedDecisions.filter { it.covered }.map { it.cover }.filterNot { it.isEmpty }
        curtains.update(covered, anchorTops, feedArea, feedDimmed, now)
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
            val box = decision.video.box
            val cover = decision.cover
            "  видео y=${box.top}..${box.bottom}, шторка y=${cover.top}..${cover.bottom}: $name → $action (${decision.reason})"
        }
        val headers = feedHeaders.map { header ->
            "  шапка y=${header.box.top}..${header.box.bottom}: ${header.author ?: "?"}, " +
                "Follow: ${header.offersFollow}, лайк друга: ${header.likedByFriend}"
        }
        val labels = feedLabels.map { "  «лайкнул/прокомментировал» y=${it.top}..${it.bottom}" }
        val topBar = if (topBarLines.isEmpty()) emptyList() else listOf("  верх экрана при поиске вкладки:") + topBarLines.map { "    $it" }
        return videos + headers + labels + "  вкладка Following: $followingTabStatus" + topBar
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
        const val MIN_POLL_INTERVAL_MS = 14L
        const val POLL_IDLE_MS = 300L
    }
}

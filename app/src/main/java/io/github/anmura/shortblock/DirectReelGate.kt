package io.github.anmura.shortblock

/**
 * Lets a Reel opened from an Instagram Direct chat play, but not the Reels after it.
 *
 * The gate remembers whether the last real Instagram screen was a chat. A Reel
 * opened from there starts a session tied to that Reel's author; swiping to
 * another Reel changes the author or scrolls the Reel pager, which ends it.
 */
class DirectReelGate {

    private class Session(val startedAt: Long, var signature: String?)

    private var lastScreenWasChat = false
    private var session: Session? = null

    /** Call for every Instagram screen that is not a full-screen Reel. */
    fun onOtherScreen(screen: ScreenSnapshot) {
        session = null
        if (ScreenDetector.isInstagramDirectChat(screen)) {
            lastScreenWasChat = true
        } else if (screen.viewIds.size >= MIN_IDS_OF_REAL_SCREEN) {
            // Transitions between screens show only a few views; ignore those.
            lastScreenWasChat = false
        }
    }

    /** Whether the full-screen Reel on [screen] may stay open. */
    fun allowsReel(screen: ScreenSnapshot, now: Long): Boolean {
        val signature = ScreenDetector.reelSignature(screen)
        val current = session
        if (current == null) {
            if (!lastScreenWasChat) return false
            session = Session(startedAt = now, signature = signature)
            return true
        }
        if (signature == null) return true
        if (current.signature == null) {
            current.signature = signature
            return true
        }
        return signature == current.signature
    }

    /** The Reel pager scrolled; true when that means a swipe to the next Reel. */
    fun isSwipeToNextReel(now: Long): Boolean {
        val current = session ?: return false
        // The pager also reports a scroll while the first Reel settles.
        return now - current.startedAt > SWIPE_GRACE_MS
    }

    /** Back returns to the chat, so the next Reel opened there is allowed again. */
    fun onReelBlocked() {
        session = null
    }

    private companion object {
        const val MIN_IDS_OF_REAL_SCREEN = 15
        const val SWIPE_GRACE_MS = 1500L
    }
}

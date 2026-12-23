package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.WindowManager

/**
 * One transparent full-screen window that draws light curtains with a crossed-out
 * circle over feed videos. It lets touches through, so the feed still scrolls, and
 * stays in place while Instagram is open, so curtains never blink on and off.
 */
class FeedCurtains(private val service: AccessibilityService) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val tracker = CurtainTracker()
    private var view: CurtainView? = null

    /** Uses [SystemClock.uptimeMillis] as [now]. */
    fun update(covered: List<Box>, anchorTops: Map<String, Int>, feedArea: Box?, now: Long) {
        tracker.update(covered, anchorTops, now)
        val curtainView = view ?: if (covered.isEmpty()) return else addWindow()
        curtainView.feedArea = feedArea
        curtainView.invalidate()
    }

    fun hide() {
        tracker.clear()
        view?.let(windowManager::removeView)
        view = null
    }

    private fun addWindow(): CurtainView {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return CurtainView(service, tracker).also {
            windowManager.addView(it, params)
            view = it
        }
    }

    private class CurtainView(context: Context, private val tracker: CurtainTracker) : View(context) {

        /** Curtains are clipped to the feed so they never cover the tab bar. */
        var feedArea: Box? = null

        private val paper = Paint().apply { color = Color.parseColor("#F4F1EA") }
        private val icon = requireNotNull(context.getDrawable(R.drawable.ic_blocked))
        private val iconSize = (ICON_DP * resources.displayMetrics.density).toInt()
        private val location = IntArray(2)
        private val nextFrame = Choreographer.FrameCallback { invalidate() }

        override fun onDraw(canvas: Canvas) {
            val now = SystemClock.uptimeMillis()
            getLocationOnScreen(location)
            val (offsetX, offsetY) = location
            for (box in tracker.boxesAt(now, maxLead = height * MAX_LEAD_PERCENT / 100)) {
                val visible = feedArea?.let(box::intersect) ?: box
                if (visible.isEmpty) continue
                val left = visible.left - offsetX
                val top = visible.top - offsetY
                canvas.drawRect(left.toFloat(), top.toFloat(), (left + visible.width).toFloat(), (top + visible.height).toFloat(), paper)

                val size = minOf(iconSize, minOf(visible.width, visible.height) / 2)
                val iconLeft = left + (visible.width - size) / 2
                val iconTop = top + (visible.height - size) / 2
                icon.setBounds(iconLeft, iconTop, iconLeft + size, iconTop + size)
                icon.draw(canvas)
            }
            if (tracker.isAnimating(now)) Choreographer.getInstance().postFrameCallback(nextFrame)
        }

        override fun onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(nextFrame)
            super.onDetachedFromWindow()
        }

        private companion object {
            const val ICON_DP = 96
            const val MAX_LEAD_PERCENT = 60
        }
    }
}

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
 * One transparent full-screen window that draws greyish curtains with a crossed-out
 * circle over feed videos. It lets touches through, so the feed still scrolls, and
 * stays in place while Instagram is open, so curtains never blink on and off.
 */
class FeedCurtains(private val service: AccessibilityService) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val tracker = CurtainTracker()
    private var view: CurtainView? = null

    /** Uses [SystemClock.uptimeMillis] as [now]. */
    fun update(covered: List<Box>, anchorTops: Map<String, Int>, feedArea: Box?, dimmed: Boolean, now: Long) {
        tracker.update(covered, anchorTops, now)
        val curtainView = view ?: if (covered.isEmpty()) return else addWindow()
        curtainView.feedArea = feedArea
        curtainView.dimmed = dimmed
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

        /** Darkened together with the feed while Instagram dims it behind a sheet. */
        var dimmed = false

        private val paper = Paint()
        private val icon = requireNotNull(context.getDrawable(R.drawable.ic_blocked)).mutate()
        private val iconSize = (ICON_DP * resources.displayMetrics.density).toInt()
        private val location = IntArray(2)
        private val nextFrame = Choreographer.FrameCallback { invalidate() }

        override fun onDraw(canvas: Canvas) {
            val now = SystemClock.uptimeMillis()
            getLocationOnScreen(location)
            val (offsetX, offsetY) = location
            paper.color = if (dimmed) DIMMED_CURTAIN else CURTAIN
            icon.alpha = if (dimmed) DIMMED_ICON_ALPHA else 255
            for (box in tracker.boxesAt(now, maxLead = height * MAX_LEAD_PERCENT / 100)) {
                val visible = feedArea?.let(box::intersect) ?: box
                if (visible.isEmpty) continue
                val left = visible.left - offsetX
                val top = visible.top - offsetY
                canvas.drawRect(left.toFloat(), top.toFloat(), (left + visible.width).toFloat(), (top + visible.height).toFloat(), paper)

                // A fixed-size icon in the middle of the visible part, cut off at the edges.
                val iconLeft = left + (visible.width - iconSize) / 2
                val iconTop = top + (visible.height - iconSize) / 2
                icon.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
                canvas.save()
                canvas.clipRect(left, top, left + visible.width, top + visible.height)
                icon.draw(canvas)
                canvas.restore()
            }
            if (tracker.isAnimating(now)) Choreographer.getInstance().postFrameCallback(nextFrame)
        }

        override fun onDetachedFromWindow() {
            Choreographer.getInstance().removeFrameCallback(nextFrame)
            super.onDetachedFromWindow()
        }

        private companion object {
            val CURTAIN = Color.parseColor("#DED8CC")
            val DIMMED_CURTAIN = Color.parseColor("#6F6C66")
            const val DIMMED_ICON_ALPHA = 110
            const val ICON_DP = 88
            const val MAX_LEAD_PERCENT = 60
        }
    }
}

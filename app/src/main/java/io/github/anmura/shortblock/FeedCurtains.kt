package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * Light windows with a crossed-out circle laid exactly over feed videos.
 * They let touches through, so the feed still scrolls under them.
 */
class FeedCurtains(private val service: AccessibilityService) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private val shown = mutableListOf<Pair<FrameLayout, Box>>()

    fun show(boxes: List<Box>) {
        boxes.forEachIndexed { index, box ->
            if (index < shown.size) {
                move(index, box)
            } else {
                add(box)
            }
        }
        while (shown.size > boxes.size) {
            windowManager.removeView(shown.removeAt(shown.lastIndex).first)
        }
    }

    fun hide() = show(emptyList())

    private fun add(box: Box) {
        val icon = ImageView(service).apply {
            setImageResource(R.drawable.ic_blocked)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Видео скрыто"
        }
        val curtain = FrameLayout(service).apply {
            setBackgroundColor(PAPER)
            addView(icon, FrameLayout.LayoutParams(iconSize(box), iconSize(box), Gravity.CENTER))
        }
        windowManager.addView(curtain, paramsFor(box))
        shown.add(curtain to box)
    }

    private fun move(index: Int, box: Box) {
        val (curtain, current) = shown[index]
        if (current == box) return
        val icon = curtain.getChildAt(0)
        icon.layoutParams = FrameLayout.LayoutParams(iconSize(box), iconSize(box), Gravity.CENTER)
        windowManager.updateViewLayout(curtain, paramsFor(box))
        shown[index] = curtain to box
    }

    private fun iconSize(box: Box): Int = minOf((ICON_DP * density).toInt(), minOf(box.width, box.height) / 2)

    private fun paramsFor(box: Box) = WindowManager.LayoutParams(
        box.width,
        box.height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.OPAQUE,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = box.left
        y = box.top
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    private companion object {
        val PAPER = Color.parseColor("#F4F1EA")
        const val ICON_DP = 96
    }
}

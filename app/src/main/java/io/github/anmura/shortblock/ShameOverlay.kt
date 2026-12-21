package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full-screen window drawn over other apps by the accessibility service.
 * The close button unlocks after a short countdown.
 */
class ShameOverlay(
    private val service: AccessibilityService,
    private val onDismiss: () -> Unit,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val density = service.resources.displayMetrics.density
    private var overlayView: View? = null

    val isShowing: Boolean
        get() = overlayView != null

    fun show(attemptsToday: Int) {
        if (overlayView != null) return

        val closeButton = Button(service).apply {
            setTextColor(Color.WHITE)
            isAllCaps = false
            textSize = 16f
            background = roundedBackground(Color.parseColor("#C62828"))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { hide() }
        }

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(Color.parseColor("#212121"))
            setPadding(dp(24), dp(28), dp(24), dp(24))
            addView(text(ShameMessages.title(attemptsToday), sizeSp = 28f, bold = true))
            addView(text(ShameMessages.randomMessage(), sizeSp = 18f), spaced(dp(16)))
            addView(
                text("Попытка №$attemptsToday за сегодня", sizeSp = 14f, color = Color.parseColor("#BDBDBD")),
                spaced(dp(16)),
            )
            addView(closeButton, spaced(dp(24)).apply { width = ViewGroup.LayoutParams.MATCH_PARENT })
        }

        val root = FrameLayout(service).apply {
            setBackgroundColor(Color.argb(235, 0, 0, 0))
            addView(
                card,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER,
                ).apply { setMargins(dp(24), 0, dp(24), 0) },
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        windowManager.addView(root, params)
        overlayView = root
        startCountdown(closeButton, CLOSE_DELAY_SECONDS)
    }

    fun hide() {
        val view = overlayView ?: return
        handler.removeCallbacksAndMessages(null)
        windowManager.removeView(view)
        overlayView = null
        onDismiss()
    }

    private fun startCountdown(button: Button, secondsLeft: Int) {
        if (secondsLeft <= 0) {
            button.isEnabled = true
            button.text = "Закрыть и заняться делом"
            return
        }
        button.isEnabled = false
        button.text = "Подумай ещё $secondsLeft с…"
        handler.postDelayed({ startCountdown(button, secondsLeft - 1) }, 1000)
    }

    private fun text(
        value: String,
        sizeSp: Float,
        bold: Boolean = false,
        color: Int = Color.WHITE,
    ) = TextView(service).apply {
        text = value
        textSize = sizeSp
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun spaced(topMargin: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply { this.topMargin = topMargin }

    private fun roundedBackground(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(20).toFloat()
    }

    private fun dp(value: Int) = (value * density).toInt()

    private companion object {
        const val CLOSE_DELAY_SECONDS = 5
    }
}

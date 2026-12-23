package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Full-screen light window drawn over other apps by the accessibility service:
 * a random phrase in a random font, the attempt counter and a close button.
 */
class ShameOverlay(
    private val service: AccessibilityService,
    private val onDismiss: () -> Unit,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private var overlayView: View? = null
    private var lastPhrase: String? = null
    private var lastFont: ShameFont? = null

    val isShowing: Boolean
        get() = overlayView != null

    fun show(attemptsToday: Int) {
        if (overlayView != null) return

        val font = ShameFonts.random(lastFont).also { lastFont = it }
        val phrase = ShameMessages.random(lastPhrase).also { lastPhrase = it }
        val typeface = ShameFonts.typeface(service.assets, font)

        val closeButton = ImageView(service).apply {
            setImageResource(R.drawable.ic_close)
            contentDescription = "Закрыть"
            scaleType = ImageView.ScaleType.CENTER
            background = GradientDrawable().apply { setStroke(dp(3), INK) }
            setOnClickListener { hide() }
        }

        val phraseView = TextView(service).apply {
            text = phrase
            setTextColor(INK)
            this.typeface = typeface
            isAllCaps = font.allCaps
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setLineSpacing(0f, font.lineSpacing)
            setAutoSizeTextTypeUniformWithConfiguration(MIN_PHRASE_SP, font.maxPhraseSp, 1, TypedValue.COMPLEX_UNIT_SP)
        }

        val counterView = TextView(service).apply {
            text = "попытка №$attemptsToday за сегодня"
            setTextColor(ACCENT)
            this.typeface = typeface
            isAllCaps = font.allCaps
            textSize = font.counterSp
        }

        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PAPER)
            setPadding(dp(24), dp(56), dp(24), dp(40))
            addView(
                closeButton,
                LinearLayout.LayoutParams(dp(52), dp(52)).apply { gravity = Gravity.END },
            )
            addView(
                phraseView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    topMargin = dp(16)
                    bottomMargin = dp(16)
                },
            )
            addView(counterView)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Not focusable, so the Back action reaches the app underneath.
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.OPAQUE,
        )
        windowManager.addView(root, params)
        overlayView = root
    }

    fun hide() {
        val view = overlayView ?: return
        windowManager.removeView(view)
        overlayView = null
        onDismiss()
    }

    private fun dp(value: Int) = (value * density).toInt()

    private companion object {
        val PAPER = Color.parseColor("#F4F1EA")
        val INK = Color.parseColor("#111111")
        val ACCENT = Color.parseColor("#A32D2D")
        const val MIN_PHRASE_SP = 16
    }
}

package io.github.anmura.shortblock

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Status, settings and Honor setup instructions. Built in code to avoid UI dependencies. */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(content)
        })
    }

    override fun onResume() {
        super.onResume()
        // Rebuild on every return so the status reflects changes made in system settings.
        render()
    }

    private fun render() {
        content.removeAllViews()

        heading("Short Block", sizeSp = 28f)
        renderServiceStatus()
        paragraph("Сегодня заблокировано: ${prefs.blockedToday} · Всего: ${prefs.blockedTotal}")
        if (prefs.diagnosticsEnabled) copyReportButton()

        heading("Что блокировать")
        toggle("Reels в Instagram", prefs.blockInstagramReels) { prefs.blockInstagramReels = it }
        toggle("Шторка на видео в ленте от тех, на кого нет подписки", prefs.blockInstagramFeedReels) { prefs.blockInstagramFeedReels = it }
        toggle("Открывать ленту подписок (Following) при входе в Instagram", prefs.openFollowingFeed) {
            prefs.openFollowingFeed = it
        }
        toggle("Shorts в YouTube", prefs.blockYoutubeShorts) { prefs.blockYoutubeShorts = it }
        toggle("Пускать рилсы из переписки (без пролистывания)", prefs.allowReelsFromChats) {
            prefs.allowReelsFromChats = it
        }
        paragraph(
            "Stories в Instagram и обычные видео в YouTube не блокируются. Рилс, присланный в Direct, " +
                "откроется, но при попытке листать дальше вы вернётесь в чат.",
        )

        renderHonorSetup()
        renderDiagnostics()

        paragraph("Версия ${BuildConfig.VERSION_NAME}")
    }

    private fun renderServiceStatus() {
        if (isBlockerServiceEnabled()) {
            paragraph("✅ Блокировка включена")
            return
        }
        paragraph("❌ Блокировка выключена. Включите службу «Short Block» в настройках специальных возможностей.")
        button("Открыть специальные возможности") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        paragraph(
            "Если переключатель серый: «Сведения о приложении» → ⋮ (вверху справа) → " +
                "«Разрешить ограниченные настройки», затем попробуйте снова.",
        )
        button("Сведения о приложении") { openAppDetails() }
    }

    private fun renderHonorSetup() {
        heading("Настройка Honor")
        paragraph(
            "MagicOS закрывает фоновые службы, чтобы экономить батарею. Чтобы блокировка не отключалась:\n" +
                "1. Разрешите работу без ограничений батареи (кнопка ниже).\n" +
                "2. Настройки → Батарея → Запуск приложений → Short Block → «Управлять вручную», " +
                "включите все три переключателя.\n" +
                "3. В списке недавних приложений потяните карточку Short Block вниз, чтобы закрепить её.",
        )
        val powerManager = getSystemService(PowerManager::class.java)
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            paragraph("✅ Ограничения батареи сняты")
        } else {
            button("Снять ограничения батареи") { requestIgnoreBatteryOptimizations() }
        }
    }

    private fun renderDiagnostics() {
        heading("Диагностика")
        paragraph(
            "Если Instagram или YouTube обновились и блокировка перестала срабатывать, включите диагностику, " +
                "откройте рилс или шортс и вернитесь сюда. Скопируйте отчёт для разработчика.",
        )
        toggle("Записывать элементы экрана", prefs.diagnosticsEnabled) {
            prefs.diagnosticsEnabled = it
            render()
        }
        if (!prefs.diagnosticsEnabled) return

        copyReportButton()
        paragraph(prefs.diagnostics().ifEmpty { "Пока пусто: откройте Instagram или YouTube." }).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(true)
        }
    }

    private fun copyReportButton() {
        button("Скопировать отчёт") {
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("Short Block", prefs.diagnostics()))
            Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show()
        }
    }

    private fun isBlockerServiceEnabled(): Boolean {
        val accessibilityManager = getSystemService(AccessibilityManager::class.java)
        return accessibilityManager
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { info ->
                val service = info.resolveInfo.serviceInfo
                service.packageName == packageName && service.name == BlockerService::class.java.name
            }
    }

    // Allowed for apps whose core function needs to run in the background; this app is sideloaded.
    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
        )
    }

    private fun openAppDetails() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun heading(value: String, sizeSp: Float = 20f) {
        content.addView(TextView(this).apply {
            text = value
            textSize = sizeSp
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(20), 0, dp(8))
        })
    }

    private fun paragraph(value: String): TextView = TextView(this).apply {
        text = value
        textSize = 15f
        setPadding(0, dp(6), 0, dp(6))
        content.addView(this)
    }

    private fun toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        content.addView(Switch(this).apply {
            text = label
            textSize = 16f
            isChecked = checked
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        })
    }

    private fun button(label: String, onClick: () -> Unit) {
        content.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener(View.OnClickListener { onClick() })
        })
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

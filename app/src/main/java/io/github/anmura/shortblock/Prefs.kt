package io.github.anmura.shortblock

import android.content.Context
import java.time.LocalDate
import java.time.LocalTime

/** Settings, block counters and diagnostics stored in shared preferences. */
class Prefs(context: Context) {

    private val prefs = context.getSharedPreferences("short_block", Context.MODE_PRIVATE)

    var blockInstagramReels: Boolean
        get() = prefs.getBoolean(KEY_INSTAGRAM_REELS, true)
        set(value) = prefs.edit().putBoolean(KEY_INSTAGRAM_REELS, value).apply()

    var blockInstagramFeedReels: Boolean
        get() = prefs.getBoolean(KEY_INSTAGRAM_FEED_REELS, true)
        set(value) = prefs.edit().putBoolean(KEY_INSTAGRAM_FEED_REELS, value).apply()

    var blockYoutubeShorts: Boolean
        get() = prefs.getBoolean(KEY_YOUTUBE_SHORTS, true)
        set(value) = prefs.edit().putBoolean(KEY_YOUTUBE_SHORTS, value).apply()

    var allowReelsFromChats: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_REELS_FROM_CHATS, true)
        set(value) = prefs.edit().putBoolean(KEY_ALLOW_REELS_FROM_CHATS, value).apply()

    var openFollowingFeed: Boolean
        get() = prefs.getBoolean(KEY_OPEN_FOLLOWING_FEED, true)
        set(value) = prefs.edit().putBoolean(KEY_OPEN_FOLLOWING_FEED, value).apply()

    var diagnosticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_DIAGNOSTICS, false)
        set(value) = prefs.edit().putBoolean(KEY_DIAGNOSTICS, value).apply()

    fun blockSettings() = BlockSettings(
        instagramReels = blockInstagramReels,
        youtubeShorts = blockYoutubeShorts,
    )

    val blockedToday: Int
        get() = if (prefs.getString(KEY_COUNT_DATE, null) == today()) prefs.getInt(KEY_COUNT_TODAY, 0) else 0

    val blockedTotal: Int
        get() = prefs.getInt(KEY_COUNT_TOTAL, 0)

    /** Counts one blocked video and returns how many were blocked today. */
    fun recordBlock(): Int {
        val countToday = blockedToday + 1
        prefs.edit()
            .putString(KEY_COUNT_DATE, today())
            .putInt(KEY_COUNT_TODAY, countToday)
            .putInt(KEY_COUNT_TOTAL, blockedTotal + 1)
            .apply()
        return countToday
    }

    /** Keeps reports of the last few distinct screens, newest first. */
    fun saveDiagnostics(screen: ScreenSnapshot, verdict: Verdict, feedLines: List<String>) {
        // Content events repeat for the same screen; record each screen once.
        val screenHash = (screen.packageName + screen.viewIds.sorted().joinToString(",") + feedLines).hashCode()
        if (screenHash == prefs.getInt(KEY_LAST_DIAGNOSTIC_SCREEN, 0)) return

        val report = buildString {
            appendLine("${LocalTime.now().withNano(0)} · ${screen.packageName}")
            appendLine("Решение: $verdict")
            if (screen.packageName == INSTAGRAM_PACKAGE) {
                appendLine("Чат Direct: ${ScreenDetector.isInstagramDirectChat(screen)}")
                appendLine("Автор рилса: ${ScreenDetector.reelSignature(screen) ?: "не найден"}")
            }
            if (feedLines.isNotEmpty()) {
                appendLine("Видео в ленте:")
                feedLines.forEach(::appendLine)
            }
            appendLine("ID элементов:")
            screen.viewIds.sorted().forEach { appendLine("  $it") }
            appendLine("Описания:")
            screen.descriptions.distinct().take(MAX_DIAGNOSTIC_DESCRIPTIONS).forEach { appendLine("  $it") }
        }
        val reports = (listOf(report) + diagnosticReports()).take(MAX_DIAGNOSTIC_SCREENS)
        prefs.edit()
            .putInt(KEY_LAST_DIAGNOSTIC_SCREEN, screenHash)
            .putString(KEY_DIAGNOSTIC_REPORTS, reports.joinToString(REPORT_SEPARATOR))
            .apply()
    }

    fun diagnostics(): String = diagnosticReports().joinToString(REPORT_SEPARATOR)

    private fun diagnosticReports(): List<String> =
        prefs.getString(KEY_DIAGNOSTIC_REPORTS, null)?.split(REPORT_SEPARATOR).orEmpty()

    private fun today() = LocalDate.now().toString()

    private companion object {
        const val KEY_INSTAGRAM_REELS = "block_instagram_reels"
        const val KEY_INSTAGRAM_FEED_REELS = "block_instagram_feed_reels"
        const val KEY_YOUTUBE_SHORTS = "block_youtube_shorts"
        const val KEY_ALLOW_REELS_FROM_CHATS = "allow_reels_from_chats"
        const val KEY_OPEN_FOLLOWING_FEED = "open_following_feed"
        const val KEY_DIAGNOSTICS = "diagnostics_enabled"
        const val KEY_COUNT_DATE = "count_date"
        const val KEY_COUNT_TODAY = "count_today"
        const val KEY_COUNT_TOTAL = "count_total"
        const val KEY_DIAGNOSTIC_REPORTS = "diagnostic_reports"
        const val KEY_LAST_DIAGNOSTIC_SCREEN = "last_diagnostic_screen"
        const val MAX_DIAGNOSTIC_DESCRIPTIONS = 40
        const val MAX_DIAGNOSTIC_SCREENS = 5
        const val REPORT_SEPARATOR = "\n────────\n"
    }
}

package io.github.anmura.shortblock

import android.content.Context
import java.time.LocalDate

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

    var diagnosticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_DIAGNOSTICS, false)
        set(value) = prefs.edit().putBoolean(KEY_DIAGNOSTICS, value).apply()

    fun blockSettings() = BlockSettings(
        instagramReels = blockInstagramReels,
        instagramFeedReels = blockInstagramFeedReels,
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

    fun saveDiagnostics(screen: ScreenSnapshot) {
        val report = buildString {
            appendLine("Приложение: ${screen.packageName}")
            appendLine("ID элементов:")
            screen.viewIds.sorted().forEach { appendLine("  $it") }
            appendLine("Описания:")
            screen.descriptions.distinct().take(MAX_DIAGNOSTIC_DESCRIPTIONS).forEach { appendLine("  $it") }
        }
        prefs.edit().putString(diagnosticsKey(screen.packageName), report).apply()
    }

    fun diagnostics(): String = listOf(INSTAGRAM_PACKAGE, YOUTUBE_PACKAGE)
        .mapNotNull { prefs.getString(diagnosticsKey(it), null) }
        .joinToString("\n")

    private fun diagnosticsKey(packageName: String) = "diagnostics_$packageName"

    private fun today() = LocalDate.now().toString()

    private companion object {
        const val KEY_INSTAGRAM_REELS = "block_instagram_reels"
        const val KEY_INSTAGRAM_FEED_REELS = "block_instagram_feed_reels"
        const val KEY_YOUTUBE_SHORTS = "block_youtube_shorts"
        const val KEY_DIAGNOSTICS = "diagnostics_enabled"
        const val KEY_COUNT_DATE = "count_date"
        const val KEY_COUNT_TODAY = "count_today"
        const val KEY_COUNT_TOTAL = "count_total"
        const val MAX_DIAGNOSTIC_DESCRIPTIONS = 40
    }
}

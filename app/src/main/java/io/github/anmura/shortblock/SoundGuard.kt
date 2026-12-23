package io.github.anmura.shortblock

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * Silences media while a blocked video may still play: takes audio focus, which
 * makes players pause, and mutes the media stream. Restores it when no reason is left.
 */
class SoundGuard(context: Context) {

    enum class Reason { SHAME_SCREEN, FEED_CURTAIN }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val reasons = mutableSetOf<Reason>()
    private var mutedByUs = false

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .build()

    fun hold(reason: Reason) {
        if (!reasons.add(reason) || reasons.size > 1) return
        audio.requestAudioFocus(focusRequest)
        if (!audio.isStreamMute(AudioManager.STREAM_MUSIC)) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            mutedByUs = true
        }
    }

    fun release(reason: Reason) {
        if (!reasons.remove(reason) || reasons.isNotEmpty()) return
        restore()
    }

    fun releaseAll() {
        if (reasons.isEmpty()) return
        reasons.clear()
        restore()
    }

    private fun restore() {
        // Leave the stream alone if the user muted it themselves.
        if (mutedByUs) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            mutedByUs = false
        }
        audio.abandonAudioFocusRequest(focusRequest)
    }
}

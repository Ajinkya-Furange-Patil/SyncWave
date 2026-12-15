package com.syncwave.app.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager

/**
 * Resolves a human-readable live audio source label using standard [AudioManager]
 * playback configurations without requiring NotificationListenerService or other
 * Play Protect restricted permissions.
 */
object MediaSessionTrackerService {

    @Volatile
    var currentActiveAppLabel: String = "System Audio (Live)"
        private set

    fun refreshActiveMediaLabel(context: Context): String {
        val label = runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return@runCatching "System Audio (Live)"
            val configs = audioManager.activePlaybackConfigurations
            val primary = configs.firstOrNull {
                val u = it.audioAttributes.usage
                u == AudioAttributes.USAGE_MEDIA ||
                    u == AudioAttributes.USAGE_GAME ||
                    u == AudioAttributes.USAGE_UNKNOWN
            } ?: configs.firstOrNull()

            if (primary != null) {
                resolveLabelForAttributes(
                    usage = primary.audioAttributes.usage,
                    contentType = primary.audioAttributes.contentType
                )
            } else {
                "System Audio (Live)"
            }
        }.getOrDefault("System Audio (Live)")

        currentActiveAppLabel = label
        return label
    }

    internal fun resolveLabelForAttributes(usage: Int, contentType: Int): String {
        if (usage == AudioAttributes.USAGE_GAME) return "Live: Game Audio"
        return when (contentType) {
            AudioAttributes.CONTENT_TYPE_MUSIC -> "Live: Music Stream"
            AudioAttributes.CONTENT_TYPE_MOVIE -> "Live: Video / Movie Audio"
            AudioAttributes.CONTENT_TYPE_SPEECH -> "Live: Speech / Podcast"
            else -> "System Audio (Live)"
        }
    }
}

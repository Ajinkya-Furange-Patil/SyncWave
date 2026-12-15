package com.syncwave.app.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService

class MediaSessionTrackerService : NotificationListenerService() {

    companion object {
        @Volatile
        var currentActiveAppLabel: String = "System Audio (Live)"
            private set

        @Volatile
        var currentTrackTitle: String = ""
            private set

        fun isListenerEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            val cn = ComponentName(context, MediaSessionTrackerService::class.java).flattenToString()
            return flat.contains(cn)
        }

        fun refreshActiveMediaLabel(context: Context): String {
            if (!isListenerEnabled(context)) return "System Audio (Live)"
            return try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val cn = ComponentName(context, MediaSessionTrackerService::class.java)
                val controllers: List<MediaController> = msm.getActiveSessions(cn)
                val playing = controllers.firstOrNull {
                    it.playbackState?.state == PlaybackState.STATE_PLAYING
                } ?: controllers.firstOrNull()

                if (playing != null) {
                    val pm = context.packageManager
                    val appLabel = runCatching {
                        val ai = pm.getApplicationInfo(playing.packageName, 0)
                        pm.getApplicationLabel(ai).toString()
                    }.getOrDefault(playing.packageName)

                    val title = playing.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
                    currentActiveAppLabel = appLabel
                    currentTrackTitle = title
                    if (title.isNotBlank()) "Live: $appLabel • $title" else "Live: $appLabel"
                } else {
                    "System Audio (Live)"
                }
            } catch (_: SecurityException) {
                "System Audio (Live)"
            }
        }
    }
}

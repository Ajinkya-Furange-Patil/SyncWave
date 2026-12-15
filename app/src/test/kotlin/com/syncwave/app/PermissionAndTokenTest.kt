package com.syncwave.app

import android.media.AudioAttributes
import com.syncwave.app.service.MediaSessionTrackerService
import com.syncwave.app.util.Constants
import com.syncwave.app.util.HashUtils
import com.syncwave.app.util.PermissionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionAndTokenTest {

    @Test
    fun `API-specific permissions include location on API 30 and NEARBY_WIFI_DEVICES on API 34`() {
        val api30 = PermissionHelper.getMandatoryPermissions(30).toSet()
        assertTrue(api30.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertTrue(api30.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse(api30.contains("android.permission.NEARBY_WIFI_DEVICES"))

        val api34 = PermissionHelper.getMandatoryPermissions(34).toSet()
        assertTrue(api34.contains("android.permission.NEARBY_WIFI_DEVICES"))
        assertTrue(api34.contains("android.permission.READ_MEDIA_AUDIO"))
        assertTrue(api34.contains("android.permission.POST_NOTIFICATIONS"))
        assertTrue(api34.contains("android.permission.BLUETOOTH_ADVERTISE"))
        assertFalse(api34.contains("android.permission.ACCESS_FINE_LOCATION"))
    }

    @Test
    fun `Team code regex and deterministic handshake token match spec`() {
        assertTrue(Constants.TEAM_CODE_REGEX.matches("4092"))
        assertFalse(Constants.TEAM_CODE_REGEX.matches("TEAM-4092"))
        assertFalse(Constants.TEAM_CODE_REGEX.matches("ABCD"))
        assertEquals(HashUtils.handshakeToken("4092"), HashUtils.handshakeToken("4092"))
        assertEquals(64, HashUtils.handshakeToken("4092").length)
    }

    @Test
    fun `Media label resolver maps standard AudioAttributes without NotificationListenerService`() {
        assertEquals(
            "Live: Game Audio",
            MediaSessionTrackerService.resolveLabelForAttributes(
                AudioAttributes.USAGE_GAME,
                AudioAttributes.CONTENT_TYPE_UNKNOWN
            )
        )
        assertEquals(
            "Live: Music Stream",
            MediaSessionTrackerService.resolveLabelForAttributes(
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.CONTENT_TYPE_MUSIC
            )
        )
        assertEquals(
            "Live: Video / Movie Audio",
            MediaSessionTrackerService.resolveLabelForAttributes(
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.CONTENT_TYPE_MOVIE
            )
        )
        assertEquals(
            "Live: Speech / Podcast",
            MediaSessionTrackerService.resolveLabelForAttributes(
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.CONTENT_TYPE_SPEECH
            )
        )
        assertEquals(
            "System Audio (Live)",
            MediaSessionTrackerService.resolveLabelForAttributes(
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.CONTENT_TYPE_UNKNOWN
            )
        )
    }
}

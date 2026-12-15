package com.syncwave.app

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
}

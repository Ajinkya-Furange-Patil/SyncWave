package com.syncwave.app

import com.syncwave.app.model.ControlPacket
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ControlPacketTest {

    @Test
    fun `TC-PROT-01 round-trips valid control packets and rejects invalid versions or malformed JSON`() {
        val cmd = ControlPacket(
            type = ControlPacket.TYPE_PLAYBACK_CMD,
            protocolVersion = 2,
            seq = 42L,
            senderTsMs = 123456L,
            payload = JSONObject().put("command", "PLAY").put("target_time", 124656L).put("position_ms", 0L)
        )
        val parsed = ControlPacket.parse(cmd.toJsonString())
        assertNotNull(parsed)
        assertEquals(ControlPacket.TYPE_PLAYBACK_CMD, parsed!!.type)
        assertEquals("PLAY", parsed.payload.getString("command"))
        assertEquals(124656L, parsed.payload.getLong("target_time"))

        assertNull(ControlPacket.parse("{bad-json"))
        assertNull(ControlPacket.parse("""{"type":"PING","protocol_version":99}"""))
        assertNull(ControlPacket.parse("""{"protocol_version":2}"""))
    }
}

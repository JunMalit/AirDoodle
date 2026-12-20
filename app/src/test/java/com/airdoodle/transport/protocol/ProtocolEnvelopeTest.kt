package com.airdoodle.transport.protocol

import org.junit.Assert.*
import org.junit.Test

class ProtocolEnvelopeTest {
    @Test fun encodesAndDecodesEnvelope() {
        val original = ProtocolEnvelope(type = "PING", sessionId = "session-1", sequence = 4)
        val decoded = ProtocolJson.decode(ProtocolJson.encode(original))
        assertEquals(original.messageId, decoded.messageId)
        assertEquals("PING", decoded.type)
        assertEquals(4L, decoded.sequence)
    }

    @Test fun rejectsUnsupportedVersion() {
        val json = """{"protocolVersion":2,"messageId":"m1","type":"PING","sequence":0,"payload":{}}"""
        try {
            ProtocolJson.decode(json.encodeToByteArray())
            fail("Expected version rejection.")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun rejectsInvalidMessageType() {
        val json = """{"protocolVersion":1,"messageId":"m1","type":"not valid","sequence":0,"payload":{}}"""
        try {
            ProtocolJson.decode(json.encodeToByteArray())
            fail("Expected type rejection.")
        } catch (_: IllegalArgumentException) { }
    }
}

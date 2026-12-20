package com.airdoodle.transport.protocol

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException

class FrameCodecTest {
    @Test fun roundTripsFrame() {
        val payload = """{"type":"PING"}""".encodeToByteArray()
        val output = ByteArrayOutputStream()
        FrameCodec.writeFrame(output, payload)
        assertArrayEquals(payload, FrameCodec.readFrame(ByteArrayInputStream(output.toByteArray())))
    }

    @Test fun readsMultipleFramesFromSameStream() {
        val output = ByteArrayOutputStream()
        val first = byteArrayOf(1, 2, 3)
        val second = byteArrayOf(4, 5)
        FrameCodec.writeFrame(output, first)
        FrameCodec.writeFrame(output, second)
        val input = ByteArrayInputStream(output.toByteArray())
        assertArrayEquals(first, FrameCodec.readFrame(input))
        assertArrayEquals(second, FrameCodec.readFrame(input))
        assertNull(FrameCodec.readFrame(input))
    }

    @Test fun rejectsOversizedFrameBeforePayloadAllocation() {
        val header = byteArrayOf(0, 4, 0, 1) // 262145 bytes
        try {
            FrameCodec.readFrame(ByteArrayInputStream(header))
            fail("Expected oversized frame rejection.")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun rejectsTruncatedHeader() {
        try {
            FrameCodec.readFrame(ByteArrayInputStream(byteArrayOf(0, 0)))
            fail("Expected EOF.")
        } catch (_: EOFException) { }
    }

    @Test fun rejectsTruncatedPayload() {
        val bytes = byteArrayOf(0, 0, 0, 3, 1, 2)
        try {
            FrameCodec.readFrame(ByteArrayInputStream(bytes))
            fail("Expected EOF.")
        } catch (_: EOFException) { }
    }
}

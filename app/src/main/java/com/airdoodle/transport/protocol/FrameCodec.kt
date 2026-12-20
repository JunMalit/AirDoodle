package com.airdoodle.transport.protocol

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * RFCOMM is a byte stream. Every JSON payload is prefixed with a four-byte
 * unsigned big-endian byte count. The length is validated before allocation.
 */
object FrameCodec {
    const val MAX_FRAME_BYTES = 256 * 1024
    private const val HEADER_BYTES = 4

    @Throws(EOFException::class)
    fun readFrame(input: InputStream): ByteArray? {
        val header = ByteArray(HEADER_BYTES)
        val first = input.read()
        if (first == -1) return null // clean EOF between frames
        header[0] = first.toByte()
        readExactly(input, header, 1, HEADER_BYTES - 1)

        val length = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN).int
        require(length in 1..MAX_FRAME_BYTES) { "Invalid frame length: $length" }

        return ByteArray(length).also { readExactly(input, it, 0, length) }
    }

    fun writeFrame(output: OutputStream, payload: ByteArray) {
        require(payload.size in 1..MAX_FRAME_BYTES) {
            "Frame must contain 1..$MAX_FRAME_BYTES bytes."
        }
        val header = ByteBuffer.allocate(HEADER_BYTES)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(payload.size)
            .array()
        output.write(header)
        output.write(payload)
        output.flush()
    }

    private fun readExactly(input: InputStream, target: ByteArray, offset: Int, length: Int) {
        var read = 0
        while (read < length) {
            val count = input.read(target, offset + read, length - read)
            if (count < 0) throw EOFException("Stream ended in the middle of a frame.")
            if (count == 0) continue
            read += count
        }
    }
}

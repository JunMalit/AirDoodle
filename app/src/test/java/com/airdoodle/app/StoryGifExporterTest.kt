package com.airdoodle.app

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryGifExporterTest {
    @Test
    fun writesAnimatedGifWithOneFrameForEachStoryItem() {
        val output = ByteArrayOutputStream()
        val gif = StoryGifExporter.GifWriter(output, width = 2, height = 2)

        gif.start()
        gif.writeIndexedFrame(intArrayOf(-1, -0x1000000, -0x10000, -0x100))
        gif.writeIndexedFrame(intArrayOf(-1, -1, -1, -1))
        gif.finish()

        val bytes = output.toByteArray()
        assertEquals("GIF89a", bytes.copyOfRange(0, 6).toString(Charsets.US_ASCII))
        assertEquals(2, countFrames(bytes))
        assertEquals(0x3B, bytes.last().toInt() and 0xFF)
    }

    @Test
    fun rejectsFramesWithIncorrectDimensions() {
        val gif = StoryGifExporter.GifWriter(ByteArrayOutputStream(), width = 2, height = 2)
        gif.start()

        val error = runCatching { gif.writeIndexedFrame(intArrayOf(-1)) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    private fun countFrames(bytes: ByteArray): Int {
        var offset = 13 + 256 * 3
        var frames = 0
        while (offset < bytes.size && (bytes[offset].toInt() and 0xFF) != 0x3B) {
            when (bytes[offset++].toInt() and 0xFF) {
                0x21 -> {
                    offset++
                    while (true) {
                        val blockSize = bytes[offset++].toInt() and 0xFF
                        if (blockSize == 0) break
                        offset += blockSize
                    }
                }
                0x2C -> {
                    offset += 9
                    offset++
                    while (true) {
                        val blockSize = bytes[offset++].toInt() and 0xFF
                        if (blockSize == 0) break
                        offset += blockSize
                    }
                    frames++
                }
                else -> throw AssertionError("Unexpected GIF block marker.")
            }
        }
        assertFalse("GIF trailer is missing.", offset >= bytes.size)
        return frames
    }
}

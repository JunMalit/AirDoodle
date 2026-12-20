package com.airdoodle.app

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.airdoodle.domain.Drawing
import com.airdoodle.domain.GameState
import com.airdoodle.domain.StoryChain
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.min

internal object StoryGifExporter {
    private const val FRAME_SIZE = 240

    fun fileName(chainIndex: Int): String = "AirDoodle_Chain_%02d.gif".format(chainIndex + 1)

    fun writeChain(state: GameState, chainIndex: Int, output: OutputStream) {
        require(chainIndex in state.chains.indices) { "Unknown story chain." }
        val chain = state.chains[chainIndex]
        require(chain.entries.isNotEmpty()) { "Cannot export an empty story chain." }

        val buffered = BufferedOutputStream(output)
        val gif = GifWriter(buffered, FRAME_SIZE, FRAME_SIZE)
        gif.start()
        chain.entries.forEachIndexed { entryIndex, entry ->
            val bitmap = renderEntry(chain, chainIndex, entryIndex, entry.phase.name, entry.text, entry.drawing)
            try {
                gif.writeFrame(bitmap)
            } finally {
                bitmap.recycle()
            }
        }
        gif.finish()
        buffered.flush()
    }

    private fun renderEntry(
        chain: StoryChain,
        chainIndex: Int,
        entryIndex: Int,
        phase: String,
        text: String?,
        drawing: Drawing?
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(FRAME_SIZE, FRAME_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        if (drawing != null) canvas.drawColor(drawing.backgroundArgb.toInt())

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(40, 45, 54)
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Chain ${chainIndex + 1}  ·  ${phase.lowercase().replaceFirstChar { it.uppercase() }}", FRAME_SIZE / 2f, 27f, titlePaint)

        if (text != null) {
            drawWrappedText(canvas, text, 14f, 52f, FRAME_SIZE - 28f)
        }
        if (drawing != null) {
            drawDrawing(canvas, drawing, 12f, 44f, FRAME_SIZE - 24f, FRAME_SIZE - 56f)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.DKGRAY
            textSize = 11f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("${entryIndex + 1}/${chain.entries.size}", FRAME_SIZE - 10f, FRAME_SIZE - 8f, footerPaint)
        return bitmap
    }

    private fun drawWrappedText(canvas: android.graphics.Canvas, text: String, left: Float, top: Float, width: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(30, 30, 30)
            textSize = 21f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var line = ""
        words.forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= width || line.isEmpty()) {
                line = candidate
            } else {
                lines += line
                line = word
            }
        }
        if (line.isNotEmpty()) lines += line
        val visibleLines = lines.take(8)
        val lineHeight = 27f
        val startY = top + (FRAME_SIZE - top - 20f - visibleLines.size * lineHeight) / 2f + lineHeight
        visibleLines.forEachIndexed { index, value ->
            val display = if (index == visibleLines.lastIndex && lines.size > visibleLines.size) "$value…" else value
            canvas.drawText(display, left + width / 2f, startY + index * lineHeight, paint)
        }
    }

    private fun drawDrawing(
        canvas: android.graphics.Canvas,
        drawing: Drawing,
        left: Float,
        top: Float,
        width: Float,
        height: Float
    ) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val shortSide = min(width, height)
        // Drawings are square; center the square inside the frame area.
        val originX = left + (width - shortSide) / 2f
        val originY = top + (height - shortSide) / 2f
        drawing.strokes.forEach { stroke ->
            val color = stroke.colorArgb.toInt()
            val strokeWidth = (stroke.width * shortSide).coerceAtLeast(1.5f)
            if (stroke.points.size == 1) {
                val point = stroke.points.single()
                pointPaint.color = color
                canvas.drawCircle(originX + point.x * shortSide, originY + point.y * shortSide, strokeWidth / 2f, pointPaint)
            } else {
                val path = Path()
                stroke.points.forEachIndexed { index, point ->
                    val x = originX + point.x * shortSide
                    val y = originY + point.y * shortSide
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                strokePaint.color = color
                strokePaint.strokeWidth = strokeWidth
                canvas.drawPath(path, strokePaint)
            }
        }
    }

    internal class GifWriter(
        private val output: OutputStream,
        private val width: Int,
        private val height: Int
    ) {
        fun start() {
            output.write("GIF89a".toByteArray(Charsets.US_ASCII))
            writeShort(width)
            writeShort(height)
            output.write(0xF7)
            output.write(0)
            output.write(0)
            for (index in 0 until 256) {
                val red = ((index shr 5) and 7) * 255 / 7
                val green = ((index shr 2) and 7) * 255 / 7
                val blue = (index and 3) * 255 / 3
                output.write(red)
                output.write(green)
                output.write(blue)
            }
            output.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
            output.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            output.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))
        }

        fun writeFrame(bitmap: Bitmap) {
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            writeIndexedFrame(pixels)
        }

        fun writeIndexedFrame(pixels: IntArray) {
            require(pixels.size == width * height) { "Frame pixel count does not match GIF dimensions." }
            output.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x04, 0x0A, 0x00, 0x00, 0x00))
            output.write(0x2C)
            writeShort(0)
            writeShort(0)
            writeShort(width)
            writeShort(height)
            output.write(0)
            output.write(8)

            val encoded = ByteArrayOutputStream()
            val bits = GifBitWriter(encoded)
            bits.write(256, 9)
            pixels.forEachIndexed { index, pixel ->
                val colorIndex = (((pixel ushr 16) and 0xFF) shr 5 shl 5) or
                    (((pixel ushr 8) and 0xFF) shr 5 shl 2) or
                    ((pixel and 0xFF) shr 6)
                bits.write(colorIndex, 9)
                if (index != pixels.lastIndex) bits.write(256, 9)
            }
            bits.write(257, 9)
            bits.finish()

            val bytes = encoded.toByteArray()
            var offset = 0
            while (offset < bytes.size) {
                val blockSize = min(255, bytes.size - offset)
                output.write(blockSize)
                output.write(bytes, offset, blockSize)
                offset += blockSize
            }
            output.write(0)
        }

        fun finish() {
            output.write(0x3B)
        }

        private fun writeShort(value: Int) {
            output.write(value and 0xFF)
            output.write((value shr 8) and 0xFF)
        }
    }

    private class GifBitWriter(private val output: OutputStream) {
        private var accumulator = 0
        private var bitCount = 0

        fun write(code: Int, codeSize: Int) {
            accumulator = accumulator or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                output.write(accumulator and 0xFF)
                accumulator = accumulator ushr 8
                bitCount -= 8
            }
        }

        fun finish() {
            if (bitCount > 0) output.write(accumulator and 0xFF)
        }
    }
}

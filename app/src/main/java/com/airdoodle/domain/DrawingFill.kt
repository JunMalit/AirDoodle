package com.airdoodle.domain

@kotlinx.serialization.Serializable
data class FillRegion(
    val afterStrokeCount: Int,
    val point: Point,
    val colorArgb: Long
)

object ExactColorFloodFill {
    fun apply(pixels: IntArray, width: Int, height: Int, x: Int, y: Int, replacement: Int): Boolean {
        require(width > 0 && height > 0 && pixels.size == width * height)
        require(x in 0 until width && y in 0 until height)

        val start = y * width + x
        val target = pixels[start]
        if (target == replacement) return false

        val queue = IntArray(pixels.size)
        var readIndex = 0
        var writeIndex = 0
        pixels[start] = replacement
        queue[writeIndex++] = start

        while (readIndex < writeIndex) {
            val index = queue[readIndex++]
            val px = index % width
            val py = index / width

            if (px > 0 && pixels[index - 1] == target) {
                pixels[index - 1] = replacement
                queue[writeIndex++] = index - 1
            }
            if (px + 1 < width && pixels[index + 1] == target) {
                pixels[index + 1] = replacement
                queue[writeIndex++] = index + 1
            }
            if (py > 0 && pixels[index - width] == target) {
                pixels[index - width] = replacement
                queue[writeIndex++] = index - width
            }
            if (py + 1 < height && pixels[index + width] == target) {
                pixels[index + width] = replacement
                queue[writeIndex++] = index + width
            }
        }
        return true
    }
}

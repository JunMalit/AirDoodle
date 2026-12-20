package com.airdoodle.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt

/**
 * Drawing colors are stored and transmitted as 32-bit ARGB values (the same layout as
 * android.graphics.Color ints) carried in a Long, e.g. opaque white is -1 and opaque
 * black is -16777216.
 *
 * Never store Compose's internal Color.value (a packed ULong that embeds a color-space id)
 * in a Drawing: rebuilding a Color from an arbitrary ULong throws
 * ArrayIndexOutOfBoundsException while the color space is looked up.
 */
internal fun Long.toComposeColor(): Color = Color(this.toInt())

internal fun Color.toArgbLong(): Long = toArgb().toLong()

internal fun argbToHsv(argb: Long): FloatArray {
    val value = argb.toInt()
    val red = ((value ushr 16) and 0xFF) / 255f
    val green = ((value ushr 8) and 0xFF) / 255f
    val blue = (value and 0xFF) / 255f
    val maximum = maxOf(red, green, blue)
    val minimum = minOf(red, green, blue)
    val delta = maximum - minimum
    val hue = when {
        delta == 0f -> 0f
        maximum == red -> 60f * (((green - blue) / delta) % 6f)
        maximum == green -> 60f * ((blue - red) / delta + 2f)
        else -> 60f * ((red - green) / delta + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val saturation = if (maximum == 0f) 0f else delta / maximum
    return floatArrayOf(hue, saturation, maximum)
}

internal fun hsvToArgb(hue: Float, saturation: Float, value: Float): Long {
    require(hue.isFinite() && saturation.isFinite() && value.isFinite())
    val normalizedHue = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val chroma = v * s
    val intermediate = chroma * (1f - kotlin.math.abs((normalizedHue / 60f) % 2f - 1f))
    val offset = v - chroma
    val (red, green, blue) = when {
        normalizedHue < 60f -> Triple(chroma, intermediate, 0f)
        normalizedHue < 120f -> Triple(intermediate, chroma, 0f)
        normalizedHue < 180f -> Triple(0f, chroma, intermediate)
        normalizedHue < 240f -> Triple(0f, intermediate, chroma)
        normalizedHue < 300f -> Triple(intermediate, 0f, chroma)
        else -> Triple(chroma, 0f, intermediate)
    }
    val argb = (0xFF shl 24) or
        ((red + offset).toIntChannel() shl 16) or
        ((green + offset).toIntChannel() shl 8) or
        (blue + offset).toIntChannel()
    return argb.toLong()
}

private fun Float.toIntChannel(): Int = (this * 255f).roundToInt().coerceIn(0, 255)

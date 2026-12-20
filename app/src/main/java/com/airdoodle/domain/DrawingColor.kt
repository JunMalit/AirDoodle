package com.airdoodle.domain

import kotlin.math.roundToInt

/**
 * Drawing colors are plain signed-ARGB values (the same as android.graphics.Color ints,
 * stored in a Long). White is -1L, matching docs/BLUETOOTH_PROTOCOL.md.
 */
object DrawingColor {
    const val WHITE: Long = -1L

    fun withOpacity(argb: Long, opacity: Float): Long {
        val alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return ((argb.toInt() and 0x00FFFFFF) or (alpha shl 24)).toLong()
    }

    fun opaque(argb: Long): Long = withOpacity(argb, 1f)

    fun opacityOf(argb: Long): Float = ((argb.toInt() ushr 24) and 0xFF) / 255f
}

/** True when nothing has been drawn and the background is still the default white. */
fun Drawing.isBlank(): Boolean = strokes.isEmpty() && backgroundArgb.toInt() == -1

/** Removes the last stroke; once there are none, undoes a background fill. */
fun Drawing.undone(): Drawing =
    if (strokes.isNotEmpty()) copy(strokes = strokes.dropLast(1)) else copy(backgroundArgb = DrawingColor.WHITE)

fun Drawing.cleared(): Drawing = Drawing(canvasAspectRatio, emptyList())

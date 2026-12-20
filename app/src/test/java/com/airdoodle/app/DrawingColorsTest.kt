package com.airdoodle.app

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawingColorsTest {
    @Test
    fun hsvConversionPreservesPrimaryAndGrayscaleColors() {
        listOf(0xFFFF0000L, 0xFF00FF00L, 0xFF0000FFL, 0xFF808080L, 0xFFFFFFFFL)
            .forEach { color ->
                val hsv = argbToHsv(color)
                assertEquals(color.toInt().toLong(), hsvToArgb(hsv[0], hsv[1], hsv[2]))
            }
    }
}

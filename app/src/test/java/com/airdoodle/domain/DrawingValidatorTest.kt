package com.airdoodle.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingValidatorTest {
    private fun strokeWith(color: Long) = Stroke(color, 0.01f, listOf(Point(0.1f, 0.1f), Point(0.5f, 0.5f)))

    @Test fun defaultBackgroundIsOpaqueWhiteArgb() {
        val drawing = Drawing(1f, emptyList())
        assertEquals(-1, drawing.backgroundArgb.toInt())
        assertTrue(DrawingValidator.isValid(drawing))
    }

    @Test fun acceptsSignedAndUnsignedArgbColors() {
        val signed = Drawing(1f, listOf(strokeWith(-16777216L)), backgroundArgb = -1L)
        val unsigned = Drawing(1f, listOf(strokeWith(0xFF123456L)), backgroundArgb = 0xFFABCDEFL)
        assertTrue(DrawingValidator.isValid(signed))
        assertTrue(DrawingValidator.isValid(unsigned))
    }

    @Test fun rejectsPackedComposeColorValuesAsStrokeColor() {
        // Compose's Color.value for opaque 0xFF202124 is 0xFF20212400000000.
        val packed = 0xFF20212400000000UL.toLong()
        assertFalse(DrawingValidator.isValid(Drawing(1f, listOf(strokeWith(packed)))))
    }

    @Test fun rejectsColorsWiderThan32BitsAsBackground() {
        assertFalse(DrawingValidator.isValid(Drawing(1f, emptyList(), backgroundArgb = 0x1_0000_0000L)))
        assertFalse(DrawingValidator.isValid(Drawing(1f, emptyList(), backgroundArgb = Long.MIN_VALUE)))
    }

    @Test fun validatesFillPointsColorsAndStrokeOrder() {
        val valid = Drawing(
            1f,
            listOf(strokeWith(-16777216L)),
            fills = listOf(FillRegion(1, Point(0.5f, 0.5f), 0xFFFFFF00L))
        )
        assertTrue(DrawingValidator.isValid(valid))
        assertFalse(DrawingValidator.isValid(valid.copy(fills = listOf(FillRegion(2, Point(0.5f, 0.5f), 0xFFFFFF00L)))))
        assertFalse(DrawingValidator.isValid(valid.copy(fills = listOf(FillRegion(1, Point(Float.NaN, 0.5f), 0xFFFFFF00L)))))
        assertFalse(DrawingValidator.isValid(valid.copy(fills = listOf(FillRegion(1, Point(0.5f, 0.5f), 0x1_0000_0000L)))))
    }
}

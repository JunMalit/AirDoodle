package com.airdoodle.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingColorTest {
    @Test fun opaqueWhiteIsTheDefaultBackgroundValue() {
        assertEquals(-1L, DrawingColor.withOpacity(0xFFFFFFFFL, 1f))
        assertEquals(-1L, DrawingColor.WHITE)
    }

    @Test fun withOpacityReplacesAlphaAndKeepsRgb() {
        val half = DrawingColor.withOpacity(0xFF123456L, 0.5f)
        assertEquals(0x00123456, half.toInt() and 0x00FFFFFF)
        assertEquals(0.5f, DrawingColor.opacityOf(half), 0.01f)
        assertEquals(0xFF123456L.toInt().toLong(), DrawingColor.opaque(half))
    }

    @Test fun blankDrawingIgnoresFillOnlyWhenWhite() {
        val blank = Drawing(1f, emptyList())
        assertTrue(blank.isBlank())
        assertFalse(blank.copy(backgroundArgb = DrawingColor.withOpacity(0xFFE53935L, 1f)).isBlank())
        assertTrue(blank.copy(backgroundArgb = 0xFFFFFFFFL).isBlank())
    }

    @Test fun undoRemovesStrokesThenFill() {
        val stroke = Stroke(0xFF000000L, 0.01f, listOf(Point(0.1f, 0.1f)))
        val drawing = Drawing(1f, listOf(stroke), backgroundArgb = 0xFFE53935L.toInt().toLong())
        val afterStroke = drawing.undone()
        assertTrue(afterStroke.strokes.isEmpty())
        assertEquals(drawing.backgroundArgb, afterStroke.backgroundArgb)
        assertTrue(afterStroke.undone().isBlank())
    }

    @Test fun clearedResetsEverything() {
        val drawing = Drawing(1f, listOf(Stroke(0xFF000000L, 0.01f, listOf(Point(0f, 0f)))), 0xFF00FF00L.toInt().toLong())
        assertTrue(drawing.cleared().isBlank())
    }
}

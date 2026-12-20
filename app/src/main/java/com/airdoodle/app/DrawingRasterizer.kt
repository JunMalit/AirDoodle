package com.airdoodle.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import com.airdoodle.domain.Drawing
import com.airdoodle.domain.DrawingValidator
import com.airdoodle.domain.ExactColorFloodFill
import com.airdoodle.domain.FillRegion
import com.airdoodle.domain.Point
import com.airdoodle.domain.Stroke
import kotlin.math.roundToInt

internal object DrawingRasterizer {
    fun render(drawing: Drawing, width: Int, height: Int): Bitmap {
        require(width > 0 && height > 0)
        require(DrawingValidator.isValid(drawing)) { "Drawing is invalid." }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val fillsByStrokeCount = drawing.fills.groupBy(FillRegion::afterStrokeCount)

        canvas.drawColor(drawing.backgroundArgb.toInt())
        for (strokeCount in 0..drawing.strokes.size) {
            fillsByStrokeCount[strokeCount].orEmpty().forEach { fill ->
                applyFill(bitmap, fill, width, height)
            }
            drawing.strokes.getOrNull(strokeCount)?.let { stroke ->
                drawStroke(canvas, stroke, width, height, strokePaint, pointPaint)
            }
        }
        return bitmap
    }

    fun createFill(
        drawing: Drawing,
        point: Point,
        replacementArgb: Long,
        width: Int,
        height: Int
    ): FillRegion? {
        require(point.x in 0f..1f && point.y in 0f..1f)
        require(DrawingValidator.isArgb(replacementArgb))
        require(drawing.fills.size < DrawingValidator.MAX_FILLS) { "Fill limit reached." }
        val bitmap = render(drawing, width, height)
        return try {
            val x = (point.x * (width - 1)).roundToInt()
            val y = (point.y * (height - 1)).roundToInt()
            if (bitmap.getPixel(x, y) == replacementArgb.toInt()) {
                null
            } else {
                FillRegion(drawing.strokes.size, point, replacementArgb)
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun sampleAt(drawing: Drawing, point: Point, width: Int, height: Int): Long {
        require(point.x in 0f..1f && point.y in 0f..1f)
        val bitmap = render(drawing, width, height)
        return try {
            val x = (point.x * (width - 1)).roundToInt()
            val y = (point.y * (height - 1)).roundToInt()
            bitmap.getPixel(x, y).toLong()
        } finally {
            bitmap.recycle()
        }
    }

    private fun applyFill(bitmap: Bitmap, fill: FillRegion, width: Int, height: Int) {
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val x = (fill.point.x * (width - 1)).roundToInt()
        val y = (fill.point.y * (height - 1)).roundToInt()
        if (ExactColorFloodFill.apply(pixels, width, height, x, y, fill.colorArgb.toInt())) {
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun drawStroke(
        canvas: Canvas,
        stroke: Stroke,
        width: Int,
        height: Int,
        strokePaint: Paint,
        pointPaint: Paint
    ) {
        val color = stroke.colorArgb.toInt()
        val strokeWidth = (stroke.width * minOf(width, height)).coerceAtLeast(2f)
        if (stroke.points.size == 1) {
            val point = stroke.points.single()
            pointPaint.color = color
            canvas.drawCircle(point.x * width, point.y * height, strokeWidth / 2f, pointPaint)
            return
        }
        val path = Path()
        stroke.points.forEachIndexed { index, point ->
            val x = point.x * width
            val y = point.y * height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        strokePaint.color = color
        strokePaint.strokeWidth = strokeWidth
        canvas.drawPath(path, strokePaint)
    }
}

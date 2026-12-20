package com.airdoodle.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airdoodle.domain.Drawing
import com.airdoodle.domain.DrawingColor
import com.airdoodle.domain.DrawingColorSampler
import com.airdoodle.domain.DrawingValidator
import com.airdoodle.domain.Point
import com.airdoodle.domain.Stroke
import com.airdoodle.domain.cleared
import com.airdoodle.domain.isBlank
import com.airdoodle.domain.undone
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal enum class DrawingTool(val label: String) {
    PEN("Pen"), SQUARE("Square"), CIRCLE("Circle"), DROPPER("Dropper"), FILL("Fill")
}

internal enum class DrawingPalette(val label: String, val colors: List<Color>) {
    CLASSIC("Classic", listOf(Color(0xFF202124), Color(0xFFFFFFFF), Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFF8E24AA))),
    BRIGHT("Bright", listOf(Color(0xFFEF476F), Color(0xFFFF7F11), Color(0xFFFFD166), Color(0xFF06D6A0), Color(0xFF118AB2), Color(0xFF073B4C), Color(0xFF9B5DE5), Color(0xFFF15BB5))),
    PASTEL("Pastel", listOf(Color(0xFFFFADAD), Color(0xFFFFD6A5), Color(0xFFFDFFB6), Color(0xFFCAFFBF), Color(0xFF9BF6FF), Color(0xFFA0C4FF), Color(0xFFBDB2FF), Color(0xFFFFC6FF))),
    EARTH("Earth", listOf(Color(0xFF4E342E), Color(0xFF795548), Color(0xFFA1887F), Color(0xFF8D6E63), Color(0xFF6D8B74), Color(0xFF9C9A40), Color(0xFFD4A373), Color(0xFFF1E4C3)))
}

private const val MIN_POINT_STEP = 0.003f

/**
 * Drawing editor. Colors are real signed-ARGB values (see DrawingColor), gesture handlers are
 * created once and read the latest state, so editing never restarts a gesture mid-stroke.
 * Undo and clear live here so every screen behaves the same.
 */
@Composable
internal fun DrawingPad(drawing: Drawing, onDrawing: (Drawing) -> Unit) {
    val currentDrawing by rememberUpdatedState(drawing)
    val currentOnDrawing by rememberUpdatedState(onDrawing)
    var tool by remember { mutableStateOf(DrawingTool.PEN) }
    var palette by remember { mutableStateOf(DrawingPalette.CLASSIC) }
    var baseColor by remember { mutableLongStateOf(DrawingPalette.CLASSIC.colors.first().toArgb().toLong()) }
    var strokeWidth by remember { mutableFloatStateOf(0.012f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var active by remember { mutableStateOf<List<Point>>(emptyList()) }
    var limitReached by remember { mutableStateOf(false) }
    val liveTool by rememberUpdatedState(tool)
    val liveColor by rememberUpdatedState(baseColor)
    val liveOpacity by rememberUpdatedState(opacity)
    val liveWidth by rememberUpdatedState(strokeWidth)

    fun commit(points: List<Point>) {
        val d = currentDrawing
        val used = d.strokes.sumOf { it.points.size }
        if (d.strokes.size >= DrawingValidator.MAX_STROKES || used + points.size > DrawingValidator.MAX_POINTS) {
            limitReached = true
            return
        }
        limitReached = false
        currentOnDrawing(
            d.copy(strokes = d.strokes + Stroke(DrawingColor.withOpacity(liveColor, liveOpacity), liveWidth, points))
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DrawingTool.values().forEach { item ->
                FilterChip(selected = tool == item, onClick = { tool = item }, label = { Text(item.label) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DrawingPalette.values().forEach { item ->
                FilterChip(selected = palette == item, onClick = {
                    palette = item
                    baseColor = item.colors.first().toArgb().toLong()
                }, label = { Text(item.label) })
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            palette.colors.forEach { color ->
                val selected = baseColor == color.toArgb().toLong()
                Box(
                    Modifier
                        .size(32.dp)
                        .background(color, CircleShape)
                        .border(if (selected) 3.dp else 1.dp, if (selected) Color.Black else Color.Gray, CircleShape)
                        .clickable { baseColor = color.toArgb().toLong() }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Size", fontSize = 12.sp)
                Slider(value = strokeWidth, onValueChange = { strokeWidth = it }, valueRange = 0.004f..0.05f)
            }
            Column(Modifier.weight(1f)) {
                Text("Opacity ${(opacity * 100).toInt()}%", fontSize = 12.sp)
                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f)
            }
        }
        Text(
            when (tool) {
                DrawingTool.FILL -> "Tap the canvas to fill the background."
                DrawingTool.DROPPER -> "Tap a stroke or the background to pick its color."
                DrawingTool.PEN -> "Drag to draw. Tap for a dot."
                else -> "Drag to size the shape."
            },
            fontSize = 11.sp,
            color = Color.DarkGray
        )
        if (limitReached) {
            Text("Drawing limit reached. Undo or clear before adding more.", fontSize = 11.sp, color = Color(0xFF762D20))
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .border(1.dp, Color.DarkGray, RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val point = Point(
                            (offset.x / size.width).coerceIn(0f, 1f),
                            (offset.y / size.height).coerceIn(0f, 1f)
                        )
                        when (liveTool) {
                            DrawingTool.FILL -> currentOnDrawing(
                                currentDrawing.copy(backgroundArgb = DrawingColor.withOpacity(liveColor, liveOpacity))
                            )
                            DrawingTool.DROPPER -> {
                                val sampled = DrawingColorSampler.sample(currentDrawing, point)
                                baseColor = DrawingColor.opaque(sampled)
                                opacity = DrawingColor.opacityOf(sampled).coerceIn(0.1f, 1f)
                            }
                            DrawingTool.PEN -> commit(listOf(point))
                            DrawingTool.SQUARE, DrawingTool.CIRCLE -> Unit
                        }
                    }
                }
                .pointerInput(Unit) {
                    fun norm(o: Offset) = Point(
                        (o.x / size.width).coerceIn(0f, 1f),
                        (o.y / size.height).coerceIn(0f, 1f)
                    )
                    detectDragGestures(
                        onDragStart = { offset ->
                            active = if (liveTool == DrawingTool.PEN || liveTool == DrawingTool.SQUARE || liveTool == DrawingTool.CIRCLE) {
                                listOf(norm(offset))
                            } else emptyList()
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val current = active
                            if (current.isNotEmpty()) {
                                val p = norm(change.position)
                                active = if (liveTool == DrawingTool.PEN) {
                                    val last = current.last()
                                    val used = currentDrawing.strokes.sumOf { it.points.size }
                                    when {
                                        used + current.size >= DrawingValidator.MAX_POINTS -> {
                                            limitReached = true
                                            current
                                        }
                                        abs(p.x - last.x) < MIN_POINT_STEP && abs(p.y - last.y) < MIN_POINT_STEP -> current
                                        else -> current + p
                                    }
                                } else listOf(current.first(), p)
                            }
                        },
                        onDragEnd = {
                            val current = active
                            active = emptyList()
                            if (current.isNotEmpty()) {
                                if (liveTool == DrawingTool.PEN) commit(current)
                                else if (current.size >= 2) {
                                    commit(shapePoints(liveTool, current.first(), current.last(), size.width.toFloat(), size.height.toFloat()))
                                }
                            }
                        },
                        onDragCancel = { active = emptyList() }
                    )
                }
        ) {
            drawCanvasBackground(drawing)
            drawing.strokes.forEach { drawStroke(it) }
            if (active.isNotEmpty()) {
                val preview = if (tool == DrawingTool.SQUARE || tool == DrawingTool.CIRCLE) {
                    if (active.size >= 2) shapePoints(tool, active.first(), active.last(), size.width, size.height) else emptyList()
                } else active
                if (preview.isNotEmpty()) {
                    drawStroke(Stroke(DrawingColor.withOpacity(baseColor, opacity), strokeWidth, preview))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onDrawing(drawing.undone()) }, enabled = !drawing.isBlank()) { Text("Undo") }
            OutlinedButton(onClick = { onDrawing(drawing.cleared()) }, enabled = !drawing.isBlank()) { Text("Clear") }
        }
    }
}

@Composable
internal fun DrawingPreview(drawing: Drawing) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .border(1.dp, Color.LightGray, RoundedCornerShape(8.dp))
    ) {
        drawCanvasBackground(drawing)
        drawing.strokes.forEach { drawStroke(it) }
    }
}

private fun DrawScope.drawCanvasBackground(drawing: Drawing) {
    drawRect(Color.White)
    drawRect(Color(drawing.backgroundArgb.toInt()))
}

private fun DrawScope.drawStroke(stroke: Stroke) {
    val color = Color(stroke.colorArgb.toInt())
    val width = (stroke.width * size.minDimension).coerceAtLeast(2f)
    if (stroke.points.size == 1) {
        val point = stroke.points.single()
        drawCircle(color, width / 2f, Offset(point.x * size.width, point.y * size.height))
        return
    }
    val path = Path()
    stroke.points.forEachIndexed { index, point ->
        val x = point.x * size.width
        val y = point.y * size.height
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
        path,
        color,
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun shapePoints(tool: DrawingTool, start: Point, end: Point, width: Float, height: Float): List<Point> {
    val dx = (end.x - start.x) * width
    val dy = (end.y - start.y) * height
    if (tool == DrawingTool.SQUARE) {
        val side = maxOf(abs(dx), abs(dy))
        val x2 = (start.x + side / width * if (dx < 0f) -1f else 1f).coerceIn(0f, 1f)
        val y2 = (start.y + side / height * if (dy < 0f) -1f else 1f).coerceIn(0f, 1f)
        return listOf(start, Point(x2, start.y), Point(x2, y2), Point(start.x, y2), start)
    }
    val radius = maxOf(abs(dx), abs(dy)) / 2f
    val centerX = (start.x + end.x) / 2f
    val centerY = (start.y + end.y) / 2f
    return (0..48).map { index ->
        val angle = (index / 48f) * 2f * Math.PI.toFloat()
        Point(
            (centerX + cos(angle) * radius / width).coerceIn(0f, 1f),
            (centerY + sin(angle) * radius / height).coerceIn(0f, 1f)
        )
    }
}

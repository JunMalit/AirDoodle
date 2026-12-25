package com.airdoodle.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.airdoodle.domain.*
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PAD_RATIO = 0.75f

private enum class Tool(val label: String) {
    PEN("Pen"), ERASER("Eraser"), LINE("Line"), SQUARE("Square"), CIRCLE("Circle"), FILL("Fill"), DROPPER("Dropper")
}

private val swatches = listOf(
    0xFF202124, 0xFFFFFFFF, 0xFF9E9E9E, 0xFF795548, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047,
    0xFF00ACC1, 0xFF1E88E5, 0xFF3949AB, 0xFF8E24AA, 0xFFEC407A, 0xFFFFD6A5, 0xFFCAFFBF, 0xFFA0C4FF
).map { Color(it).toArgbLong() }

@Composable
internal fun DrawingPad(drawing: Drawing, onDrawing: (Drawing) -> Unit, prompt: String? = null, deadline: Long? = null) {
    val latest by rememberUpdatedState(drawing)
    val emit by rememberUpdatedState(onDrawing)
    val scope = rememberCoroutineScope()
    var full by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(Tool.PEN) }
    var color by remember { mutableLongStateOf(swatches.first()) }
    var brush by remember { mutableFloatStateOf(0.012f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var active by remember { mutableStateOf<List<Point>>(emptyList()) }
    var options by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    // Each entry: the drawing an undo produced, and the drawing to restore from it.
    var redo by remember { mutableStateOf(listOf<Pair<Drawing, Drawing>>()) }

    fun paint() = if (tool == Tool.ERASER) latest.backgroundArgb
    else color.toComposeColor().copy(alpha = opacity).toArgbLong()

    fun commit(next: Drawing) {
        if (!DrawingValidator.isValid(next)) return
        redo = emptyList()
        emit(next.copy(canvasAspectRatio = PAD_RATIO))
    }

    fun shape(points: List<Point>): List<Point> {
        val a = points.first()
        val b = points.last()
        return when (tool) {
            Tool.LINE -> listOf(a, b)
            Tool.SQUARE -> listOf(a, Point(b.x, a.y), b, Point(a.x, b.y), a)
            Tool.CIRCLE -> (0..48).map {
                val t = it / 48f * 2f * PI.toFloat()
                Point(
                    ((a.x + b.x) / 2 + cos(t) * abs(b.x - a.x) / 2).coerceIn(0f, 1f),
                    ((a.y + b.y) / 2 + sin(t) * abs(b.y - a.y) / 2).coerceIn(0f, 1f)
                )
            }
            else -> points
        }
    }

    fun tap(point: Point, size: IntSize) {
        val before = latest
        val replacement = paint()
        val picking = tool == Tool.DROPPER
        if (!picking && before.fills.size >= DrawingValidator.MAX_FILLS) return
        scope.launch {
            if (picking) {
                val picked = withContext(Dispatchers.Default) { DrawingRasterizer.sampleAt(before, point, size.width, size.height) }
                color = picked
                opacity = picked.toComposeColor().alpha.coerceIn(0.1f, 1f)
                tool = Tool.PEN
            } else {
                val fill = withContext(Dispatchers.Default) {
                    DrawingRasterizer.createFill(before, point, replacement, size.width, size.height)
                }
                if (fill != null && latest == before) commit(before.copy(fills = before.fills + fill))
            }
        }
    }

    @Composable
    fun Board(modifier: Modifier) {
        var size by remember { mutableStateOf(IntSize.Zero) }
        val bitmap = rememberDrawingBitmap(drawing, size)
        Canvas(
            modifier.aspectRatio(PAD_RATIO).clipToBounds().border(1.dp, Color.DarkGray)
                .onSizeChanged { size = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun point(o: Offset) = Point(
                            (o.x / this.size.width).coerceIn(0f, 1f),
                            (o.y / this.size.height).coerceIn(0f, 1f)
                        )
                        val tapTool = tool == Tool.FILL || tool == Tool.DROPPER
                        val used = latest.strokes.sumOf { it.points.size }
                        val room = DrawingValidator.MAX_POINTS - used
                        var points = listOf(point(down.position))
                        if (!tapTool) active = points
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            val next = point(change.position)
                            // Skip near-duplicate points so long drawings stay under the point limit.
                            if (hypot(next.x - points.last().x, next.y - points.last().y) > 0.005f && points.size < room) {
                                points = points + next
                                if (!tapTool) active = points
                            }
                            if (!change.pressed) break
                        }
                        active = emptyList()
                        if (tapTool) tap(points.first(), this.size)
                        else {
                            val result = shape(points)
                            if (result.size <= room) commit(latest.copy(strokes = latest.strokes + Stroke(paint(), brush, result)))
                        }
                    }
                }
        ) {
            if (bitmap != null) drawContext.canvas.nativeCanvas.drawBitmap(bitmap, 0f, 0f, null)
            else {
                drawRect(drawing.backgroundArgb.toComposeColor())
                drawing.strokes.forEach { drawStroke(it) }
            }
            if (active.isNotEmpty()) drawStroke(Stroke(paint(), brush, shape(active)))
        }
    }

    @Composable
    fun Controls() {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { full = !full }) { Text(if (full) "Exit fullscreen" else "Fullscreen") }
            OutlinedButton(
                onClick = {
                    val previous = undoLastDrawingAction(drawing)
                    redo = redo + (previous to drawing)
                    emit(previous)
                },
                enabled = drawing.hasDrawingContent()
            ) { Text("Undo") }
            OutlinedButton(
                onClick = {
                    val restored = redo.last().second
                    redo = redo.dropLast(1)
                    emit(restored)
                },
                enabled = redo.lastOrNull()?.first == drawing
            ) { Text("Redo") }
            OutlinedButton(
                onClick = {
                    if (confirmClear) commit(Drawing(PAD_RATIO, emptyList()))
                    confirmClear = !confirmClear
                },
                enabled = drawing.hasDrawingContent()
            ) { Text(if (confirmClear) "Sure?" else "Clear") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tool.values().forEach { FilterChip(selected = tool == it, onClick = { tool = it }, label = { Text(it.label) }) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            swatches.forEach {
                Box(
                    Modifier.size(32.dp).background(it.toComposeColor(), CircleShape)
                        .border(if (color == it) 3.dp else 1.dp, if (color == it) Color.Black else Color.Gray, CircleShape)
                        .clickable { color = it; if (tool == Tool.ERASER) tool = Tool.PEN }
                )
            }
            TextButton(onClick = { picker = true }) { Text("Custom") }
        }
        TextButton(onClick = { options = !options }) { Text(if (options) "Hide size/opacity" else "Size/opacity") }
        if (options) {
            Text("Size", fontSize = 12.sp)
            Slider(value = brush, onValueChange = { brush = it }, valueRange = 0.004f..0.1f)
            Text("Opacity ${(opacity * 100).toInt()}%", fontSize = 12.sp)
            Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f)
        }
        if (picker) CustomColorDialog(color, { picker = false }, { color = it; picker = false })
    }

    if (full) {
        Dialog(onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(8.dp)) {
                    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(deadline) {
                        while (deadline != null) {
                            now = System.currentTimeMillis()
                            delay(250)
                        }
                    }
                    if (prompt != null) Text(prompt, maxLines = 2)
                    if (deadline != null) Text("Time left: ${(deadline - now).coerceAtLeast(0L) / 1000}s")
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Board(Modifier) }
                    Controls()
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Controls()
            Board(Modifier.fillMaxWidth())
        }
    }
}

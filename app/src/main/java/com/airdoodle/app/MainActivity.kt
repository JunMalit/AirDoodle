package com.airdoodle.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airdoodle.domain.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AirDoodleApp() }
    }
}

private enum class Screen { HOME, SETUP, GAME, REVEAL }

@Composable
private fun AirDoodleApp() {
    var screen by remember { mutableStateOf(Screen.HOME) }
    var playerCount by remember { mutableIntStateOf(3) }
    var state by remember { mutableStateOf<GameState?>(null) }
    var draft by remember { mutableStateOf("") }
    var drawing by remember { mutableStateOf(listOf<Stroke>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val players = remember(playerCount) { (1..playerCount).map { Player("p$it", if (it == 1) "You" else "Player $it") } }
    val engine = remember(playerCount) { GameEngine(players) }
    val current = state
    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF4355A5), secondary = Color(0xFFDE8A55))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFFF6F5F1)) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("AirDoodle", fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("OFFLINE PARTY GAME", fontSize = 10.sp, color = Color.Gray)
                }
                Spacer(Modifier.height(20.dp))
                when (screen) {
                    Screen.HOME -> HomeScreen(
                        onDemo = { screen = Screen.SETUP },
                        onHost = { error = "Bluetooth rooms are the next implementation milestone. The local game demo is ready to try." },
                        onJoin = { error = "Bluetooth discovery is not included in this first build yet." },
                        error = error,
                        clearError = { error = null }
                    )
                    Screen.SETUP -> SetupScreen(playerCount, { playerCount = it }, onStart = {
                        state = engine.createEmptyGame(); draft = ""; drawing = emptyList(); error = null; screen = Screen.GAME
                    }, onBack = { screen = Screen.HOME })
                    Screen.GAME -> if (current != null) GameScreen(
                        state = current,
                        engine = engine,
                        draft = draft,
                        onDraft = { draft = it },
                        drawing = drawing,
                        onDrawing = { drawing = it },
                        error = error,
                        onSubmit = {
                            try {
                                val assignee = if (current.currentPhase == Phase.PROMPT) players[current.currentChainIndex]
                                    else engine.nextAssignee(current.currentChainIndex, current.chains[current.currentChainIndex].entries.size)
                                val updated = if (current.currentPhase == Phase.DRAW) {
                                    engine.appendSubmission(current, current.currentChainIndex, assignee.id,
                                        drawing = Drawing(1f, drawing))
                                } else engine.appendSubmission(current, current.currentChainIndex, assignee.id, text = draft.trim())
                                state = updated; draft = ""; drawing = emptyList(); error = null
                                if (updated.isComplete) screen = Screen.REVEAL
                            } catch (e: IllegalArgumentException) { error = e.message ?: "Submission could not be saved." }
                        },
                        onExit = { screen = Screen.HOME; state = null }
                    ) else HomeScreen({ screen = Screen.SETUP }, {}, {}, error, { error = null })
                    Screen.REVEAL -> if (current != null) RevealScreen(current, onAgain = { state = null; screen = Screen.SETUP }, onHome = { state = null; screen = Screen.HOME })
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(onDemo: () -> Unit, onHost: () -> Unit, onJoin: () -> Unit, error: String?, clearError: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(28.dp))
        Text("Draw it. Pass it.\nSee what happens.", fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        Text("A nearby multiplayer drawing-and-telephone game. No account or internet required.", color = Color.DarkGray)
        Spacer(Modifier.height(12.dp))
        ActionButton("Try a local game", onDemo)
        OutlinedButton(onClick = onHost, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Host a game") }
        OutlinedButton(onClick = onJoin, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Join a game") }
        if (error != null) AlertText(error, clearError)
        Spacer(Modifier.height(10.dp))
        Text("Local demo is playable now. Bluetooth host/join is not wired in this build yet.", fontSize = 12.sp, color = Color.Gray)
    }
}

@Composable
private fun SetupScreen(count: Int, onCount: (Int) -> Unit, onStart: () -> Unit, onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Local game setup", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Pass one phone between players. Each person takes a turn adding to a story chain.")
        Text("Players: $count", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (2..6).forEach { n -> FilterChip(selected = count == n, onClick = { onCount(n) }, label = { Text("$n") }) }
        }
        ActionButton("Start demo", onStart)
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun GameScreen(
    state: GameState, engine: GameEngine, draft: String, onDraft: (String) -> Unit,
    drawing: List<Stroke>, onDrawing: (List<Stroke>) -> Unit, error: String?, onSubmit: () -> Unit, onExit: () -> Unit
) {
    val phase = state.currentPhase
    val chain = state.chains[state.currentChainIndex]
    val assignee = if (phase == Phase.PROMPT) state.players[state.currentChainIndex]
        else engine.nextAssignee(state.currentChainIndex, chain.entries.size)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("LOCAL DEMO", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f)); TextButton(onClick = onExit) { Text("Exit") }
        }
        Text("${phase.name.lowercase().replaceFirstChar { it.uppercase() }}", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Chain ${state.currentChainIndex + 1} of ${state.chains.size} · ${assignee.name}'s turn", color = Color.DarkGray)
        LinearProgressIndicator(progress = { state.revision.toFloat() / (state.players.size * (1 + (state.players.size - 1) * 2)).toFloat() }, modifier = Modifier.fillMaxWidth())
        when (phase) {
            Phase.PROMPT -> {
                Text("Write a short, imaginative prompt.")
                TextEntry(draft, onDraft, "Example: A penguin driving a tiny bus")
            }
            Phase.DRAW -> {
                val source = chain.entries.lastOrNull()
                Text("Draw what you think this means.")
                if (source?.text != null) Text("Prompt: ${source.text}", fontWeight = FontWeight.SemiBold)
                DrawingPad(drawing, onDrawing)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onDrawing(drawing.dropLast(1)) }, enabled = drawing.isNotEmpty()) { Text("Undo") }
                    OutlinedButton(onClick = { onDrawing(emptyList()) }, enabled = drawing.isNotEmpty()) { Text("Clear") }
                }
            }
            Phase.CAPTION -> {
                Text("Describe the drawing in one sentence.")
                val source = chain.entries.lastOrNull()
                if (source?.drawing != null) DrawingPreview(source.drawing)
                TextEntry(draft, onDraft, "What do you see?")
            }
            Phase.REVEAL -> Text("Ready to reveal!")
        }
        if (error != null) AlertText(error) {}
        Spacer(Modifier.weight(1f))
        ActionButton(if (phase == Phase.DRAW) "Submit drawing" else "Submit and pass phone", onSubmit,
            enabled = if (phase == Phase.DRAW) drawing.isNotEmpty() else draft.isNotBlank())
    }
}

@Composable
private fun RevealScreen(state: GameState, onAgain: () -> Unit, onHome: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("The reveal", fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text("Here's how the story chains changed.", color = Color.DarkGray)
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.chains) { chain ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${chain.id.replace("chain-", "Chain ")}", fontWeight = FontWeight.Bold)
                        chain.entries.forEachIndexed { index, entry ->
                            Text("${index + 1}. ${entry.phase.name}", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                            if (entry.text != null) Text(entry.text)
                            if (entry.drawing != null) DrawingPreview(entry.drawing)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ActionButton("Play again", onAgain)
        TextButton(onClick = onHome, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Home") }
    }
}

@Composable
private fun DrawingPad(strokes: List<Stroke>, onStrokes: (List<Stroke>) -> Unit) {
    var active by remember { mutableStateOf<List<Point>>(emptyList()) }
    Canvas(Modifier.fillMaxWidth().height(330.dp).border(1.dp, Color.DarkGray, RoundedCornerShape(8.dp)).background(Color.White, RoundedCornerShape(8.dp))
        .pointerInput(strokes) {
            detectDragGestures(onDragStart = { offset -> active = listOf(Point(offset.x / size.width, offset.y / size.height)) },
                onDrag = { change, _ -> change.consume(); active = active + Point(change.position.x / size.width, change.position.y / size.height) },
                onDragEnd = { if (active.isNotEmpty()) { onStrokes(strokes + Stroke(Color.Black.value.toLong(), 0.012f, active)); active = emptyList() } })
        }) {
        (strokes + listOfNotNull(if (active.isNotEmpty()) Stroke(Color.Black.value.toLong(), 0.012f, active) else null)).forEach { stroke ->
            val path = Path()
            stroke.points.forEachIndexed { index, point ->
                val p = Offset(point.x * size.width, point.y * size.height)
                if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, Color(stroke.colorArgb.toULong()), style = androidx.compose.ui.graphics.drawscope.Stroke(width = (stroke.width * size.minDimension).coerceAtLeast(2f), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

@Composable
private fun DrawingPreview(drawing: Drawing) {
    Canvas(Modifier.fillMaxWidth().height(170.dp).border(1.dp, Color.LightGray, RoundedCornerShape(8.dp)).background(Color.White)) {
        drawing.strokes.forEach { stroke ->
            val path = Path()
            stroke.points.forEachIndexed { index, point ->
                val x = point.x * size.width; val y = point.y * size.height
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Color(stroke.colorArgb.toULong()), style = androidx.compose.ui.graphics.drawscope.Stroke(width = (stroke.width * size.minDimension).coerceAtLeast(2f)))
        }
    }
}

@Composable
private fun TextEntry(value: String, onValue: (String) -> Unit, hint: String) {
    Column(Modifier.fillMaxWidth().border(1.dp, Color.Gray, RoundedCornerShape(8.dp)).background(Color.White).padding(12.dp)) {
        BasicTextField(value, { if (it.length <= 500) onValue(it) }, modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp), decorationBox = { inner ->
            if (value.isEmpty()) Text(hint, color = Color.Gray)
            inner()
        })
        Text("${value.length}/500", Modifier.align(Alignment.End), fontSize = 10.sp, color = Color.Gray)
    }
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(label) }
}

@Composable
private fun AlertText(message: String, onDismiss: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE8E2))) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), color = Color(0xFF762D20), fontSize = 13.sp)
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}

package com.airdoodle.app

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Bitmap
import android.provider.DocumentsContract
import android.os.Bundle
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.airdoodle.domain.*
import com.airdoodle.session.ClientGameUiState
import com.airdoodle.session.HostGameUiState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AirDoodleApp() }
    }
}

private enum class Screen { HOME, SETUP, HOST_SETUP, HOST_LOBBY, JOIN_BROWSER, CLIENT_LOBBY, HOST_GAME, CLIENT_GAME, GAME, REVEAL }
private enum class DrawingTool(val label: String) {
    PEN("Pen"), SQUARE("Square"), CIRCLE("Circle"), DROPPER("Dropper"), FILL("Fill")
}

private enum class DrawingPalette(val label: String, val colors: List<Color>) {
    CLASSIC("Classic", listOf(Color(0xFF202124), Color(0xFFFFFFFF), Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFF8E24AA))),
    BRIGHT("Bright", listOf(Color(0xFFEF476F), Color(0xFFFF7F11), Color(0xFFFFD166), Color(0xFF06D6A0), Color(0xFF118AB2), Color(0xFF073B4C), Color(0xFF9B5DE5), Color(0xFFF15BB5))),
    PASTEL("Pastel", listOf(Color(0xFFFFADAD), Color(0xFFFFD6A5), Color(0xFFFDFFB6), Color(0xFFCAFFBF), Color(0xFF9BF6FF), Color(0xFFA0C4FF), Color(0xFFBDB2FF), Color(0xFFFFC6FF))),
    EARTH("Earth", listOf(Color(0xFF4E342E), Color(0xFF795548), Color(0xFFA1887F), Color(0xFF8D6E63), Color(0xFF6D8B74), Color(0xFF9C9A40), Color(0xFFD4A373), Color(0xFFF1E4C3)))
}

private val gameTimerOptions = listOf(0, 30, 60, 90, 120)

private fun timerLabel(seconds: Int): String = if (seconds == 0) "Off" else "$seconds sec"

@Composable
private fun AirDoodleApp() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val roomController: RoomConnectionViewModel = viewModel()
    val roomConnectionState by roomController.state.collectAsState()
    val hostGameState by roomController.hostGameState.collectAsState()
    val hostGameError by roomController.hostGameError.collectAsState()
    val clientGameState by roomController.clientGameState.collectAsState()
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var playerCount by remember { mutableIntStateOf(3) }
    var playerName by rememberSaveable { mutableStateOf("Player 1") }
    var roomName by rememberSaveable { mutableStateOf("AirDoodle room") }
    var roomPlayerLimit by rememberSaveable { mutableIntStateOf(6) }
    var gameRoundMultiplier by rememberSaveable { mutableIntStateOf(1) }
    var gameTimeLimitSeconds by rememberSaveable { mutableIntStateOf(0) }
    var multiplayerReveal by rememberSaveable { mutableStateOf(false) }
    var roundMultiplier by remember { mutableIntStateOf(1) }
    var state by remember { mutableStateOf<GameState?>(null) }
    var draft by remember { mutableStateOf("") }
    var drawing by remember { mutableStateOf(Drawing(1f, emptyList())) }
    var error by remember { mutableStateOf<String?>(null) }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf<GameState?>(null) }
    var pendingPermissionAction by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSystemAction by rememberSaveable { mutableStateOf<String?>(null) }
    var nextBluetoothAction by rememberSaveable { mutableStateOf<String?>(null) }
    val exportDirectoryPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { directory ->
        val gameToExport = pendingExport
        pendingExport = null
        if (directory != null && gameToExport != null) {
            coroutineScope.launch {
                try {
                    val parent = DocumentsContract.buildDocumentUriUsingTree(
                        directory,
                        DocumentsContract.getTreeDocumentId(directory)
                    )
                    val exportedCount = withContext(Dispatchers.IO) {
                        var count = 0
                        gameToExport.chains.forEachIndexed { index, chain ->
                            if (chain.entries.isNotEmpty()) {
                                val document = DocumentsContract.createDocument(
                                    context.contentResolver,
                                    parent,
                                    "image/gif",
                                    StoryGifExporter.fileName(index)
                                ) ?: error("Could not create ${StoryGifExporter.fileName(index)}.")
                                try {
                                    val output = context.contentResolver.openOutputStream(document, "w")
                                        ?: error("Could not write ${StoryGifExporter.fileName(index)}.")
                                    output.use { StoryGifExporter.writeChain(gameToExport, index, it) }
                                } catch (writeError: Exception) {
                                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, document) }
                                    throw writeError
                                }
                                count++
                            }
                        }
                        count
                    }
                    exportStatus = "Saved $exportedCount animated GIFs, one for each story chain."
                } catch (exportError: Exception) {
                    exportStatus = exportError.message ?: "Could not export story chains."
                }
            }
        }
    }
    val players = remember(playerCount, playerName) {
        (1..playerCount).map { Player("p$it", if (it == 1) playerName.trim().ifBlank { "Player 1" } else "Player $it") }
    }
    val engine = remember(playerCount, playerName, roundMultiplier) { GameEngine(players, roundMultiplier) }
    val current = state
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val action = pendingPermissionAction
        pendingPermissionAction = null
        if (action != null && grants.isNotEmpty() && grants.values.all { it }) {
            nextBluetoothAction = action
        } else if (action != null) {
            error = "Bluetooth permission was denied. Allow nearby-device access to continue."
        }
    }
    val systemBluetoothLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val action = pendingSystemAction
        pendingSystemAction = null
        // ACTION_REQUEST_DISCOVERABLE does not return RESULT_OK on success: it returns the
        // granted duration in seconds (e.g. 300) and RESULT_CANCELED only when the user
        // declines. ACTION_REQUEST_ENABLE does return RESULT_OK on success.
        val granted = when (action) {
            "host" -> result.resultCode != Activity.RESULT_CANCELED
            else -> result.resultCode == Activity.RESULT_OK
        }
        if (action != null && granted) {
            when (action) {
                "host" -> {
                    roomController.startHosting(roomName.trim(), playerName.trim(), roomPlayerLimit)
                    screen = Screen.HOST_LOBBY
                }
                "join" -> {
                    roomController.startBrowsing()
                    screen = Screen.JOIN_BROWSER
                }
            }
        } else if (action != null) {
            error = if (action == "host") "Bluetooth visibility was declined." else "Bluetooth was not enabled."
        }
    }
    fun requestBluetoothAction(action: String) {
        if (action == "host" && playerName.trim().isEmpty()) {
            error = "Enter a player name before hosting."
            return
        }
        val requested = when {
            Build.VERSION.SDK_INT >= 31 && action == "host" ->
                listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
            Build.VERSION.SDK_INT >= 31 ->
                listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            action == "join" -> listOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
            else -> emptyList()
        }
        val missing = requested.filter {
            ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingPermissionAction = action
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            nextBluetoothAction = action
        }
    }
    LaunchedEffect(nextBluetoothAction) {
        val action = nextBluetoothAction ?: return@LaunchedEffect
        nextBluetoothAction = null
        if (!roomController.bluetoothAvailable()) {
            error = "This device does not support Bluetooth."
        } else if (action == "host") {
            pendingSystemAction = action
            systemBluetoothLauncher.launch(
                Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
            )
        } else {
            try {
                if (roomController.bluetoothEnabled()) {
                    roomController.startBrowsing()
                    screen = Screen.JOIN_BROWSER
                } else {
                    pendingSystemAction = action
                    systemBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                }
            } catch (bluetoothError: SecurityException) {
                error = bluetoothError.message ?: "Bluetooth permission is required."
            }
        }
    }
    LaunchedEffect(screen, roomConnectionState) {
        if (roomConnectionState == RoomConnectionState.Idle &&
            (screen == Screen.HOST_LOBBY || screen == Screen.CLIENT_LOBBY ||
                screen == Screen.HOST_GAME || screen == Screen.CLIENT_GAME)
        ) {
            screen = Screen.HOME
        }
    }
    LaunchedEffect(screen, clientGameState?.gameId) {
        if (screen == Screen.CLIENT_LOBBY && clientGameState?.gameId != null) {
            screen = Screen.CLIENT_GAME
        }
    }
    LaunchedEffect(hostGameState?.game?.isComplete) {
        val game = hostGameState?.game
        if (game?.isComplete == true) {
            state = GameState(
                players = game.players,
                chains = game.chains,
                roundMultiplier = game.roundMultiplier,
                currentPhase = Phase.REVEAL,
                revision = game.revision,
                isComplete = true
            )
            multiplayerReveal = true
            screen = Screen.REVEAL
        }
    }
    LaunchedEffect(clientGameState?.revealChains) {
        val clientGame = clientGameState
        if (clientGame?.revealChains != null) {
            state = GameState(
                players = clientGame.players,
                chains = clientGame.revealChains,
                roundMultiplier = clientGame.roundMultiplier,
                currentPhase = Phase.REVEAL,
                isComplete = true
            )
            multiplayerReveal = true
            screen = Screen.REVEAL
        }
    }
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
                        onHost = { error = null; screen = Screen.HOST_SETUP },
                        onJoin = { error = null; requestBluetoothAction("join") },
                        error = error,
                        clearError = { error = null }
                    )
                    Screen.SETUP -> SetupScreen(playerCount, { playerCount = it }, onStart = {
                        multiplayerReveal = false
                        state = engine.createEmptyGame(); draft = ""; drawing = Drawing(1f, emptyList()); error = null; screen = Screen.GAME
                    }, onBack = { screen = Screen.HOME }, playerName = playerName, onPlayerName = { playerName = it },
                        roundMultiplier = roundMultiplier, onRoundMultiplier = { roundMultiplier = it })
                    Screen.HOST_SETUP -> HostSetupScreen(
                        roomName = roomName,
                        onRoomName = { if (it.length <= 32) roomName = it },
                        playerName = playerName,
                        onPlayerName = { if (it.length <= 24) playerName = it },
                        playerLimit = roomPlayerLimit,
                        onPlayerLimit = { roomPlayerLimit = it },
                        roundMultiplier = gameRoundMultiplier,
                        onRoundMultiplier = { gameRoundMultiplier = it },
                        timerDurationSeconds = gameTimeLimitSeconds,
                        onTimerDurationSeconds = { gameTimeLimitSeconds = it },
                        error = error,
                        onClearError = { error = null },
                        onStart = { error = null; requestBluetoothAction("host") },
                        onBack = { screen = Screen.HOME }
                    )
                    Screen.HOST_LOBBY -> HostLobbyScreen(
                        state = roomConnectionState,
                        deviceName = roomController.deviceName(),
                        roundMultiplier = gameRoundMultiplier,
                        onRoundMultiplier = { gameRoundMultiplier = it },
                        timerDurationSeconds = gameTimeLimitSeconds,
                        onTimerDurationSeconds = { gameTimeLimitSeconds = it },
                        onRemovePlayer = { roomController.removeLobbyPlayer(it) },
                        gameError = hostGameError,
                        onClearGameError = { roomController.clearHostGameError() },
                        onStartGame = {
                            roomController.startGame(gameRoundMultiplier, gameTimeLimitSeconds)
                            screen = Screen.HOST_GAME
                        },
                        onLeave = { roomController.leaveRoom(); screen = Screen.HOME },
                        onBackToSetup = { roomController.leaveRoom(); screen = Screen.HOST_SETUP }
                    )
                    Screen.JOIN_BROWSER -> JoinBrowserScreen(
                        state = roomConnectionState,
                        playerName = playerName,
                        onPlayerName = { if (it.length <= 24) playerName = it },
                        onScanAgain = { requestBluetoothAction("join") },
                        onConnect = { host ->
                            error = null
                            roomController.connect(host, playerName.trim())
                            screen = Screen.CLIENT_LOBBY
                        },
                        onBack = { roomController.leaveRoom(); screen = Screen.HOME }
                    )
                    Screen.CLIENT_LOBBY -> ClientLobbyScreen(
                        state = roomConnectionState,
                        onLeave = { roomController.leaveRoom(); screen = Screen.HOME },
                        onBackToBrowser = {
                            roomController.leaveRoom()
                            requestBluetoothAction("join")
                        }
                    )
                    Screen.HOST_GAME -> MultiplayerGameScreen(
                        phase = hostGameState?.game?.phase ?: Phase.PROMPT,
                        deadlineEpochMillis = hostGameState?.deadlineEpochMillis,
                        timesUp = hostGameState?.timesUp == true,
                        tasks = hostGameState?.localTasks.orEmpty(),
                        submitted = hostGameState?.submitted ?: 0,
                        total = hostGameState?.total ?: 0,
                        pendingTaskId = null,
                        error = hostGameState?.error ?: hostGameError,
                        cancelled = hostGameState?.game?.isCancelled == true,
                        onSubmit = { task, text, drawing -> roomController.submitHostTask(task.id, text, drawing) },
                        onLeave = { roomController.leaveRoom(); state = null; multiplayerReveal = false; screen = Screen.HOME },
                        onBackToLobby = if (hostGameState == null && hostGameError != null) {
                            { screen = Screen.HOST_LOBBY }
                        } else null
                    )
                    Screen.CLIENT_GAME -> MultiplayerGameScreen(
                        phase = clientGameState?.phase ?: Phase.PROMPT,
                        deadlineEpochMillis = clientGameState?.deadlineEpochMillis,
                        timesUp = clientGameState?.timesUp == true,
                        tasks = clientGameState?.tasks.orEmpty(),
                        submitted = clientGameState?.submitted ?: 0,
                        total = clientGameState?.total ?: 0,
                        pendingTaskId = clientGameState?.pendingTaskId,
                        error = clientGameState?.error ?: (roomConnectionState as? RoomConnectionState.Disconnected)?.reason,
                        cancelled = clientGameState?.isCancelled == true,
                        onSubmit = { task, text, drawing -> roomController.submitClientTask(task, text, drawing) },
                        onLeave = { roomController.leaveRoom(); state = null; multiplayerReveal = false; screen = Screen.HOME }
                    )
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
                                val assignee = if (current.currentPhase == Phase.PROMPT) players[current.currentChainIndex % players.size]
                                    else engine.nextAssignee(current.currentChainIndex, current.chains[current.currentChainIndex].entries.size)
                                val updated = if (current.currentPhase == Phase.DRAW) {
                                    engine.appendSubmission(current, current.currentChainIndex, assignee.id, drawing = drawing)
                                } else engine.appendSubmission(current, current.currentChainIndex, assignee.id, text = draft.trim())
                                state = updated; draft = ""; drawing = Drawing(1f, emptyList()); error = null
                                if (updated.isComplete) screen = Screen.REVEAL
                            } catch (e: IllegalArgumentException) { error = e.message ?: "Submission could not be saved." }
                        },
                        onExit = { screen = Screen.HOME; state = null; multiplayerReveal = false }
                    ) else HomeScreen({ screen = Screen.SETUP }, {}, {}, error, { error = null })
                    Screen.REVEAL -> if (current != null) RevealScreen(
                        current,
                        exportStatus = exportStatus,
                        onExport = {
                            exportStatus = null
                            pendingExport = current
                            exportDirectoryPicker.launch(null)
                        },
                        onAgain = {
                            if (multiplayerReveal) {
                                roomController.leaveRoom()
                                multiplayerReveal = false
                                state = null
                                screen = Screen.HOME
                            } else {
                                state = null
                                screen = Screen.SETUP
                            }
                        },
                        onHome = {
                            if (multiplayerReveal) roomController.leaveRoom()
                            multiplayerReveal = false
                            state = null
                            screen = Screen.HOME
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(onDemo: () -> Unit, onHost: () -> Unit, onJoin: () -> Unit, error: String?, clearError: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(28.dp))
        Text("Draw it. Pass it.\nSee what happens.", fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        Text("A nearby drawing-and-telephone game for 2–6 phones. No account or internet needed.", color = Color.DarkGray)
        Spacer(Modifier.height(12.dp))
        ActionButton("Host a game", onHost)
        OutlinedButton(onClick = onJoin, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Join a game") }
        OutlinedButton(onClick = onDemo, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Play on one phone") }
        if (error != null) AlertText(error, clearError)
        Spacer(Modifier.height(10.dp))
        Text("How it works: one person hosts, everyone else taps Join and picks the host's phone. Bluetooth asks for nearby-device permission; AirDoodle never reads your location.", fontSize = 12.sp, color = Color.Gray)
    }
}

@Composable
private fun HostSetupScreen(
    roomName: String,
    onRoomName: (String) -> Unit,
    playerName: String,
    onPlayerName: (String) -> Unit,
    playerLimit: Int,
    onPlayerLimit: (Int) -> Unit,
    roundMultiplier: Int,
    onRoundMultiplier: (Int) -> Unit,
    timerDurationSeconds: Int,
    onTimerDurationSeconds: (Int) -> Unit,
    error: String?,
    onClearError: () -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Host a room", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("AirDoodle uses nearby Bluetooth only. Follow device and venue radio rules.")
        Text("Room name")
        TextEntry(roomName, onRoomName, "AirDoodle room")
        Text("Your player name")
        TextEntry(playerName, onPlayerName, "Player 1")
        Text("Room capacity: $playerLimit (including host)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (2..6).forEach { limit ->
                FilterChip(
                    selected = playerLimit == limit,
                    onClick = { onPlayerLimit(limit) },
                    label = { Text("$limit") }
                )
            }
        }
        Text("Game length")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = roundMultiplier == 1, onClick = { onRoundMultiplier(1) }, label = { Text("100%") })
            FilterChip(selected = roundMultiplier == 2, onClick = { onRoundMultiplier(2) }, label = { Text("200%") })
        }
        Text(
            if (roundMultiplier == 2) "Two prompt chains per player (${playerLimit * 2} total)." else "One prompt chain per player ($playerLimit total).",
            fontSize = 12.sp,
            color = Color.DarkGray
        )
        Text("Time per round", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            gameTimerOptions.forEach { seconds ->
                FilterChip(
                    selected = timerDurationSeconds == seconds,
                    onClick = { onTimerDurationSeconds(seconds) },
                    label = { Text(timerLabel(seconds)) }
                )
            }
        }
        Text("When time runs out, valid drafts are submitted and unfinished tasks are skipped.", fontSize = 12.sp, color = Color.DarkGray)
        Text("Android will ask before making this device discoverable to nearby players.", fontSize = 12.sp, color = Color.DarkGray)
        if (error != null) AlertText(error, onClearError)
        ActionButton("Make room discoverable", onStart, enabled = roomName.trim().isNotBlank() && playerName.trim().isNotBlank())
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun HostLobbyScreen(
    state: RoomConnectionState,
    deviceName: String?,
    roundMultiplier: Int,
    onRoundMultiplier: (Int) -> Unit,
    timerDurationSeconds: Int,
    onTimerDurationSeconds: (Int) -> Unit,
    onRemovePlayer: (String) -> Unit,
    gameError: String?,
    onClearGameError: () -> Unit,
    onStartGame: () -> Unit,
    onLeave: () -> Unit,
    onBackToSetup: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Host lobby", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        when (state) {
            is RoomConnectionState.Hosting -> {
                Text(state.room.roomName, fontWeight = FontWeight.SemiBold)
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE8ECFA))) {
                    Text(
                        "Tell players to tap Join a game and pick \"${deviceName ?: "this phone"}\".",
                        Modifier.fillMaxWidth().padding(12.dp),
                        fontSize = 14.sp
                    )
                }
                Text("Players ${state.room.players.size}/${state.room.playerLimit}", fontWeight = FontWeight.SemiBold)
                state.room.players.forEach { player ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (player.isHost) "${player.displayName} (you, host)" else player.displayName)
                        if (!player.isHost && state.status != "Game in progress") {
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { onRemovePlayer(player.id) }) { Text("Remove") }
                        }
                    }
                }
                Text("Game length", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = roundMultiplier == 1, onClick = { onRoundMultiplier(1) }, label = { Text("100%") })
                    FilterChip(selected = roundMultiplier == 2, onClick = { onRoundMultiplier(2) }, label = { Text("200%") })
                }
                Text("Time per round")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    gameTimerOptions.forEach { seconds ->
                        FilterChip(
                            selected = timerDurationSeconds == seconds,
                            onClick = { onTimerDurationSeconds(seconds) },
                            label = { Text(timerLabel(seconds)) }
                        )
                    }
                }
                if (gameError != null) AlertText(gameError, onClearGameError)
                if (state.room.players.size < 2) {
                    Text("At least one other player must join before starting.", fontSize = 12.sp, color = Color.DarkGray)
                }
                ActionButton(
                    "Start game",
                    onStartGame,
                    enabled = state.room.players.size >= 2 && state.status != "Game in progress"
                )
            }
            is RoomConnectionState.Failed -> {
                AlertText(state.reason) {}
                OutlinedButton(onClick = onBackToSetup, modifier = Modifier.fillMaxWidth()) { Text("Back to setup") }
            }
            else -> Text("Opening room…")
        }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = onLeave, modifier = Modifier.fillMaxWidth()) { Text("Close room") }
    }
}

@Composable
private fun JoinBrowserScreen(
    state: RoomConnectionState,
    playerName: String,
    onPlayerName: (String) -> Unit,
    onScanAgain: () -> Unit,
    onConnect: (NearbyHost) -> Unit,
    onBack: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Join a game", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Your name")
        TextEntry(playerName, onPlayerName, "Player 1")
        Text("Tap the host's phone below. The host sees its name on their lobby screen.", fontSize = 12.sp, color = Color.DarkGray)
        when (state) {
            is RoomConnectionState.Browsing -> {
                Text(if (state.isScanning) "Scanning nearby devices…" else "Scan finished.", fontWeight = FontWeight.SemiBold)
                if (state.error != null) AlertText(state.error) {}
                if (state.hosts.isEmpty()) {
                    Text("Nothing found yet. Ask the host to open their room and accept the visibility prompt.", fontSize = 13.sp)
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.hosts.sortedBy { it.displayName.lowercase() }, key = { it.id }) { host ->
                            OutlinedButton(
                                onClick = { onConnect(host) },
                                enabled = playerName.trim().isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(host.displayName) }
                        }
                    }
                }
            }
            is RoomConnectionState.Failed -> AlertText(state.reason) {}
            else -> Text("Preparing scan…")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onScanAgain, modifier = Modifier.weight(1f)) { Text("Scan again") }
            TextButton(onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
private fun ClientLobbyScreen(
    state: RoomConnectionState,
    onLeave: () -> Unit,
    onBackToBrowser: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Lobby", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        when (state) {
            is RoomConnectionState.Connecting -> Text("Connecting to ${state.hostName}…")
            is RoomConnectionState.Joined -> {
                Text(state.room.roomName, fontWeight = FontWeight.SemiBold)
                Text("Players ${state.room.players.size}/${state.room.playerLimit}")
                state.room.players.forEach { player ->
                    Text(if (player.isHost) "${player.displayName} · Host" else player.displayName)
                }
                Text("You're in. The game starts when the host taps Start.", fontSize = 12.sp, color = Color.DarkGray)
            }
            is RoomConnectionState.Disconnected -> AlertText(state.reason) {}
            is RoomConnectionState.Failed -> AlertText(state.reason) {}
            else -> Text("Waiting for the host…")
        }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = onBackToBrowser, modifier = Modifier.fillMaxWidth()) { Text("Find another room") }
        TextButton(onClick = onLeave, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Leave") }
    }
}

@Composable
private fun SetupScreen(
    count: Int,
    onCount: (Int) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
    playerName: String,
    onPlayerName: (String) -> Unit,
    roundMultiplier: Int,
    onRoundMultiplier: (Int) -> Unit
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Local game setup", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Pass one phone between players. Each person takes a turn adding to a story chain.")
        Text("Your name", fontWeight = FontWeight.SemiBold)
        TextEntry(playerName, { if (it.length <= 24) onPlayerName(it) }, "Player 1")
        Text("Players: $count", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (2..6).forEach { n -> FilterChip(selected = count == n, onClick = { onCount(n) }, label = { Text("$n") }) }
        }
        Text("Round length", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = roundMultiplier == 1, onClick = { onRoundMultiplier(1) }, label = { Text("100%") })
            FilterChip(selected = roundMultiplier == 2, onClick = { onRoundMultiplier(2) }, label = { Text("200%") })
        }
        Text(
            if (roundMultiplier == 2) "Two prompt chains per player (${count * 2} total chains)." else "One prompt chain per player ($count total chains).",
            fontSize = 12.sp,
            color = Color.DarkGray
        )
        ActionButton("Start demo", onStart)
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun GameScreen(
    state: GameState, engine: GameEngine, draft: String, onDraft: (String) -> Unit,
    drawing: Drawing, onDrawing: (Drawing) -> Unit, error: String?, onSubmit: () -> Unit, onExit: () -> Unit
) {
    val phase = state.currentPhase
    val chain = state.chains[state.currentChainIndex]
    val assignee = if (phase == Phase.PROMPT) state.players[state.currentChainIndex % state.players.size]
        else engine.nextAssignee(state.currentChainIndex, chain.entries.size)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("LOCAL DEMO", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f)); TextButton(onClick = onExit) { Text("Exit") }
        }
        Text("${phase.name.lowercase().replaceFirstChar { it.uppercase() }}", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Chain ${state.currentChainIndex + 1} of ${state.chains.size} · ${assignee.name}'s turn", color = Color.DarkGray)
        LinearProgressIndicator(
            progress = { (state.revision.toFloat() / (state.chains.size * (1 + (state.players.size - 1) * 2)).toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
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
                    OutlinedButton(onClick = { onDrawing(undoLastDrawingAction(drawing)) }, enabled = drawing.hasDrawingContent()) { Text("Undo") }
                    OutlinedButton(onClick = { onDrawing(Drawing(drawing.canvasAspectRatio, emptyList())) }, enabled = drawing.hasDrawingContent() || drawing.backgroundArgb != -1L) { Text("Clear") }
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
        ActionButton(if (phase == Phase.DRAW) "Submit drawing" else "Submit and pass phone", onSubmit,
            enabled = if (phase == Phase.DRAW) drawing.hasDrawingContent() || drawing.backgroundArgb != -1L else draft.isNotBlank())
    }
}

@Composable
private fun MultiplayerGameScreen(
    phase: Phase,
    deadlineEpochMillis: Long?,
    timesUp: Boolean,
    tasks: List<GameTask>,
    submitted: Int,
    total: Int,
    pendingTaskId: String?,
    error: String?,
    cancelled: Boolean,
    onSubmit: (GameTask, String?, Drawing?) -> Unit,
    onLeave: () -> Unit,
    onBackToLobby: (() -> Unit)? = null
) {
    var draft by remember { mutableStateOf("") }
    var drawing by remember { mutableStateOf(Drawing(1f, emptyList())) }
    var localPendingTask by remember { mutableStateOf<String?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    val task = tasks.firstOrNull()

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave this game?") },
            text = { Text("Your unsent work will be lost and the game may end for everyone.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; onLeave() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Stay") } }
        )
    }

    LaunchedEffect(task?.id) {
        draft = ""
        drawing = Drawing(1f, emptyList())
        localPendingTask = null
    }
    LaunchedEffect(error) {
        if (error != null) localPendingTask = null
    }
    LaunchedEffect(timesUp, task?.id) {
        if (timesUp && task != null && localPendingTask != task.id && pendingTaskId != task.id) {
            when (task.phase) {
                Phase.PROMPT, Phase.CAPTION -> if (draft.isNotBlank()) {
                    localPendingTask = task.id
                    onSubmit(task, draft.trim(), null)
                }
                Phase.DRAW -> if (drawing.hasDrawingContent()) {
                    localPendingTask = task.id
                    onSubmit(task, null, drawing)
                }
                Phase.REVEAL -> Unit
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("BLUETOOTH GAME", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (onBackToLobby != null) TextButton(onClick = onBackToLobby) { Text("Back to lobby") }
            TextButton(onClick = { if (cancelled) onLeave() else confirmLeave = true }) {
                Text(if (cancelled) "Exit" else "Leave game")
            }
        }
        Text(phase.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        RoundTimer(deadlineEpochMillis, timesUp)
        if (total > 0) {
            LinearProgressIndicator(
                progress = { (submitted.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text("Submitted $submitted of $total tasks for this phase.", fontSize = 12.sp, color = Color.DarkGray)
        }
        when {
            cancelled -> Text("This game was cancelled by the host.", color = Color(0xFF762D20))
            task == null -> Text("Your tasks are complete. Waiting for the other players…")
            else -> {
                Text("Chain ${task.chainId.removePrefix("chain-")} · ${tasks.indexOf(task) + 1} of ${tasks.size}", color = Color.DarkGray)
                when (task.phase) {
                    Phase.PROMPT -> {
                        Text("Write an imaginative prompt.")
                        TextEntry(draft, { if (it.length <= 500) draft = it }, "A penguin driving a tiny bus")
                    }
                    Phase.DRAW -> {
                        Text("Draw what you think this means.")
                        task.source?.text?.let { Text("Prompt: $it", fontWeight = FontWeight.SemiBold) }
                        DrawingPad(drawing, { drawing = it })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { drawing = undoLastDrawingAction(drawing) },
                                enabled = drawing.hasDrawingContent()
                            ) { Text("Undo") }
                            OutlinedButton(
                                onClick = { drawing = Drawing(drawing.canvasAspectRatio, emptyList()) },
                                enabled = drawing.hasDrawingContent() || drawing.backgroundArgb != -1L
                            ) { Text("Clear") }
                        }
                    }
                    Phase.CAPTION -> {
                        Text("Describe the drawing in one sentence.")
                        task.source?.drawing?.let { DrawingPreview(it) }
                        TextEntry(draft, { if (it.length <= 500) draft = it }, "What do you see?")
                    }
                    Phase.REVEAL -> Text("Preparing the reveal…")
                }
                val isPending = pendingTaskId == task.id || localPendingTask == task.id
                ActionButton(
                    if (isPending) "Submitting…" else if (task.phase == Phase.DRAW) "Submit drawing" else "Submit",
                    onClick = {
                        localPendingTask = task.id
                        if (task.phase == Phase.DRAW) onSubmit(task, null, drawing)
                        else onSubmit(task, draft.trim(), null)
                    },
                    enabled = !isPending && when (task.phase) {
                        Phase.DRAW -> drawing.hasDrawingContent() || drawing.backgroundArgb != -1L
                        Phase.PROMPT, Phase.CAPTION -> draft.isNotBlank()
                        Phase.REVEAL -> false
                    }
                )
            }
        }
        if (error != null) AlertText(error) {}
    }
}

@Composable
private fun RevealScreen(
    state: GameState,
    exportStatus: String?,
    onExport: () -> Unit,
    onAgain: () -> Unit,
    onHome: () -> Unit
) {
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
                            if (entry.skipped) {
                                Text("Skipped — no submission received before time ran out.", color = Color.DarkGray)
                            } else {
                                if (entry.text != null) Text(entry.text)
                                if (entry.drawing != null) DrawingPreview(entry.drawing)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Save each chain as an animated GIF") }
        if (exportStatus != null) Text(exportStatus, fontSize = 12.sp, color = Color.DarkGray)
        ActionButton("Play again", onAgain)
        TextButton(onClick = onHome, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Home") }
    }
}

@Composable
private fun RoundTimer(deadlineEpochMillis: Long?, timesUp: Boolean) {
    var now by remember(deadlineEpochMillis, timesUp) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(deadlineEpochMillis, timesUp) {
        while (deadlineEpochMillis != null && !timesUp && now < deadlineEpochMillis) {
            delay(250)
            now = System.currentTimeMillis()
        }
    }
    val label = when {
        timesUp -> "Time's up!"
        deadlineEpochMillis == null -> "No round timer"
        else -> {
            val secondsLeft = ((deadlineEpochMillis - now).coerceAtLeast(0L) + 999L) / 1_000L
            "Time left: ${secondsLeft}s"
        }
    }
    Text(label, fontWeight = FontWeight.SemiBold, color = if (timesUp) Color(0xFF762D20) else Color.DarkGray)
}

@Composable
private fun DrawingPad(drawing: Drawing, onDrawing: (Drawing) -> Unit) {
    var active by remember { mutableStateOf<List<Point>>(emptyList()) }
    var drawingLimitReached by remember { mutableStateOf(false) }
    var customColorPickerOpen by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var tool by remember { mutableStateOf(DrawingTool.PEN) }
    var palette by remember { mutableStateOf(DrawingPalette.CLASSIC) }
    var colorArgb by remember { mutableLongStateOf(DrawingPalette.CLASSIC.colors.first().toArgbLong()) }
    var strokeWidth by remember { mutableFloatStateOf(0.012f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    val coroutineScope = rememberCoroutineScope()
    val existingPointCount = drawing.strokes.sumOf { it.points.size }
    val rasterBitmap = rememberDrawingBitmap(drawing, canvasSize)
    LaunchedEffect(drawing) { drawingLimitReached = false }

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
                    colorArgb = item.colors.first().toArgbLong()
                }, label = { Text(item.label) })
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            palette.colors.forEach { color ->
                val selected = colorArgb == color.toArgbLong()
                Box(
                    Modifier
                        .size(32.dp)
                        .background(color, CircleShape)
                        .border(if (selected) 3.dp else 1.dp, if (selected) Color.Black else Color.Gray, CircleShape)
                        .clickable { colorArgb = color.toArgbLong() }
                )
            }
        }
        OutlinedButton(onClick = { customColorPickerOpen = true }) { Text("Custom color") }
        if (customColorPickerOpen) {
            CustomColorDialog(
                initialColor = colorArgb,
                onDismiss = { customColorPickerOpen = false },
                onChoose = { colorArgb = it; customColorPickerOpen = false }
            )
        }
        Text("Pen size", fontSize = 12.sp)
        Slider(value = strokeWidth, onValueChange = { strokeWidth = it }, valueRange = 0.004f..0.05f)
        Text("Opacity: ${(opacity * 100).toInt()}%", fontSize = 12.sp)
        Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f)
        Text(
            when (tool) {
                DrawingTool.FILL -> "Tap to replace the connected area of the exact tapped color."
                DrawingTool.DROPPER -> "Tap any canvas area to sample its exact displayed color."
                else -> "Drag on the canvas to draw."
            },
            fontSize = 11.sp,
            color = Color.DarkGray
        )
        if (drawingLimitReached) {
            Text("Drawing limit reached. Undo or clear strokes before adding more.", fontSize = 11.sp, color = Color(0xFF762D20))
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(270.dp)
                .onSizeChanged { canvasSize = it }
                .border(1.dp, Color.DarkGray, RoundedCornerShape(8.dp))
                .pointerInput(tool, drawing, colorArgb, opacity, strokeWidth) {
                    detectTapGestures { offset ->
                        val point = Point((offset.x / size.width).coerceIn(0f, 1f), (offset.y / size.height).coerceIn(0f, 1f))
                        val canvasWidth = size.width
                        val canvasHeight = size.height
                        when (tool) {
                            DrawingTool.FILL -> {
                                if (drawing.fills.size >= DrawingValidator.MAX_FILLS) {
                                    drawingLimitReached = true
                                } else {
                                    coroutineScope.launch {
                                        val fill = withContext(Dispatchers.Default) {
                                            DrawingRasterizer.createFill(
                                                drawing,
                                                point,
                                                colorWithOpacity(colorArgb, opacity),
                                                canvasWidth,
                                                canvasHeight
                                            )
                                        }
                                        if (fill != null) onDrawing(drawing.copy(fills = drawing.fills + fill))
                                    }
                                }
                            }
                            DrawingTool.DROPPER -> {
                                coroutineScope.launch {
                                    val sampled = withContext(Dispatchers.Default) {
                                        DrawingRasterizer.sampleAt(
                                            drawing,
                                            point,
                                            canvasWidth,
                                            canvasHeight
                                        )
                                    }
                                    colorArgb = sampled
                                    opacity = sampled.toComposeColor().alpha.coerceIn(0.1f, 1f)
                                }
                            }
                            DrawingTool.PEN -> {
                                if (drawing.strokes.size >= DrawingValidator.MAX_STROKES ||
                                    existingPointCount >= DrawingValidator.MAX_POINTS
                                ) {
                                    drawingLimitReached = true
                                } else {
                                    onDrawing(drawing.copy(
                                        strokes = drawing.strokes + Stroke(colorWithOpacity(colorArgb, opacity), strokeWidth, listOf(point))
                                    ))
                                }
                            }
                            DrawingTool.SQUARE, DrawingTool.CIRCLE -> Unit
                        }
                    }
                }
                .pointerInput(tool, drawing, colorArgb, opacity, strokeWidth) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            if (tool == DrawingTool.PEN || tool == DrawingTool.SQUARE || tool == DrawingTool.CIRCLE) {
                                if (drawing.strokes.size >= DrawingValidator.MAX_STROKES ||
                                    existingPointCount >= DrawingValidator.MAX_POINTS
                                ) {
                                    active = emptyList()
                                    drawingLimitReached = true
                                } else {
                                    active = listOf(Point((offset.x / size.width).coerceIn(0f, 1f), (offset.y / size.height).coerceIn(0f, 1f)))
                                }
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            if (active.isNotEmpty()) {
                                if (existingPointCount + active.size < DrawingValidator.MAX_POINTS) {
                                    active = active + Point(
                                        (change.position.x / size.width).coerceIn(0f, 1f),
                                        (change.position.y / size.height).coerceIn(0f, 1f)
                                    )
                                } else {
                                    drawingLimitReached = true
                                }
                            }
                        },
                        onDragEnd = {
                            if (active.isNotEmpty()) {
                                val points = when (tool) {
                                    DrawingTool.SQUARE, DrawingTool.CIRCLE -> shapePoints(tool, active.first(), active.last(), size.width.toFloat(), size.height.toFloat())
                                    else -> active
                                }
                                if (existingPointCount + points.size > DrawingValidator.MAX_POINTS ||
                                    drawing.strokes.size >= DrawingValidator.MAX_STROKES
                                ) {
                                    drawingLimitReached = true
                                } else {
                                    onDrawing(drawing.copy(strokes = drawing.strokes + Stroke(
                                        colorWithOpacity(colorArgb, opacity), strokeWidth, points
                                    )))
                                }
                                active = emptyList()
                            }
                        },
                        onDragCancel = { active = emptyList() }
                    )
                }
        ) {
            if (rasterBitmap != null) {
                drawContext.canvas.nativeCanvas.drawBitmap(rasterBitmap, 0f, 0f, null)
            } else {
                drawRect(drawing.backgroundArgb.toComposeColor())
                drawing.strokes.forEach { drawStroke(it) }
            }
            if (active.isNotEmpty()) {
                val activePoints = if (tool == DrawingTool.SQUARE || tool == DrawingTool.CIRCLE) {
                    shapePoints(tool, active.first(), active.last(), size.width, size.height)
                } else active
                drawStroke(Stroke(colorWithOpacity(colorArgb, opacity), strokeWidth, activePoints))
            }
        }
    }
}

@Composable
private fun DrawingPreview(drawing: Drawing) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val rasterBitmap = rememberDrawingBitmap(drawing, canvasSize)
    Canvas(
        Modifier.fillMaxWidth().height(170.dp)
            .onSizeChanged { canvasSize = it }
            .border(1.dp, Color.LightGray, RoundedCornerShape(8.dp))
            .background(Color.White)
    ) {
        if (rasterBitmap != null) {
            drawContext.canvas.nativeCanvas.drawBitmap(rasterBitmap, 0f, 0f, null)
        } else {
            drawRect(drawing.backgroundArgb.toComposeColor())
            drawing.strokes.forEach { drawStroke(it) }
        }
    }
}

private data class DrawingBitmapFrame(val drawing: Drawing, val size: IntSize, val bitmap: Bitmap)

@Composable
private fun rememberDrawingBitmap(drawing: Drawing, size: IntSize): Bitmap? {
    var frame by remember { mutableStateOf<DrawingBitmapFrame?>(null) }
    LaunchedEffect(drawing, size) {
        if (size.width > 0 && size.height > 0) {
            val bitmap = withContext(Dispatchers.Default) {
                DrawingRasterizer.render(drawing, size.width, size.height)
            }
            frame = DrawingBitmapFrame(drawing, size, bitmap)
        }
    }
    DisposableEffect(frame) {
        val bitmap = frame?.bitmap
        onDispose {
            if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
        }
    }
    return frame?.takeIf { it.drawing == drawing && it.size == size }?.bitmap
}

@Composable
private fun CustomColorDialog(
    initialColor: Long,
    onDismiss: () -> Unit,
    onChoose: (Long) -> Unit
) {
    var hsv by remember(initialColor) { mutableStateOf(argbToHsv(initialColor)) }
    val preview = hsvToArgb(hsv[0], hsv[1], hsv[2])
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a custom color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Hue: ${hsv[0].toInt()}°", fontSize = 12.sp)
                Slider(value = hsv[0], onValueChange = { hsv = hsv.copyOf().also { values -> values[0] = it } }, valueRange = 0f..360f)
                Text("Saturation: ${(hsv[1] * 100).toInt()}%", fontSize = 12.sp)
                Slider(value = hsv[1], onValueChange = { hsv = hsv.copyOf().also { values -> values[1] = it } }, valueRange = 0f..1f)
                Text("Brightness: ${(hsv[2] * 100).toInt()}%", fontSize = 12.sp)
                Slider(value = hsv[2], onValueChange = { hsv = hsv.copyOf().also { values -> values[2] = it } }, valueRange = 0f..1f)
                Box(
                    Modifier.fillMaxWidth().height(42.dp)
                        .background(preview.toComposeColor(), RoundedCornerShape(8.dp))
                        .border(1.dp, Color.Gray, RoundedCornerShape(8.dp))
                )
                Text("#%06X".format(preview.toInt() and 0xFFFFFF), fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onChoose(preview) }) { Text("Use color") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun Drawing.hasDrawingContent(): Boolean = strokes.isNotEmpty() || fills.isNotEmpty()

private fun undoLastDrawingAction(drawing: Drawing): Drawing {
    val lastFill = drawing.fills.lastOrNull()
    if (lastFill != null && lastFill.afterStrokeCount == drawing.strokes.size) {
        return drawing.copy(fills = drawing.fills.dropLast(1))
    }
    if (drawing.strokes.isEmpty()) return drawing
    val remainingStrokes = drawing.strokes.dropLast(1)
    return drawing.copy(
        strokes = remainingStrokes,
        fills = drawing.fills.filter { it.afterStrokeCount <= remainingStrokes.size }
    )
}

private fun DrawScope.drawStroke(stroke: Stroke) {
    val color = stroke.colorArgb.toComposeColor()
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
        style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = width,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
    )
}

private fun colorWithOpacity(colorArgb: Long, opacity: Float): Long =
    colorArgb.toComposeColor().copy(alpha = opacity).toArgbLong()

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

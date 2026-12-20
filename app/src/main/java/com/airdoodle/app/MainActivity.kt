package com.airdoodle.app

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.provider.DocumentsContract
import android.os.Bundle
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airdoodle.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AirDoodleApp() }
    }
}

private enum class Screen { HOME, SETUP, HOST_SETUP, HOST_LOBBY, JOIN_BROWSER, CLIENT_LOBBY, HOST_GAME, CLIENT_GAME, GAME, REVEAL }

private val EmptyDrawing = Drawing(1f, emptyList())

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
    var multiplayerReveal by rememberSaveable { mutableStateOf(false) }
    var roundMultiplier by remember { mutableIntStateOf(1) }
    var state by remember { mutableStateOf<GameState?>(null) }
    var draft by remember { mutableStateOf("") }
    var drawing by remember { mutableStateOf(EmptyDrawing) }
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
        if (result.resultCode == Activity.RESULT_OK && action != null) {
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
                        state = engine.createEmptyGame(); draft = ""; drawing = EmptyDrawing; error = null; screen = Screen.GAME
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
                        gameError = hostGameError,
                        onClearGameError = { roomController.clearHostGameError() },
                        onStartGame = {
                            roomController.startGame(gameRoundMultiplier)
                            screen = Screen.HOST_GAME
                        },
                        onKick = { roomController.kickPlayer(it) },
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
                        tasks = clientGameState?.tasks.orEmpty(),
                        submitted = clientGameState?.submitted ?: 0,
                        total = clientGameState?.total ?: 0,
                        pendingTaskId = clientGameState?.pendingTaskId,
                        error = clientGameState?.error ?: (roomConnectionState as? RoomConnectionState.Disconnected)?.reason,
                        cancelled = clientGameState?.isCancelled == true ||
                            roomConnectionState is RoomConnectionState.Disconnected,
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
                                state = updated; draft = ""; drawing = EmptyDrawing; error = null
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
    error: String?,
    onClearError: () -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Host a game", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Room name")
        TextEntry(roomName, onRoomName, "AirDoodle room")
        Text("Your name")
        TextEntry(playerName, onPlayerName, "Player 1")
        Text("Max players: $playerLimit (including you)")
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
            if (roundMultiplier == 2) "Two story chains per player (${playerLimit * 2} total)." else "One story chain per player ($playerLimit total).",
            fontSize = 12.sp,
            color = Color.DarkGray
        )
        Text("Next, Android will ask to make this phone visible to nearby players for 5 minutes.", fontSize = 12.sp, color = Color.DarkGray)
        if (error != null) AlertText(error, onClearError)
        ActionButton("Open room", onStart, enabled = roomName.trim().isNotBlank() && playerName.trim().isNotBlank())
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun HostLobbyScreen(
    state: RoomConnectionState,
    deviceName: String?,
    roundMultiplier: Int,
    onRoundMultiplier: (Int) -> Unit,
    gameError: String?,
    onClearGameError: () -> Unit,
    onStartGame: () -> Unit,
    onKick: (String) -> Unit,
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
                        Text(
                            if (player.isHost) "${player.displayName} (you, host)" else player.displayName,
                            Modifier.weight(1f)
                        )
                        if (!player.isHost && state.status != "Game in progress") {
                            TextButton(onClick = { onKick(player.id) }) { Text("Remove") }
                        }
                    }
                }
                Text("Game length", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = roundMultiplier == 1, onClick = { onRoundMultiplier(1) }, label = { Text("100%") })
                    FilterChip(selected = roundMultiplier == 2, onClick = { onRoundMultiplier(2) }, label = { Text("200%") })
                }
                if (gameError != null) AlertText(gameError, onClearGameError)
                if (state.room.players.size < 2) {
                    Text("Waiting for at least one more player…", fontSize = 12.sp, color = Color.DarkGray)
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
                    Text("Nothing found yet. Ask the host to open their room and keep the visibility prompt accepted.", fontSize = 13.sp)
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
                    Text(if (player.isHost) "${player.displayName} (host)" else player.displayName)
                }
                Text("You're in. The game starts when the host taps Start.", fontSize = 12.sp, color = Color.DarkGray)
            }
            is RoomConnectionState.Disconnected -> AlertText(state.reason) {}
            is RoomConnectionState.Failed -> AlertText(state.reason) {}
            else -> Text("Connecting…")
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
        Text("One-phone game", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Pass one phone around. Each person takes a turn adding to a story chain.")
        Text("Your name", fontWeight = FontWeight.SemiBold)
        TextEntry(playerName, { if (it.length <= 24) onPlayerName(it) }, "Player 1")
        Text("Players: $count", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (2..6).forEach { n -> FilterChip(selected = count == n, onClick = { onCount(n) }, label = { Text("$n") }) }
        }
        Text("Game length", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = roundMultiplier == 1, onClick = { onRoundMultiplier(1) }, label = { Text("100%") })
            FilterChip(selected = roundMultiplier == 2, onClick = { onRoundMultiplier(2) }, label = { Text("200%") })
        }
        Text(
            if (roundMultiplier == 2) "Two story chains per player (${count * 2} total)." else "One story chain per player ($count total).",
            fontSize = 12.sp,
            color = Color.DarkGray
        )
        ActionButton("Start game", onStart)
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
            Text("ONE-PHONE GAME", fontSize = 11.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f)); TextButton(onClick = onExit) { Text("Exit") }
        }
        Text(phase.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 25.sp, fontWeight = FontWeight.Bold)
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
            enabled = if (phase == Phase.DRAW) !drawing.isBlank() else draft.isNotBlank())
    }
}

@Composable
private fun MultiplayerGameScreen(
    phase: Phase,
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
    var drawing by remember { mutableStateOf(EmptyDrawing) }
    var localPendingTask by remember { mutableStateOf<String?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    val task = tasks.firstOrNull()

    LaunchedEffect(task?.id) {
        draft = ""
        drawing = EmptyDrawing
        localPendingTask = null
    }
    LaunchedEffect(error) {
        if (error != null) localPendingTask = null
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave this game?") },
            text = { Text("Your unsent work will be lost and the game may end for everyone.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; onLeave() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Stay") } }
        )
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
        if (total > 0 && !cancelled) {
            LinearProgressIndicator(
                progress = { (submitted.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text("$submitted of $total done this round", fontSize = 12.sp, color = Color.DarkGray)
        }
        when {
            cancelled -> Text("The game ended. Tap Exit to go back.", color = Color(0xFF762D20))
            task == null -> Text("Your part is done. Waiting for the other players…")
            else -> {
                if (tasks.size > 1) Text("Task 1 of ${tasks.size} for you this round", color = Color.DarkGray)
                when (task.phase) {
                    Phase.PROMPT -> {
                        Text("Write an imaginative prompt.")
                        TextEntry(draft, { if (it.length <= 500) draft = it }, "A penguin driving a tiny bus")
                    }
                    Phase.DRAW -> {
                        Text("Draw what you think this means.")
                        task.source?.text?.let { Text("Prompt: $it", fontWeight = FontWeight.SemiBold) }
                        DrawingPad(drawing, { drawing = it })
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
                    if (isPending) "Sending…" else if (task.phase == Phase.DRAW) "Submit drawing" else "Submit",
                    onClick = {
                        localPendingTask = task.id
                        if (task.phase == Phase.DRAW) onSubmit(task, null, drawing)
                        else onSubmit(task, draft.trim(), null)
                    },
                    enabled = !isPending && when (task.phase) {
                        Phase.DRAW -> !drawing.isBlank()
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
                        Text(chain.id.replace("chain-", "Chain "), fontWeight = FontWeight.Bold)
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
        OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Save each chain as an animated GIF") }
        if (exportStatus != null) Text(exportStatus, fontSize = 12.sp, color = Color.DarkGray)
        ActionButton("Play again", onAgain)
        TextButton(onClick = onHome, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Home") }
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

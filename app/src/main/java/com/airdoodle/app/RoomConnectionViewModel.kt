package com.airdoodle.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airdoodle.session.ClientRoomSession
import com.airdoodle.session.ClientRoomStatus
import com.airdoodle.session.ClientGameSession
import com.airdoodle.session.ClientGameUiState
import com.airdoodle.session.HostGameSession
import com.airdoodle.session.HostGameUiState
import com.airdoodle.session.HostRoomSession
import com.airdoodle.session.RoomSnapshot
import com.airdoodle.domain.Drawing
import com.airdoodle.domain.GameTask
import com.airdoodle.transport.bluetooth.BluetoothClassicTransport
import com.airdoodle.transport.bluetooth.BluetoothDiscovery
import com.airdoodle.transport.bluetooth.BluetoothPeerConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class NearbyHost(
    val id: String,
    val displayName: String,
    val device: BluetoothDevice
)

sealed interface RoomConnectionState {
    data object Idle : RoomConnectionState
    data class Hosting(val room: RoomSnapshot, val status: String) : RoomConnectionState
    data class Browsing(
        val hosts: List<NearbyHost> = emptyList(),
        val isScanning: Boolean = true,
        val error: String? = null
    ) : RoomConnectionState
    data class Connecting(val hostName: String) : RoomConnectionState
    data class Joined(val room: RoomSnapshot) : RoomConnectionState
    data class Disconnected(val reason: String) : RoomConnectionState
    data class Failed(val reason: String) : RoomConnectionState
}

/** Host errors arrive as "CODE: message"; players only need the message. */
private fun friendlyReason(reason: String): String = reason.replace(Regex("^[A-Z][A-Z0-9_]+: "), "")

class RoomConnectionViewModel(application: Application) : AndroidViewModel(application) {
    private val transport = BluetoothClassicTransport(application)
    private val discovery = BluetoothDiscovery(application)
    private val _state = MutableStateFlow<RoomConnectionState>(RoomConnectionState.Idle)
    val state: StateFlow<RoomConnectionState> = _state.asStateFlow()
    private val _hostGameState = MutableStateFlow<HostGameUiState?>(null)
    val hostGameState: StateFlow<HostGameUiState?> = _hostGameState.asStateFlow()
    private val _hostGameError = MutableStateFlow<String?>(null)
    val hostGameError: StateFlow<String?> = _hostGameError.asStateFlow()
    private val _clientGameState = MutableStateFlow<ClientGameUiState?>(null)
    val clientGameState: StateFlow<ClientGameUiState?> = _clientGameState.asStateFlow()

    private var hostSession: HostRoomSession? = null
    private var clientSession: ClientRoomSession? = null
    private var hostGameSession: HostGameSession? = null
    private var clientGameSession: ClientGameSession? = null
    private var hostGameStarting = false
    private var discoveryJob: Job? = null
    private var connectionJob: Job? = null
    private var hostSnapshotJob: Job? = null
    private var hostStatusJob: Job? = null
    private var hostGameStateJob: Job? = null
    private var clientGameStateJob: Job? = null

    fun bluetoothAvailable(): Boolean = transport.isAvailable()

    @SuppressLint("MissingPermission")
    fun bluetoothEnabled(): Boolean = transport.isEnabled()

    /** The name other players will see when scanning for this phone. */
    @SuppressLint("MissingPermission")
    fun deviceName(): String? = try {
        BluetoothAdapter.getDefaultAdapter()?.name?.takeIf { it.isNotBlank() }
    } catch (_: SecurityException) {
        null
    }

    @SuppressLint("MissingPermission")
    fun startHosting(roomName: String, hostName: String, playerLimit: Int) {
        try {
            val listener = transport.openServer()
            try {
                val session = HostRoomSession(
                    listener = listener,
                    roomName = roomName,
                    hostName = hostName,
                    playerLimit = playerLimit,
                    parentScope = viewModelScope
                )
                hostSession = session
                session.start()
                _state.value = RoomConnectionState.Hosting(session.snapshot.value, session.status.value)
                hostSnapshotJob = viewModelScope.launch {
                    session.snapshot.collect { room ->
                        val current = _state.value as? RoomConnectionState.Hosting ?: return@collect
                        _state.value = current.copy(room = room)
                    }
                }
                hostStatusJob = viewModelScope.launch {
                    session.status.collect { status ->
                        val current = _state.value as? RoomConnectionState.Hosting ?: return@collect
                        _state.value = current.copy(status = status)
                    }
                }
            } catch (error: Exception) {
                listener.close()
                throw error
            }
        } catch (error: Exception) {
            _state.value = RoomConnectionState.Failed(error.message ?: "Could not start the Bluetooth room.")
        }
    }

    @SuppressLint("MissingPermission")
    fun startBrowsing() {
        discoveryJob?.cancel()
        _state.value = RoomConnectionState.Browsing()
        discoveryJob = viewModelScope.launch {
            try {
                withTimeoutOrNull(30_000L) {
                    discovery.discover().collect { nearby ->
                        val current = _state.value as? RoomConnectionState.Browsing ?: return@collect
                        val host = NearbyHost(
                            id = nearby.device.address,
                            displayName = nearby.displayName,
                            device = nearby.device
                        )
                        _state.value = current.copy(
                            hosts = (current.hosts.filterNot { it.id == host.id } + host)
                        )
                    }
                }
                val current = _state.value as? RoomConnectionState.Browsing
                if (current != null) _state.value = current.copy(isScanning = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val current = _state.value as? RoomConnectionState.Browsing
                if (current != null) {
                    _state.value = current.copy(
                        isScanning = false,
                        error = error.message ?: "Bluetooth discovery failed."
                    )
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(host: NearbyHost, playerName: String) {
        discoveryJob?.cancel()
        connectionJob?.cancel()
        _state.value = RoomConnectionState.Connecting(host.displayName)
        connectionJob = viewModelScope.launch {
            var pendingConnection: BluetoothPeerConnection? = null
            try {
                val connection = transport.connect(host.device)
                pendingConnection = connection
                val session = ClientRoomSession.join(connection, playerName, viewModelScope)
                pendingConnection = null
                clientSession = session
                val gameSession = ClientGameSession(session, viewModelScope)
                clientGameSession = gameSession
                clientGameStateJob?.cancel()
                clientGameStateJob = viewModelScope.launch {
                    gameSession.state.collect { _clientGameState.value = it }
                }
                session.status.collect { status ->
                    when (status) {
                        is ClientRoomStatus.Joined -> _state.value = RoomConnectionState.Joined(status.room)
                        is ClientRoomStatus.Disconnected ->
                            _state.value = RoomConnectionState.Disconnected(friendlyReason(status.reason))
                        ClientRoomStatus.HostClosed -> _state.value = RoomConnectionState.Disconnected("The host closed the room.")
                        ClientRoomStatus.Connecting -> _state.value = RoomConnectionState.Connecting(host.displayName)
                    }
                }
            } catch (cancelled: CancellationException) {
                pendingConnection?.close()
                throw cancelled
            } catch (error: Exception) {
                pendingConnection?.close()
                _state.value = RoomConnectionState.Failed(
                    if (error is com.airdoodle.transport.protocol.HandshakeException) error.message
                    else "Could not join ${host.displayName}. Make sure that phone is hosting an AirDoodle room, then try again."
                )
            }
        }
    }

    fun stopBrowsing() {
        discoveryJob?.cancel()
        discoveryJob = null
    }

    fun startGame(roundMultiplier: Int, timerDurationSeconds: Int) {
        val room = hostSession
        if (room == null) {
            _hostGameError.value = "The host room is no longer available."
            return
        }
        if (hostGameSession != null) {
            _hostGameError.value = "A game has already started in this room."
            return
        }
        if (hostGameStarting) return
        hostGameStarting = true
        _hostGameError.value = null
        viewModelScope.launch {
            var candidate: HostGameSession? = null
            try {
                val gameSession = HostGameSession(room, roundMultiplier, timerDurationSeconds, viewModelScope)
                candidate = gameSession
                hostGameSession = gameSession
                hostGameStateJob?.cancel()
                hostGameStateJob = viewModelScope.launch {
                    gameSession.state.collect { _hostGameState.value = it }
                }
                gameSession.start()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _hostGameError.value = error.message ?: "Could not start the multiplayer game."
            } finally {
                hostGameStarting = false
                candidate?.let { gameSession ->
                    if (gameSession.state.value == null && hostGameSession === gameSession) {
                        gameSession.close()
                        hostGameSession = null
                        hostGameStateJob?.cancel()
                        hostGameStateJob = null
                        _hostGameState.value = null
                    }
                }
            }
        }
    }

    fun clearHostGameError() {
        _hostGameError.value = null
    }

    fun removeLobbyPlayer(playerId: String) {
        val session = hostSession ?: return
        viewModelScope.launch {
            try {
                session.removePlayer(playerId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _hostGameError.value = error.message ?: "Could not remove this player."
            }
        }
    }

    fun submitHostTask(taskId: String, text: String? = null, drawing: Drawing? = null) {
        val session = hostGameSession ?: return
        viewModelScope.launch {
            try {
                session.submitLocal(taskId, text, drawing)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _hostGameError.value = error.message ?: "Could not submit the host task."
            }
        }
    }

    fun submitClientTask(task: GameTask, text: String? = null, drawing: Drawing? = null) {
        clientGameSession?.submit(task, text, drawing)
    }

    fun leaveRoom() {
        hostGameStarting = false
        stopBrowsing()
        connectionJob?.cancel()
        connectionJob = null
        hostGameSession?.close()
        hostGameSession = null
        clientGameSession?.close()
        clientGameSession = null
        hostGameStateJob?.cancel()
        hostGameStateJob = null
        clientGameStateJob?.cancel()
        clientGameStateJob = null
        _hostGameState.value = null
        _hostGameError.value = null
        _clientGameState.value = null
        hostSnapshotJob?.cancel()
        hostStatusJob?.cancel()
        hostSession?.close()
        hostSession = null
        val session = clientSession
        clientSession = null
        if (session != null) {
            viewModelScope.launch {
                try {
                    session.leave()
                } catch (error: Exception) {
                    _state.value = RoomConnectionState.Disconnected(error.message ?: "Could not leave the room cleanly.")
                }
            }
        }
        _state.value = RoomConnectionState.Idle
    }

    override fun onCleared() {
        stopBrowsing()
        connectionJob?.cancel()
        hostGameSession?.close()
        clientGameSession?.close()
        hostGameStateJob?.cancel()
        clientGameStateJob?.cancel()
        hostSnapshotJob?.cancel()
        hostStatusJob?.cancel()
        hostSession?.close()
        clientSession?.close()
        super.onCleared()
    }
}

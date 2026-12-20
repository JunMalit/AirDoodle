package com.airdoodle.session

import android.Manifest
import androidx.annotation.RequiresPermission
import com.airdoodle.transport.bluetooth.BluetoothHostListener
import com.airdoodle.transport.bluetooth.BluetoothPeerConnection
import com.airdoodle.transport.bluetooth.BluetoothRoomHandshake
import com.airdoodle.transport.protocol.ProtocolEnvelope
import com.airdoodle.transport.protocol.RoomHandshake
import com.airdoodle.transport.protocol.RoomMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import java.io.Closeable

data class HostPeerMessage(val playerId: String, val envelope: ProtocolEnvelope)

/**
 * Host-owned room lifecycle. The accept loop performs handshakes sequentially,
 * then each admitted peer gets exactly one reader coroutine.
 */
class HostRoomSession(
    private val listener: BluetoothHostListener,
    roomName: String,
    hostName: String,
    playerLimit: Int = 6,
    parentScope: CoroutineScope
) : Closeable {
    private val host = RoomPlayer(RoomHandshake.newPlayerId(), hostName.trim(), isHost = true)
    private val membership = RoomMembership(RoomHandshake.newSessionId(), roomName.trim(), playerLimit, host)
    private val lock = Mutex()
    private val peers = linkedMapOf<String, BluetoothPeerConnection>()
    private val peerJobs = linkedMapOf<String, Job>()
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val _snapshot = MutableStateFlow(membership.snapshot())
    val snapshot: StateFlow<RoomSnapshot> = _snapshot.asStateFlow()
    private val _status = MutableStateFlow("Hosting")
    val status: StateFlow<String> = _status.asStateFlow()
    private val inboundMessages = Channel<HostPeerMessage>(Channel.BUFFERED)
    val messages: Flow<HostPeerMessage> = inboundMessages.receiveAsFlow()
    private var acceptJob: Job? = null
    @Volatile private var closed = false
    @Volatile private var accepting = true

    init {
        require(roomName.isNotBlank()) { "Room name cannot be blank." }
        require(hostName.isNotBlank()) { "Host name cannot be blank." }
        require(playerLimit in 2..6)
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    fun start() {
        check(!closed) { "Room is closed." }
        check(acceptJob == null) { "Room is already running." }
        acceptJob = scope.launch(Dispatchers.IO) {
            _status.value = "Waiting for players"
            while (isActive && !closed && accepting) {
                val connection = try {
                    listener.accept()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (!closed && accepting) _status.value = error.message ?: "Host listener stopped"
                    break
                }
                admit(connection)
            }
        }
    }

    private suspend fun admit(connection: BluetoothPeerConnection) {
        try {
            val accepted = lock.withLock {
                BluetoothRoomHandshake.accept(
                    connection = connection,
                    sessionId = membership.sessionId,
                    roomName = membership.roomName,
                    currentPlayerCount = membership.count,
                    playerLimit = membership.playerLimit
                ).also {
                    membership.add(RoomPlayer(it.playerId, it.displayName))
                    peers[it.playerId] = connection
                    _snapshot.value = membership.snapshot()
                }
            }
            broadcastSnapshot()
            val job = scope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                readPeer(accepted.playerId, connection)
            }
            lock.withLock { peerJobs[accepted.playerId] = job }
            job.start()
        } catch (cancelled: CancellationException) {
            connection.close()
            throw cancelled
        } catch (_: Exception) {
            connection.close()
        }
    }

    private suspend fun readPeer(playerId: String, connection: BluetoothPeerConnection) {
        try {
            while (!closed) {
                val message = connection.readNext() ?: break
                if (message.sessionId != membership.sessionId || message.senderId != playerId) {
                    connection.send(RoomMessages.error(membership.sessionId, "NOT_AUTHORIZED", "Message identity does not match this connection."))
                    break
                }
                when (message.type) {
                    "LEAVE_ROOM" -> break
                    "SUBMISSION" -> inboundMessages.send(HostPeerMessage(playerId, message))
                    "PING" -> connection.send(ProtocolEnvelope(
                        type = "PONG", sessionId = membership.sessionId,
                        senderId = host.id, sequence = message.sequence
                    ))
                    "STATE_RESYNC_REQUEST" -> connection.send(RoomMessages.snapshot(snapshot.value))
                    else -> connection.send(RoomMessages.error(
                        membership.sessionId, "INVALID_MESSAGE", "Message is not valid during the lobby."
                    ))
                }
            }
        } catch (_: Exception) {
            // A dropped socket is handled by the same membership cleanup path.
        } finally {
            removePeer(playerId)
        }
    }

    private suspend fun removePeer(playerId: String) {
        val connection = lock.withLock {
            val removed = peers.remove(playerId) ?: return
            peerJobs.remove(playerId)
            membership.remove(playerId)
            _snapshot.value = membership.snapshot()
            removed
        }
        connection.close()
        if (!closed) broadcastSnapshot()
    }

    suspend fun removePlayer(playerId: String) {
        check(accepting) { "Players can only be removed before the game starts." }
        val player = snapshot.value.players.firstOrNull { it.id == playerId }
            ?: throw IllegalArgumentException("Player is no longer in the room.")
        require(!player.isHost) { "The host cannot be removed." }
        val connection = lock.withLock { peers[playerId] }
            ?: throw IllegalStateException("Player is no longer connected.")
        var notificationFailure: Exception? = null
        try {
            connection.send(RoomMessages.playerRemoved(
                membership.sessionId,
                host.id,
                "The host removed you from the room."
            ))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            notificationFailure = error
        } finally {
            removePeer(playerId)
        }
        notificationFailure?.let {
            throw IllegalStateException("Player was removed, but the client could not be notified.", it)
        }
    }

    private suspend fun broadcastSnapshot() {
        val current = snapshot.value
        val message = RoomMessages.snapshot(current)
        val failed = mutableListOf<String>()
        val destinations = lock.withLock { peers.toMap() }
        destinations.forEach { (id, connection) ->
            try { connection.send(message) } catch (_: Exception) { failed += id }
        }
        failed.forEach { removePeer(it) }
    }

    fun stopAccepting() {
        if (closed || !accepting) return
        accepting = false
        acceptJob?.cancel()
        runCatching { listener.close() }
        _status.value = "Game in progress"
    }

    suspend fun sendTo(playerId: String, envelope: ProtocolEnvelope) {
        require(envelope.sessionId == membership.sessionId) { "Message belongs to another room." }
        val connection = lock.withLock { peers[playerId] }
            ?: throw IllegalStateException("Player is no longer connected.")
        try {
            connection.send(envelope)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            removePeer(playerId)
            throw error
        }
    }

    suspend fun broadcast(envelope: ProtocolEnvelope) {
        require(envelope.sessionId == membership.sessionId) { "Message belongs to another room." }
        val destinations = lock.withLock { peers.toMap() }
        val failed = mutableListOf<String>()
        destinations.forEach { (id, connection) ->
            try {
                connection.send(envelope)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed += id
            }
        }
        failed.forEach { removePeer(it) }
        if (failed.isNotEmpty()) throw IllegalStateException("Could not deliver a room message to every connected player.")
    }

    override fun close() {
        if (closed) return
        closed = true
        accepting = false
        inboundMessages.close()
        _status.value = "Room closed"
        acceptJob?.cancel()
        runCatching { listener.close() }
        scope.launch {
            val active = lock.withLock { peers.toMap().also { peers.clear(); peerJobs.clear() } }
            active.values.forEach { connection ->
                runCatching {
                    connection.send(ProtocolEnvelope(
                        type = "HOST_SHUTDOWN",
                        sessionId = membership.sessionId,
                        senderId = host.id
                    ))
                }
                connection.close()
            }
            scope.cancel()
        }
    }
}

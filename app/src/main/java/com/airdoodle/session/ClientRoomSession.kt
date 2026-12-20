package com.airdoodle.session

import com.airdoodle.transport.bluetooth.BluetoothPeerConnection
import com.airdoodle.transport.bluetooth.BluetoothRoomHandshake
import com.airdoodle.transport.protocol.JoinedRoom
import com.airdoodle.transport.protocol.ProtocolEnvelope
import com.airdoodle.transport.protocol.RoomMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.Closeable

sealed interface ClientRoomStatus {
    data object Connecting : ClientRoomStatus
    data class Joined(val room: RoomSnapshot) : ClientRoomStatus
    data class Disconnected(val reason: String) : ClientRoomStatus
    data object HostClosed : ClientRoomStatus
}

/** Client lobby connection. This owns the only post-handshake socket reader. */
class ClientRoomSession private constructor(
    private val connection: BluetoothPeerConnection,
    private val joined: JoinedRoom,
    parentScope: CoroutineScope
) : Closeable {
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val _status = MutableStateFlow<ClientRoomStatus>(ClientRoomStatus.Connecting)
    val status: StateFlow<ClientRoomStatus> = _status.asStateFlow()
    private val inboundMessages = Channel<ProtocolEnvelope>(Channel.BUFFERED)
    val messages: Flow<ProtocolEnvelope> = inboundMessages.receiveAsFlow()
    val playerId: String get() = joined.playerId
    val sessionId: String get() = joined.sessionId
    private var reader: Job? = null
    private var lastRevision = -1L

    companion object {
        suspend fun join(
            connection: BluetoothPeerConnection,
            displayName: String,
            scope: CoroutineScope
        ): ClientRoomSession {
            val joined = try {
                BluetoothRoomHandshake.join(connection, displayName)
            } catch (error: Exception) {
                connection.close()
                throw error
            }
            return ClientRoomSession(connection, joined, scope).also { it.startReader() }
        }
    }

    private fun startReader() {
        reader = scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val message = connection.readNext() ?: break
                    if (message.sessionId != joined.sessionId) {
                        throw IllegalStateException("Host sent a message for another room.")
                    }
                    when (message.type) {
                        "ROOM_SNAPSHOT" -> {
                            val room = RoomMessages.parseSnapshot(message)
                            require(room.sessionId == joined.sessionId)
                            if (room.revision >= lastRevision) {
                                lastRevision = room.revision
                                _status.value = ClientRoomStatus.Joined(room)
                            }
                        }
                        "HOST_SHUTDOWN" -> {
                            _status.value = ClientRoomStatus.HostClosed
                            return@launch
                        }
                        "PLAYER_REMOVED" -> {
                            val reason = message.payload["reason"]?.toString()?.trim('"')
                                ?: "The host removed you from the room."
                            _status.value = ClientRoomStatus.Disconnected(reason)
                            return@launch
                        }
                        "ERROR" -> {
                            val code = message.payload["code"]?.toString()?.trim('"') ?: "ROOM_ERROR"
                            val detail = message.payload["message"]?.toString()?.trim('"') ?: "The host reported an error."
                            _status.value = ClientRoomStatus.Disconnected("$code: $detail")
                            return@launch
                        }
                        "PONG" -> Unit
                        "GAME_START", "TASK_ASSIGNMENT", "SUBMISSION_ACK", "PHASE_PROGRESS",
                        "PHASE_STARTED", "PHASE_TIME_UP", "PHASE_COMPLETED", "GAME_COMPLETED",
                        "REVEAL_DATA", "GAME_CANCELLED" ->
                            inboundMessages.send(message)
                        else -> throw IllegalStateException("Unexpected lobby message: ${message.type}")
                    }
                }
                if (_status.value !is ClientRoomStatus.HostClosed) {
                    _status.value = ClientRoomStatus.Disconnected("The host connection was closed.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _status.value = ClientRoomStatus.Disconnected(error.message ?: "Connection lost.")
            } finally {
                inboundMessages.close()
                connection.close()
            }
        }
    }

    suspend fun requestSnapshot() {
        connection.send(RoomMessages.control("STATE_RESYNC_REQUEST", joined.sessionId, joined.playerId))
    }

    suspend fun ping(sequence: Long = 0) {
        connection.send(ProtocolEnvelope(
            type = "PING", sessionId = joined.sessionId,
            senderId = joined.playerId, sequence = sequence
        ))
    }

    suspend fun sendSubmission(message: ProtocolEnvelope) {
        require(message.type == "SUBMISSION") { "Only game submissions may be sent by a client." }
        require(message.sessionId == joined.sessionId && message.senderId == joined.playerId) {
            "Submission identity does not match this room."
        }
        connection.send(message)
    }

    suspend fun leave() {
        runCatching {
            connection.send(RoomMessages.control("LEAVE_ROOM", joined.sessionId, joined.playerId))
        }
        close()
    }

    override fun close() {
        reader?.cancel()
        inboundMessages.close()
        connection.close()
        scope.cancel()
    }
}

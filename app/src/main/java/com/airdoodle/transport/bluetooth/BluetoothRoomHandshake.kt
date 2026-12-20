package com.airdoodle.transport.bluetooth

import com.airdoodle.transport.protocol.HandshakeException
import com.airdoodle.transport.protocol.JoinedRoom
import com.airdoodle.transport.protocol.ProtocolEnvelope
import com.airdoodle.transport.protocol.RoomHandshake
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/**
 * Small client/host handshake wrapper. It does not mutate room membership;
 * the caller adds AcceptedPeer only after this method returns successfully.
 */
object BluetoothRoomHandshake {
    suspend fun join(
        connection: BluetoothPeerConnection,
        displayName: String
    ): JoinedRoom {
        connection.send(RoomHandshake.hello(displayName))
        val response = connection.readNext()
            ?: throw IOException("Host disconnected before accepting the join request.")
        if (response.type == "REJECT") {
            val code = response.payload["code"]?.toString()?.trim('"') ?: "CONNECTION_REJECTED"
            val message = response.payload["message"]?.toString()?.trim('"') ?: "The host rejected the connection."
            throw HandshakeException(code, message)
        }
        return try {
            RoomHandshake.parseWelcome(response)
        } catch (error: IllegalArgumentException) {
            throw IOException("Host sent an invalid welcome response.", error)
        }
    }

    suspend fun accept(
        connection: BluetoothPeerConnection,
        sessionId: String,
        roomName: String,
        currentPlayerCount: Int,
        playerLimit: Int
    ): com.airdoodle.transport.protocol.AcceptedPeer {
        val hello = connection.readNext()
            ?: throw IOException("Client disconnected before sending HELLO.")
        val playerId = RoomHandshake.newPlayerId()
        val accepted = RoomHandshake.acceptHello(
            hello, sessionId, playerId, roomName, currentPlayerCount, playerLimit
        )
        val peer = accepted.getOrElse { error ->
            val handshakeError = error as? HandshakeException
            connection.send(RoomHandshake.reject(
                handshakeError?.code ?: "INVALID_MESSAGE",
                error.message ?: "Join request rejected."
            ))
            throw error
        }
        connection.send(RoomHandshake.welcome(
            sessionId = sessionId,
            playerId = playerId,
            roomName = roomName,
            playerCount = currentPlayerCount + 1,
            playerLimit = playerLimit
        ))
        return peer
    }
}

package com.airdoodle.transport.protocol

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.UUID

data class JoinedRoom(
    val sessionId: String,
    val playerId: String,
    val roomName: String,
    val playerCount: Int,
    val playerLimit: Int
)

data class AcceptedPeer(
    val sessionId: String,
    val playerId: String,
    val displayName: String
)

/**
 * Stateless wire handshake helpers. The host must call this before adding a
 * socket to its active room. Membership mutation remains a session-layer job.
 */
object RoomHandshake {
    private const val MAX_NAME_LENGTH = 24

    fun hello(displayName: String): ProtocolEnvelope {
        val safeName = displayName.trim()
        require(safeName.isNotEmpty() && safeName.length <= MAX_NAME_LENGTH) {
            "Player name must contain 1–$MAX_NAME_LENGTH characters."
        }
        return ProtocolEnvelope(
            type = "HELLO",
            payload = buildJsonObject {
                put("displayName", safeName)
                put("minProtocolVersion", PROTOCOL_VERSION)
                put("maxProtocolVersion", PROTOCOL_VERSION)
            }
        )
    }

    fun acceptHello(
        envelope: ProtocolEnvelope,
        sessionId: String,
        playerId: String,
        roomName: String,
        currentPlayerCount: Int,
        playerLimit: Int
    ): Result<AcceptedPeer> {
        if (envelope.type != "HELLO") return Result.failure(HandshakeException("INVALID_MESSAGE", "Expected HELLO."))
        if (playerLimit !in 2..6 || currentPlayerCount !in 1..playerLimit) {
            return Result.failure(HandshakeException("INVALID_MESSAGE", "Room capacity is invalid."))
        }
        if (currentPlayerCount >= playerLimit) return Result.failure(HandshakeException("ROOM_FULL", "The room is full."))
        if (sessionId.isBlank() || playerId.isBlank() || roomName.isBlank()) {
            return Result.failure(HandshakeException("INVALID_MESSAGE", "Room identity is invalid."))
        }
        val name = envelope.payload["displayName"]?.jsonPrimitive?.contentOrNull
            ?: return Result.failure(HandshakeException("INVALID_MESSAGE", "Player name is missing."))
        if (name.isBlank() || name.length > MAX_NAME_LENGTH) {
            return Result.failure(HandshakeException("INVALID_MESSAGE", "Player name is invalid."))
        }
        val minVersion = envelope.payload["minProtocolVersion"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        val maxVersion = envelope.payload["maxProtocolVersion"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        if (minVersion == null || maxVersion == null ||
            PROTOCOL_VERSION !in minVersion..maxVersion
        ) return Result.failure(HandshakeException("UNSUPPORTED_PROTOCOL", "No compatible protocol version."))

        return Result.success(AcceptedPeer(sessionId, playerId, name))
    }

    fun welcome(
        sessionId: String,
        playerId: String,
        roomName: String,
        playerCount: Int,
        playerLimit: Int
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "WELCOME",
        sessionId = sessionId,
        senderId = playerId,
        payload = buildJsonObject {
            put("roomName", roomName)
            put("playerCount", playerCount)
            put("playerLimit", playerLimit)
        }
    )

    fun reject(code: String, message: String): ProtocolEnvelope =
        ProtocolEnvelope(
            type = "REJECT",
            payload = buildJsonObject {
                put("code", code)
                put("message", message.take(120))
            }
        )

    fun parseWelcome(envelope: ProtocolEnvelope): JoinedRoom {
        if (envelope.type == "REJECT") {
            val code = envelope.payload["code"]?.jsonPrimitive?.contentOrNull ?: "CONNECTION_REJECTED"
            val message = envelope.payload["message"]?.jsonPrimitive?.contentOrNull ?: "The host rejected the connection."
            throw HandshakeException(code, message)
        }
        require(envelope.type == "WELCOME") { "Expected WELCOME." }
        val session = requireNotNull(envelope.sessionId) { "WELCOME is missing its session ID." }
        val player = requireNotNull(envelope.senderId) { "WELCOME is missing the assigned player ID." }
        val room = envelope.payload["roomName"]?.jsonPrimitive?.contentOrNull ?: "AirDoodle room"
        val count = envelope.payload["playerCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: error("WELCOME has an invalid player count.")
        val limit = envelope.payload["playerLimit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: error("WELCOME has an invalid player limit.")
        require(count in 1..limit && limit in 2..6) { "WELCOME room capacity is invalid." }
        return JoinedRoom(session, player, room, count, limit)
    }

    fun newSessionId(): String = UUID.randomUUID().toString()
    fun newPlayerId(): String = UUID.randomUUID().toString()
}

class HandshakeException(val code: String, override val message: String) : Exception(message)

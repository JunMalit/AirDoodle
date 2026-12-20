package com.airdoodle.transport.protocol

import com.airdoodle.session.RoomSnapshot
import com.airdoodle.session.RoomPlayer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.contentOrNull

object RoomMessages {
    fun playerRemoved(sessionId: String, hostId: String, reason: String): ProtocolEnvelope =
        ProtocolEnvelope(
            type = "PLAYER_REMOVED",
            sessionId = sessionId,
            senderId = hostId,
            payload = buildJsonObject { put("reason", reason.take(120)) }
        )

    fun snapshot(snapshot: RoomSnapshot): ProtocolEnvelope = ProtocolEnvelope(
        type = "ROOM_SNAPSHOT",
        sessionId = snapshot.sessionId,
        senderId = snapshot.players.first { it.isHost }.id,
        sequence = snapshot.revision,
        payload = buildJsonObject {
            put("roomName", snapshot.roomName)
            put("revision", snapshot.revision)
            put("playerLimit", snapshot.playerLimit)
            putJsonArray("players") {
                snapshot.players.forEach { player ->
                    addJsonObject {
                        put("id", player.id)
                        put("displayName", player.displayName)
                        put("isHost", player.isHost)
                    }
                }
            }
        }
    )

    fun parseSnapshot(envelope: ProtocolEnvelope): RoomSnapshot {
        require(envelope.type == "ROOM_SNAPSHOT") { "Expected ROOM_SNAPSHOT." }
        val sessionId = requireNotNull(envelope.sessionId) { "Snapshot has no session ID." }
        val roomName = envelope.payload["roomName"]?.jsonPrimitive?.contentOrNull
            ?: error("Snapshot has no room name.")
        val revision = envelope.payload["revision"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            ?: error("Snapshot has invalid revision.")
        val limit = envelope.payload["playerLimit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: error("Snapshot has invalid player limit.")
        val players = envelope.payload["players"]?.jsonArray?.map { value ->
            val item = value.jsonObject
            RoomPlayer(
                id = item["id"]?.jsonPrimitive?.contentOrNull ?: error("Player ID missing."),
                displayName = item["displayName"]?.jsonPrimitive?.contentOrNull ?: error("Player name missing."),
                isHost = item["isHost"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                    ?: error("Player host flag missing.")
            )
        } ?: error("Snapshot has no player list.")
        return RoomSnapshot(sessionId, roomName, revision, limit, players)
    }

    fun control(type: String, sessionId: String, senderId: String): ProtocolEnvelope {
        require(type in setOf("LEAVE_ROOM", "PING", "PONG", "STATE_RESYNC_REQUEST"))
        return ProtocolEnvelope(type = type, sessionId = sessionId, senderId = senderId)
    }

    fun error(sessionId: String, code: String, message: String): ProtocolEnvelope =
        ProtocolEnvelope(
            type = "ERROR",
            sessionId = sessionId,
            payload = buildJsonObject {
                put("code", code)
                put("message", message.take(120))
            }
        )
}

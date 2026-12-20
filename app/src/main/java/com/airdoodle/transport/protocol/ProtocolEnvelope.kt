package com.airdoodle.transport.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import java.util.UUID

const val PROTOCOL_VERSION = 1

/**
 * Versioned wire envelope. Handshake messages may omit sessionId/senderId.
 * Keep this type independent from Android so protocol logic remains testable.
 */
@Serializable
data class ProtocolEnvelope(
    val protocolVersion: Int = PROTOCOL_VERSION,
    val messageId: String = UUID.randomUUID().toString(),
    val type: String,
    val sessionId: String? = null,
    val senderId: String? = null,
    val sequence: Long = 0,
    val payload: JsonObject = buildJsonObject {}
)

object ProtocolJson {
    val format = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = false
    }

    fun encode(envelope: ProtocolEnvelope): ByteArray =
        format.encodeToString(ProtocolEnvelope.serializer(), envelope).encodeToByteArray()

    fun decode(bytes: ByteArray): ProtocolEnvelope {
        val envelope = format.decodeFromString<ProtocolEnvelope>(bytes.decodeToString())
        require(envelope.protocolVersion == PROTOCOL_VERSION) {
            "Unsupported protocol version: ${envelope.protocolVersion}"
        }
        require(envelope.messageId.isNotBlank() && envelope.messageId.length <= 64) {
            "Invalid message ID."
        }
        require(envelope.type.matches(Regex("[A-Z][A-Z0-9_]{0,47}"))) {
            "Invalid message type."
        }
        require(envelope.sequence >= 0) { "Invalid message sequence." }
        return envelope
    }
}

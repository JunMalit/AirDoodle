package com.airdoodle.transport.protocol

import com.airdoodle.domain.ChainEntry
import com.airdoodle.domain.GameTask
import com.airdoodle.domain.MultiplayerGameState
import com.airdoodle.domain.Phase
import com.airdoodle.domain.Player
import com.airdoodle.domain.StoryChain
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add

data class IncomingSubmission(
    val gameId: String,
    val taskId: String,
    val phase: Phase,
    val text: String?,
    val drawing: com.airdoodle.domain.Drawing?
)

data class GameStartDetails(
    val gameId: String,
    val phase: Phase,
    val roundMultiplier: Int,
    val playerCount: Int,
    val players: List<Player>
)

data class PhaseStartDetails(val phase: Phase, val timerDurationSeconds: Int)

object MultiplayerGameMessages {
    private val format = ProtocolJson.format

    fun gameStart(sessionId: String, hostId: String, state: MultiplayerGameState): ProtocolEnvelope =
        ProtocolEnvelope(
            type = "GAME_START",
            sessionId = sessionId,
            senderId = hostId,
            payload = buildJsonObject {
                put("gameId", state.gameId)
                put("phase", state.phase.name)
                put("roundMultiplier", state.roundMultiplier)
                put("playerCount", state.players.size)
                putJsonArray("players") {
                    state.players.forEach { add(format.encodeToJsonElement(Player.serializer(), it)) }
                }
            }
        )

    fun taskAssignment(
        sessionId: String,
        hostId: String,
        gameId: String,
        phase: Phase,
        tasks: List<GameTask>
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "TASK_ASSIGNMENT",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", gameId)
            put("phase", phase.name)
            putJsonArray("tasks") {
                tasks.forEach { add(format.encodeToJsonElement(GameTask.serializer(), it)) }
            }
        }
    )

    fun submission(
        sessionId: String,
        playerId: String,
        gameId: String,
        taskId: String,
        phase: Phase,
        text: String? = null,
        drawing: com.airdoodle.domain.Drawing? = null
    ): ProtocolEnvelope {
        require((text != null) xor (drawing != null)) { "A submission must contain exactly one content type." }
        return ProtocolEnvelope(
            type = "SUBMISSION",
            sessionId = sessionId,
            senderId = playerId,
            payload = buildJsonObject {
                put("gameId", gameId)
                put("taskId", taskId)
                put("phase", phase.name)
                if (text != null) put("text", text)
                if (drawing != null) put("drawing", format.encodeToJsonElement(com.airdoodle.domain.Drawing.serializer(), drawing))
            }
        )
    }

    fun parseSubmission(message: ProtocolEnvelope): IncomingSubmission {
        require(message.type == "SUBMISSION")
        val gameId = message.payload["gameId"]?.jsonPrimitive?.contentOrNull
            ?: error("Submission has no game ID.")
        val taskId = message.payload["taskId"]?.jsonPrimitive?.contentOrNull
            ?: error("Submission has no task ID.")
        val phase = message.payload["phase"]?.jsonPrimitive?.contentOrNull
            ?.let { runCatching { Phase.valueOf(it) }.getOrNull() }
            ?: error("Submission has an invalid phase.")
        val text = message.payload["text"]?.jsonPrimitive?.contentOrNull
        val drawing = message.payload["drawing"]?.let {
            format.decodeFromJsonElement(com.airdoodle.domain.Drawing.serializer(), it)
        }
        require((text != null) xor (drawing != null)) { "Submission content is invalid." }
        return IncomingSubmission(gameId, taskId, phase, text, drawing)
    }

    fun submissionAck(
        sessionId: String,
        hostId: String,
        gameId: String,
        taskId: String,
        accepted: Boolean,
        duplicate: Boolean = false,
        reason: String? = null
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "SUBMISSION_ACK",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", gameId)
            put("taskId", taskId)
            put("accepted", accepted)
            put("duplicate", duplicate)
            if (reason != null) put("reason", reason.take(120))
        }
    )

    fun phaseProgress(
        sessionId: String,
        hostId: String,
        gameId: String,
        phase: Phase,
        submitted: Int,
        total: Int
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "PHASE_PROGRESS",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", gameId)
            put("phase", phase.name)
            put("submitted", submitted)
            put("total", total)
        }
    )

    fun phaseStarted(
        sessionId: String,
        hostId: String,
        gameId: String,
        phase: Phase,
        timerDurationSeconds: Int
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "PHASE_STARTED",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", gameId)
            put("phase", phase.name)
            put("timerDurationSeconds", timerDurationSeconds)
        }
    )

    fun phaseTimeUp(
        sessionId: String,
        hostId: String,
        gameId: String,
        phase: Phase
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "PHASE_TIME_UP",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", gameId)
            put("phase", phase.name)
        }
    )

    fun phaseCompleted(
        sessionId: String,
        hostId: String,
        gameId: String,
        nextPhase: Phase
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "PHASE_COMPLETED",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", gameId)
            put("phase", nextPhase.name)
        }
    )

    fun gameCompleted(
        sessionId: String,
        hostId: String,
        state: MultiplayerGameState
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "GAME_COMPLETED",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", state.gameId)
            put("chainCount", state.chains.size)
            put("entriesPerChain", state.chains.firstOrNull()?.entries?.size ?: 0)
        }
    )

    fun revealEntry(
        sessionId: String,
        hostId: String,
        gameId: String,
        chainIndex: Int,
        entryIndex: Int,
        entry: ChainEntry
    ): ProtocolEnvelope = ProtocolEnvelope(
        type = "REVEAL_DATA",
        sessionId = sessionId,
        senderId = hostId,
        payload = buildJsonObject {
            put("gameId", gameId)
            put("chainIndex", chainIndex)
            put("entryIndex", entryIndex)
            put("entry", format.encodeToJsonElement(ChainEntry.serializer(), entry))
        }
    )

    fun gameCancelled(sessionId: String, hostId: String, gameId: String, reason: String): ProtocolEnvelope =
        ProtocolEnvelope(
            type = "GAME_CANCELLED",
            sessionId = sessionId,
            senderId = hostId,
            payload = buildJsonObject {
                put("gameId", gameId)
                put("reason", reason.take(120))
            }
        )

    fun parseGameStart(message: ProtocolEnvelope): GameStartDetails {
        require(message.type == "GAME_START")
        return GameStartDetails(
            gameId = message.payload["gameId"]?.jsonPrimitive?.contentOrNull ?: error("Game ID missing."),
            phase = parsePhase(message.payload["phase"]?.jsonPrimitive?.contentOrNull),
            roundMultiplier = message.payload["roundMultiplier"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: error("Round multiplier missing."),
            playerCount = message.payload["playerCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: error("Player count missing."),
            players = message.payload["players"]?.jsonArray?.map {
                format.decodeFromJsonElement(Player.serializer(), it)
            } ?: error("Player list missing.")
        )
    }

    fun parseTasks(message: ProtocolEnvelope): Pair<String, List<GameTask>> {
        require(message.type == "TASK_ASSIGNMENT")
        val gameId = message.payload["gameId"]?.jsonPrimitive?.contentOrNull ?: error("Game ID missing.")
        val tasks = message.payload["tasks"]?.jsonArray?.map {
            format.decodeFromJsonElement(GameTask.serializer(), it)
        } ?: error("Task list missing.")
        return gameId to tasks
    }

    fun parseProgress(message: ProtocolEnvelope): Triple<Phase, Int, Int> {
        require(message.type == "PHASE_PROGRESS")
        return Triple(
            parsePhase(message.payload["phase"]?.jsonPrimitive?.contentOrNull),
            message.payload["submitted"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: error("Progress count missing."),
            message.payload["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: error("Progress total missing.")
        )
    }

    fun parsePhaseStarted(message: ProtocolEnvelope): PhaseStartDetails {
        require(message.type == "PHASE_STARTED")
        val duration = message.payload["timerDurationSeconds"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: error("Timer duration missing.")
        require(duration in setOf(0, 30, 60, 90, 120)) { "Timer duration is invalid." }
        return PhaseStartDetails(parsePhase(message.payload["phase"]?.jsonPrimitive?.contentOrNull), duration)
    }

    fun parsePhaseTimeUp(message: ProtocolEnvelope): Pair<String, Phase> {
        require(message.type == "PHASE_TIME_UP")
        return (message.payload["gameId"]?.jsonPrimitive?.contentOrNull ?: error("Game ID missing.")) to
            parsePhase(message.payload["phase"]?.jsonPrimitive?.contentOrNull)
    }

    fun parseAcknowledgement(message: ProtocolEnvelope): SubmissionAcknowledgement {
        require(message.type == "SUBMISSION_ACK")
        val accepted = message.payload["accepted"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            ?: error("Acknowledgement status missing.")
        return SubmissionAcknowledgement(
            gameId = message.payload["gameId"]?.jsonPrimitive?.contentOrNull ?: error("Game ID missing."),
            taskId = message.payload["taskId"]?.jsonPrimitive?.contentOrNull ?: error("Task ID missing."),
            accepted = accepted,
            duplicate = message.payload["duplicate"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false,
            reason = message.payload["reason"]?.jsonPrimitive?.contentOrNull
        )
    }

    fun parseGameCompleted(message: ProtocolEnvelope): Pair<String, Pair<Int, Int>> {
        require(message.type == "GAME_COMPLETED")
        return (message.payload["gameId"]?.jsonPrimitive?.contentOrNull ?: error("Game ID missing.")) to
            ((message.payload["chainCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: error("Chain count missing.")) to
                (message.payload["entriesPerChain"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: error("Entry count missing.")))
    }

    fun parseRevealEntry(message: ProtocolEnvelope): Triple<Int, Int, ChainEntry> {
        require(message.type == "REVEAL_DATA")
        val chainIndex = message.payload["chainIndex"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: error("Reveal chain index missing.")
        val entryIndex = message.payload["entryIndex"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            ?: error("Reveal entry index missing.")
        val entry = message.payload["entry"] ?: error("Reveal entry missing.")
        return Triple(chainIndex, entryIndex, format.decodeFromJsonElement(ChainEntry.serializer(), entry))
    }

    fun parseCancelled(message: ProtocolEnvelope): Pair<String, String> {
        require(message.type == "GAME_CANCELLED")
        return (message.payload["gameId"]?.jsonPrimitive?.contentOrNull ?: error("Game ID missing.")) to
            (message.payload["reason"]?.jsonPrimitive?.contentOrNull ?: "The host cancelled this game.")
    }

    private fun parsePhase(value: String?): Phase =
        value?.let { runCatching { Phase.valueOf(it) }.getOrNull() } ?: error("Invalid game phase.")
}

data class SubmissionAcknowledgement(
    val gameId: String,
    val taskId: String,
    val accepted: Boolean,
    val duplicate: Boolean,
    val reason: String?
)

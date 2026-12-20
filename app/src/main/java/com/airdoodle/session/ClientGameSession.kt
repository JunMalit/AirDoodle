package com.airdoodle.session

import com.airdoodle.domain.ChainEntry
import com.airdoodle.domain.Drawing
import com.airdoodle.domain.DrawingValidator
import com.airdoodle.domain.GameTask
import com.airdoodle.domain.Phase
import com.airdoodle.domain.Player
import com.airdoodle.domain.StoryChain
import com.airdoodle.transport.protocol.MultiplayerGameMessages
import com.airdoodle.transport.protocol.ProtocolEnvelope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class ClientGameUiState(
    val gameId: String? = null,
    val players: List<Player> = emptyList(),
    val phase: Phase = Phase.PROMPT,
    val tasks: List<GameTask> = emptyList(),
    val pendingTaskId: String? = null,
    val submitted: Int = 0,
    val total: Int = 0,
    val roundMultiplier: Int = 1,
    val isComplete: Boolean = false,
    val isCancelled: Boolean = false,
    val expectedChainCount: Int = 0,
    val entriesPerChain: Int = 0,
    val revealChains: List<StoryChain>? = null,
    val deadlineEpochMillis: Long? = null,
    val timesUp: Boolean = false,
    val error: String? = null
)

/** Applies only host-authored game messages and sends the client's assigned submissions. */
class ClientGameSession(
    private val room: ClientRoomSession,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(ClientGameUiState())
    val state: StateFlow<ClientGameUiState> = _state.asStateFlow()
    private val revealEntries = mutableMapOf<Int, MutableMap<Int, ChainEntry>>()
    private var messageJob: Job = scope.launch { collectMessages() }

    private suspend fun collectMessages() {
        try {
            room.messages.collect { message ->
                try {
                    when (message.type) {
                        "GAME_START" -> applyGameStart(message)
                        "TASK_ASSIGNMENT" -> applyTaskAssignment(message)
                        "SUBMISSION_ACK" -> applyAcknowledgement(message)
                        "PHASE_PROGRESS" -> applyProgress(message)
                        "PHASE_STARTED" -> applyPhaseStarted(message)
                        "PHASE_TIME_UP" -> applyPhaseTimeUp(message)
                        "PHASE_COMPLETED" -> applyPhaseCompleted(message)
                        "GAME_COMPLETED" -> applyGameCompleted(message)
                        "REVEAL_DATA" -> applyRevealEntry(message)
                        "GAME_CANCELLED" -> applyGameCancelled(message)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _state.value = _state.value.copy(error = error.message ?: "Invalid game message from host.")
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _state.value = _state.value.copy(error = error.message ?: "Invalid game message from host.")
        }
    }

    private fun applyGameStart(message: ProtocolEnvelope) {
        val details = MultiplayerGameMessages.parseGameStart(message)
        require(details.players.size == details.playerCount)
        require(details.players.any { it.id == room.playerId }) { "Host omitted this player from the game." }
        _state.value = ClientGameUiState(
            gameId = details.gameId,
            players = details.players,
            phase = details.phase,
            roundMultiplier = details.roundMultiplier
        )
    }

    private fun applyTaskAssignment(message: ProtocolEnvelope) {
        val current = _state.value
        require(current.gameId != null) { "Task arrived before GAME_START." }
        val (gameId, tasks) = MultiplayerGameMessages.parseTasks(message)
        require(gameId == current.gameId) { "Task belongs to another game." }
        require(tasks.isNotEmpty() && tasks.all { it.playerId == room.playerId }) {
            "Host sent a task assigned to another player."
        }
        require(tasks.map { it.id }.toSet().size == tasks.size) { "Host sent duplicate task IDs." }
        val phase = tasks.first().phase
        require(tasks.all { it.phase == phase }) { "Host mixed task phases in one assignment." }
        val existing = if (current.phase == phase) current.tasks else emptyList()
        require((existing + tasks).map { it.id }.toSet().size == existing.size + tasks.size) {
            "Host assigned the same task more than once."
        }
        _state.value = current.copy(phase = phase, tasks = existing + tasks, pendingTaskId = null, error = null)
    }

    private fun applyAcknowledgement(message: ProtocolEnvelope) {
        val current = _state.value
        val acknowledgement = MultiplayerGameMessages.parseAcknowledgement(message)
        if (acknowledgement.gameId != current.gameId) return
        val pending = current.pendingTaskId
        if (pending != acknowledgement.taskId) return
        _state.value = if (acknowledgement.accepted) {
            current.copy(
                tasks = current.tasks.filterNot { it.id == acknowledgement.taskId },
                pendingTaskId = null,
                error = null
            )
        } else {
            current.copy(
                pendingTaskId = null,
                error = acknowledgement.reason ?: "The host rejected this submission."
            )
        }
    }

    private fun applyProgress(message: ProtocolEnvelope) {
        val current = _state.value
        if (message.payload["gameId"]?.toString()?.trim('"') != current.gameId) return
        val (phase, submitted, total) = MultiplayerGameMessages.parseProgress(message)
        require(submitted in 0..total && total >= 0)
        _state.value = current.copy(phase = phase, submitted = submitted, total = total)
    }

    private fun applyPhaseStarted(message: ProtocolEnvelope) {
        val current = _state.value
        if (message.payload["gameId"]?.toString()?.trim('"') != current.gameId) return
        val details = MultiplayerGameMessages.parsePhaseStarted(message)
        require(details.phase == current.phase) { "Host started a different phase." }
        _state.value = current.copy(
            deadlineEpochMillis = if (details.timerDurationSeconds == 0) null
            else System.currentTimeMillis() + details.timerDurationSeconds * 1_000L,
            timesUp = false
        )
    }

    private fun applyPhaseTimeUp(message: ProtocolEnvelope) {
        val current = _state.value
        val (gameId, phase) = MultiplayerGameMessages.parsePhaseTimeUp(message)
        if (gameId != current.gameId) return
        require(phase == current.phase) { "Host timed out a different phase." }
        _state.value = current.copy(timesUp = true)
    }

    private fun applyPhaseCompleted(message: ProtocolEnvelope) {
        val current = _state.value
        if (message.payload["gameId"]?.toString()?.trim('"') != current.gameId) return
        val phase = message.payload["phase"]?.toString()?.trim('"')
            ?.let { runCatching { Phase.valueOf(it) }.getOrNull() }
            ?: error("Host sent an invalid next phase.")
        _state.value = current.copy(
            phase = phase,
            tasks = emptyList(),
            pendingTaskId = null,
            submitted = 0,
            total = 0,
            deadlineEpochMillis = null,
            timesUp = false
        )
    }

    private fun applyGameCompleted(message: ProtocolEnvelope) {
        val current = _state.value
        val (gameId, dimensions) = MultiplayerGameMessages.parseGameCompleted(message)
        if (gameId != current.gameId) return
        require(dimensions.first in 1..12 && dimensions.second > 0) { "Reveal dimensions are invalid." }
        revealEntries.clear()
        _state.value = current.copy(
            phase = Phase.REVEAL,
            tasks = emptyList(),
            pendingTaskId = null,
            isComplete = true,
            expectedChainCount = dimensions.first,
            entriesPerChain = dimensions.second,
            revealChains = null
        )
    }

    private fun applyRevealEntry(message: ProtocolEnvelope) {
        val current = _state.value
        if (!current.isComplete || message.payload["gameId"]?.toString()?.trim('"') != current.gameId) return
        val (chainIndex, entryIndex, entry) = MultiplayerGameMessages.parseRevealEntry(message)
        require(chainIndex in 0 until current.expectedChainCount)
        require(entryIndex in 0 until current.entriesPerChain)
        val entries = revealEntries.getOrPut(chainIndex) { mutableMapOf() }
        val prior = entries.putIfAbsent(entryIndex, entry)
        require(prior == null || prior == entry) { "Host sent conflicting reveal entries." }
        if (revealEntries.size == current.expectedChainCount &&
            revealEntries.values.all { it.size == current.entriesPerChain }
        ) {
            val chains = (0 until current.expectedChainCount).map { index ->
                StoryChain(
                    id = "chain-${index + 1}",
                    entries = (0 until current.entriesPerChain).map { entryPosition ->
                        revealEntries.getValue(index).getValue(entryPosition)
                    }
                )
            }
            _state.value = _state.value.copy(revealChains = chains)
        }
    }

    private fun applyGameCancelled(message: ProtocolEnvelope) {
        val current = _state.value
        val (gameId, reason) = MultiplayerGameMessages.parseCancelled(message)
        if (gameId != current.gameId) return
        _state.value = current.copy(isCancelled = true, tasks = emptyList(), pendingTaskId = null, error = reason)
    }

    fun submit(task: GameTask, text: String? = null, drawing: Drawing? = null) {
        val current = _state.value
        if (current.gameId == null || current.pendingTaskId != null || current.tasks.none { it.id == task.id }) return
        val contentValid = when (task.phase) {
            Phase.PROMPT, Phase.CAPTION -> !text.isNullOrBlank() && text.length <= 500 && drawing == null
            Phase.DRAW -> drawing != null && DrawingValidator.isValid(drawing) && text == null
            Phase.REVEAL -> false
        }
        if (!contentValid) {
            _state.value = current.copy(error = "Submission content is invalid or exceeds drawing limits.")
            return
        }
        _state.value = current.copy(pendingTaskId = task.id, error = null)
        scope.launch {
            try {
                room.sendSubmission(
                    MultiplayerGameMessages.submission(
                        room.sessionId,
                        room.playerId,
                        current.gameId,
                        task.id,
                        task.phase,
                        text,
                        drawing
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val latest = _state.value
                if (latest.pendingTaskId == task.id) {
                    _state.value = latest.copy(
                        pendingTaskId = null,
                        error = error.message ?: "Could not send this submission."
                    )
                }
            }
        }
    }

    fun close() {
        messageJob.cancel()
        revealEntries.clear()
    }
}

package com.airdoodle.session

import com.airdoodle.domain.Drawing
import com.airdoodle.domain.GameTask
import com.airdoodle.domain.MultiplayerGameEngine
import com.airdoodle.domain.MultiplayerGameState
import com.airdoodle.domain.Phase
import com.airdoodle.domain.Player
import com.airdoodle.transport.protocol.MultiplayerGameMessages
import com.airdoodle.transport.protocol.ProtocolEnvelope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable

data class HostGameUiState(
    val game: MultiplayerGameState,
    val hostPlayerId: String,
    val submitted: Int,
    val total: Int,
    val error: String? = null,
    val deadlineEpochMillis: Long? = null,
    val timesUp: Boolean = false
) {
    val localTasks: List<GameTask>
        get() = game.tasks.filter { it.playerId == hostPlayerId && it.id !in game.completedTaskIds }
}

private data class SubmissionOutcome(
    val accepted: Boolean,
    val duplicate: Boolean,
    val reason: String?,
    val previousPhase: Phase?,
    val previousSubmitted: Int,
    val previousTotal: Int,
    val phaseChanged: Boolean,
    val game: MultiplayerGameState?
)

/** Host-authoritative multiplayer game coordinator. */
class HostGameSession(
    private val room: HostRoomSession,
    roundMultiplier: Int,
    private val timerDurationSeconds: Int,
    parentScope: CoroutineScope
) : Closeable {
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val mutex = Mutex()
    private val submissionMutex = Mutex()
    private val _state = MutableStateFlow<HostGameUiState?>(null)
    val state: StateFlow<HostGameUiState?> = _state.asStateFlow()
    private val engine: MultiplayerGameEngine
    private val initialGame: MultiplayerGameState
    private val gameId: String
    private val hostPlayer: Player
    private val peerJob: Job
    private val membershipJob: Job
    private var phaseTimerJob: Job? = null

    init {
        val snapshot = room.snapshot.value
        require(snapshot.players.size >= 2) { "At least two connected players are required to start." }
        require(timerDurationSeconds in setOf(0, 30, 60, 90, 120)) { "Timer duration is invalid." }
        val players = snapshot.players.map { Player(it.id, it.displayName) }
        hostPlayer = players.first { player ->
            snapshot.players.first { it.id == player.id }.isHost
        }
        engine = MultiplayerGameEngine(players, roundMultiplier)
        initialGame = engine.createGame()
        gameId = initialGame.gameId
        peerJob = scope.launch {
            room.messages.collect { inbound -> handlePeerMessage(inbound) }
        }
        membershipJob = scope.launch {
            room.snapshot.collect { updated ->
                val current = _state.value ?: return@collect
                val activeIds = updated.players.map { it.id }.toSet()
                if (current.game.players.any { it.id !in activeIds }) {
                    cancelGameSerialized("A player disconnected. The host cancelled this game.")
                }
            }
        }
    }

    suspend fun start() {
        submissionMutex.withLock {
            check(_state.value == null) { "Game has already started." }
            val connectedIds = room.snapshot.value.players.map { it.id }.toSet()
            require(initialGame.players.all { it.id in connectedIds }) { "A player disconnected before the game started." }
            room.stopAccepting()
            val game = initialGame
            _state.value = HostGameUiState(
                game = game,
                hostPlayerId = hostPlayer.id,
                submitted = 0,
                total = game.tasks.size
            )
            try {
                room.broadcast(MultiplayerGameMessages.gameStart(room.snapshot.value.sessionId, hostPlayer.id, game))
                sendAssignments(game)
                room.broadcast(progressMessage(game))
                startPhaseTimer(game)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                cancelGame(error.message ?: "Could not start the multiplayer game.")
            }
        }
    }

    suspend fun submitLocal(taskId: String, text: String? = null, drawing: Drawing? = null) {
        submissionMutex.withLock {
            val outcome = acceptSubmission(hostPlayer.id, gameId, taskId, null, text, drawing)
            if (outcome.accepted && !outcome.duplicate) publishTransition(outcome)
            else _state.value = _state.value?.copy(error = outcome.reason)
        }
    }

    private suspend fun handlePeerMessage(inbound: HostPeerMessage) {
        submissionMutex.withLock {
            handlePeerSubmission(inbound)
        }
    }

    private suspend fun handlePeerSubmission(inbound: HostPeerMessage) {
        val message = inbound.envelope
        val taskId = message.payload["taskId"]?.toString()?.trim('"') ?: ""
        val submittedGameId = message.payload["gameId"]?.toString()?.trim('"') ?: ""
        val outcome = try {
            val submission = MultiplayerGameMessages.parseSubmission(message)
            acceptSubmission(
                inbound.playerId,
                submission.gameId,
                submission.taskId,
                submission.phase,
                submission.text,
                submission.drawing
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SubmissionOutcome(false, false, error.message ?: "Submission is invalid.", null, 0, 0, false, _state.value?.game)
        }

        val gameForAck = outcome.game?.gameId ?: submittedGameId
        try {
            room.sendTo(
                inbound.playerId,
                MultiplayerGameMessages.submissionAck(
                    room.snapshot.value.sessionId,
                    hostPlayer.id,
                    submittedGameId.ifBlank { gameForAck },
                    taskId,
                    accepted = outcome.accepted,
                    duplicate = outcome.duplicate,
                    reason = outcome.reason
                )
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            cancelGame("A player disconnected. The host cancelled this game.")
            return
        }
        if (outcome.game == null) return
        if (outcome.accepted && !outcome.duplicate) publishTransition(outcome)
    }

    private suspend fun acceptSubmission(
        playerId: String,
        submittedGameId: String,
        taskId: String,
        submittedPhase: Phase?,
        text: String?,
        drawing: Drawing?
    ): SubmissionOutcome = mutex.withLock {
        val current = _state.value
            ?: return@withLock SubmissionOutcome(false, false, "The game has not started.", null, 0, 0, false, null)
        val game = current.game
        if (game.isCancelled || game.isComplete) {
            return@withLock SubmissionOutcome(false, false, "The game is no longer accepting submissions.", null, 0, 0, false, game)
        }
        if (submittedGameId != game.gameId) {
            return@withLock SubmissionOutcome(false, false, "Submission belongs to another game.", null, 0, 0, false, game)
        }
        val assignedTask = game.tasks.firstOrNull { it.id == taskId }
            ?: if (taskId in game.completedTaskIds) {
                if (taskId in game.skippedTaskIds) {
                    return@withLock SubmissionOutcome(false, false, "Task expired when time ran out.", null, 0, 0, false, game)
                }
                val owner = game.taskOwners[taskId]
                if (owner == playerId) {
                    return@withLock SubmissionOutcome(true, true, null, null, 0, 0, false, game)
                }
                return@withLock SubmissionOutcome(false, false, "Task is assigned to another player.", null, 0, 0, false, game)
            } else {
                return@withLock SubmissionOutcome(false, false, "Task is not part of the current phase.", null, 0, 0, false, game)
            }
        if (assignedTask.playerId != playerId) {
            return@withLock SubmissionOutcome(false, false, "Task is assigned to another player.", null, 0, 0, false, game)
        }
        if (submittedPhase != null && submittedPhase != assignedTask.phase) {
            return@withLock SubmissionOutcome(false, false, "Submission phase does not match the assignment.", null, 0, 0, false, game)
        }
        val previousPhase = game.phase
        val previousSubmitted = game.tasks.count { it.id in game.completedTaskIds }
        val previousTotal = game.tasks.size
        try {
            val result = engine.submit(game, taskId, playerId, text, drawing)
            val updated = result.state
            _state.value = HostGameUiState(
                game = updated,
                hostPlayerId = hostPlayer.id,
                submitted = if (updated.phase == previousPhase) {
                    updated.tasks.count { it.id in updated.completedTaskIds }
                } else {
                    updated.tasks.size
                },
                total = updated.tasks.size,
                error = null,
                deadlineEpochMillis = if (updated.phase == previousPhase) current.deadlineEpochMillis else null,
                timesUp = if (updated.phase == previousPhase) current.timesUp else false
            )
            SubmissionOutcome(
                accepted = true,
                duplicate = result.duplicate,
                reason = null,
                previousPhase = previousPhase,
                previousSubmitted = previousSubmitted + 1,
                previousTotal = previousTotal,
                phaseChanged = updated.phase != previousPhase,
                game = updated
            )
        } catch (error: IllegalArgumentException) {
            SubmissionOutcome(false, false, error.message ?: "Submission is invalid.", null, 0, 0, false, game)
        }
    }

    private suspend fun publishTransition(outcome: SubmissionOutcome) {
        val game = outcome.game ?: return
        try {
            if (outcome.phaseChanged) {
                val nextPhase = game.phase
                room.broadcast(
                    MultiplayerGameMessages.phaseProgress(
                        room.snapshot.value.sessionId,
                        hostPlayer.id,
                        game.gameId,
                        outcome.previousPhase ?: nextPhase,
                        outcome.previousSubmitted,
                        outcome.previousTotal
                    )
                )
                room.broadcast(
                    MultiplayerGameMessages.phaseCompleted(
                        room.snapshot.value.sessionId,
                        hostPlayer.id,
                        game.gameId,
                        nextPhase
                    )
                )
                if (game.isComplete) {
                    room.broadcast(MultiplayerGameMessages.gameCompleted(room.snapshot.value.sessionId, hostPlayer.id, game))
                    game.chains.forEachIndexed { chainIndex, chain ->
                        chain.entries.forEachIndexed { entryIndex, entry ->
                            room.broadcast(
                                MultiplayerGameMessages.revealEntry(
                                    room.snapshot.value.sessionId,
                                    hostPlayer.id,
                                    game.gameId,
                                    chainIndex,
                                    entryIndex,
                                    entry
                                )
                            )
                        }
                    }
                } else {
                    sendAssignments(game)
                    room.broadcast(progressMessage(game))
                    startPhaseTimer(game)
                }
            } else {
                room.broadcast(progressMessage(game))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            cancelGame(error.message ?: "Could not synchronize game state.")
        }
    }

    private suspend fun sendAssignments(game: MultiplayerGameState) {
        val sessionId = room.snapshot.value.sessionId
        game.players.filter { it.id != hostPlayer.id }.forEach { player ->
            val tasks = game.tasks.filter { it.playerId == player.id }
            tasks.forEach { task ->
                room.sendTo(
                    player.id,
                    MultiplayerGameMessages.taskAssignment(sessionId, hostPlayer.id, game.gameId, game.phase, listOf(task))
                )
            }
        }
    }

    private fun progressMessage(game: MultiplayerGameState) =
        MultiplayerGameMessages.phaseProgress(
            room.snapshot.value.sessionId,
            hostPlayer.id,
            game.gameId,
            game.phase,
            game.tasks.count { it.id in game.completedTaskIds },
            game.tasks.size
        )

    private suspend fun startPhaseTimer(game: MultiplayerGameState) {
        phaseTimerJob?.cancel()
        val deadline = if (timerDurationSeconds == 0) null
        else System.currentTimeMillis() + timerDurationSeconds * 1_000L
        _state.value = _state.value?.copy(deadlineEpochMillis = deadline, timesUp = false)
        room.broadcast(
            MultiplayerGameMessages.phaseStarted(
                room.snapshot.value.sessionId,
                hostPlayer.id,
                game.gameId,
                game.phase,
                timerDurationSeconds
            )
        )
        if (deadline != null) {
            phaseTimerJob = scope.launch {
                delay(timerDurationSeconds * 1_000L)
                val timedOutPhase = submissionMutex.withLock {
                    val current = _state.value ?: return@withLock null
                    if (current.game.phase != game.phase || current.deadlineEpochMillis != deadline ||
                        current.game.isComplete || current.game.isCancelled
                    ) {
                        null
                    } else {
                        _state.value = current.copy(timesUp = true)
                        game.phase
                    }
                } ?: return@launch

                try {
                    room.broadcast(
                        MultiplayerGameMessages.phaseTimeUp(
                            room.snapshot.value.sessionId,
                            hostPlayer.id,
                            game.gameId,
                            timedOutPhase
                        )
                    )
                    delay(TIMEOUT_SUBMISSION_GRACE_MILLIS)
                    submissionMutex.withLock {
                        val current = _state.value ?: return@withLock
                        if (current.game.phase != timedOutPhase || current.deadlineEpochMillis != deadline ||
                            current.game.isComplete || current.game.isCancelled
                        ) return@withLock

                        val previousSubmitted = current.game.tasks.count { it.id in current.game.completedTaskIds }
                        val previousTotal = current.game.tasks.size
                        val updated = engine.expirePhase(current.game)
                        _state.value = HostGameUiState(
                            game = updated,
                            hostPlayerId = hostPlayer.id,
                            submitted = updated.tasks.count { it.id in updated.completedTaskIds },
                            total = updated.tasks.size,
                            deadlineEpochMillis = null,
                            timesUp = true
                        )
                        phaseTimerJob = null
                        publishTransition(
                            SubmissionOutcome(
                                accepted = true,
                                duplicate = false,
                                reason = null,
                                previousPhase = timedOutPhase,
                                previousSubmitted = previousSubmitted,
                                previousTotal = previousTotal,
                                phaseChanged = true,
                                game = updated
                            )
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    cancelGame(error.message ?: "Could not advance the timed-out round.")
                }
            }
        }
    }

    private suspend fun cancelGame(reason: String) {
        val current = mutex.withLock {
            val value = _state.value ?: return
            if (value.game.isComplete || value.game.isCancelled) return
            val cancelled = value.game.copy(isCancelled = true, revision = value.game.revision + 1)
            _state.value = value.copy(game = cancelled, error = reason)
            cancelled
        }
        try {
            room.broadcast(
                MultiplayerGameMessages.gameCancelled(
                    room.snapshot.value.sessionId,
                    hostPlayer.id,
                    current.gameId,
                    reason
                )
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The room may already be closed; the local host state still records cancellation.
        }
    }

    private suspend fun cancelGameSerialized(reason: String) {
        submissionMutex.withLock { cancelGame(reason) }
    }

    override fun close() {
        phaseTimerJob?.cancel()
        peerJob.cancel()
        membershipJob.cancel()
        scope.cancel()
    }

    private companion object {
        const val TIMEOUT_SUBMISSION_GRACE_MILLIS = 3_000L
    }
}

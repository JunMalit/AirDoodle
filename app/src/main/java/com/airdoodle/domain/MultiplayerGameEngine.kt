package com.airdoodle.domain

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class GameTask(
    val id: String,
    val chainId: String,
    val playerId: String,
    val phase: Phase,
    val source: ChainEntry? = null
)

@Serializable
data class MultiplayerGameState(
    val gameId: String,
    val players: List<Player>,
    val chains: List<StoryChain>,
    val phase: Phase,
    val tasks: List<GameTask>,
    val completedTaskIds: Set<String> = emptySet(),
    val skippedTaskIds: Set<String> = emptySet(),
    val taskOwners: Map<String, String> = emptyMap(),
    val roundMultiplier: Int = 1,
    val revision: Long = 0,
    val isComplete: Boolean = false,
    val isCancelled: Boolean = false
)

data class GameSubmissionResult(
    val state: MultiplayerGameState,
    val duplicate: Boolean
)

/** Host-authoritative, simultaneous-per-phase game progression. */
class MultiplayerGameEngine(
    private val players: List<Player>,
    private val roundMultiplier: Int = 1,
    private val gameId: String = UUID.randomUUID().toString()
) {
    init {
        require(players.size >= 2) { "A multiplayer game needs at least two players." }
        require(players.map { it.id }.toSet().size == players.size) { "Player IDs must be unique." }
        require(players.all { it.id.isNotBlank() && it.name.isNotBlank() }) { "Player identities cannot be blank." }
        require(roundMultiplier in 1..2) { "Round multiplier must be 100% or 200%." }
        require(gameId.isNotBlank())
    }

    fun createGame(): MultiplayerGameState {
        val chains = List(players.size * roundMultiplier) { index ->
            StoryChain(id = "chain-${index + 1}", entries = emptyList())
        }
        val initial = MultiplayerGameState(
            gameId = gameId,
            players = players,
            chains = chains,
            phase = Phase.PROMPT,
            tasks = emptyList(),
            roundMultiplier = roundMultiplier
        )
        val tasks = createTasks(initial, Phase.PROMPT)
        return initial.copy(tasks = tasks, taskOwners = tasks.associate { it.id to it.playerId })
    }

    fun submit(
        state: MultiplayerGameState,
        taskId: String,
        playerId: String,
        text: String? = null,
        drawing: Drawing? = null
    ): GameSubmissionResult {
        require(!state.isComplete && !state.isCancelled) { "Game is no longer accepting submissions." }
        require(state.taskOwners[taskId] == playerId) { "Task is assigned to another player." }
        require(taskId !in state.skippedTaskIds) { "Task expired when time ran out." }
        if (taskId in state.completedTaskIds) return GameSubmissionResult(state, duplicate = true)
        val task = state.tasks.firstOrNull { it.id == taskId }
            ?: throw IllegalArgumentException("Task is not part of the current phase.")
        require(task.phase == state.phase) { "Task phase does not match the game phase." }

        val entry = when (task.phase) {
            Phase.PROMPT, Phase.CAPTION -> {
                require(!text.isNullOrBlank() && text.length <= 500) { "Text must contain 1–500 characters." }
                ChainEntry(task.phase, playerId, text = text.trim())
            }
            Phase.DRAW -> {
                require(drawing != null && DrawingValidator.isValid(drawing)) { "Invalid drawing." }
                ChainEntry(task.phase, playerId, drawing = drawing)
            }
            Phase.REVEAL -> throw IllegalArgumentException("Reveal does not accept submissions.")
        }

        val chainIndex = state.chains.indexOfFirst { it.id == task.chainId }
        require(chainIndex >= 0) { "Task references an unknown chain." }
        val updatedChains = state.chains.toMutableList()
        val chain = updatedChains[chainIndex]
        updatedChains[chainIndex] = chain.copy(entries = chain.entries + entry)
        val completed = state.completedTaskIds + task.id
        val updatedState = state.copy(
            chains = updatedChains,
            completedTaskIds = completed,
            revision = state.revision + 1
        )
        val phaseComplete = state.tasks.all { it.id in completed }
        if (!phaseComplete) return GameSubmissionResult(updatedState, duplicate = false)
        return GameSubmissionResult(advancePhase(updatedState), duplicate = false)
    }

    fun expirePhase(state: MultiplayerGameState): MultiplayerGameState {
        require(!state.isComplete && !state.isCancelled) { "Game is no longer active." }
        require(state.phase != Phase.REVEAL) { "Reveal cannot expire." }
        val missingTasks = state.tasks.filterNot { it.id in state.completedTaskIds }
        if (missingTasks.isEmpty()) return state

        val updatedChains = state.chains.toMutableList()
        missingTasks.forEach { task ->
            val chainIndex = updatedChains.indexOfFirst { it.id == task.chainId }
            require(chainIndex >= 0) { "Task references an unknown chain." }
            val chain = updatedChains[chainIndex]
            updatedChains[chainIndex] = chain.copy(
                entries = chain.entries + ChainEntry(task.phase, task.playerId, skipped = true)
            )
        }
        val updatedState = state.copy(
            chains = updatedChains,
            completedTaskIds = state.completedTaskIds + missingTasks.map { it.id },
            skippedTaskIds = state.skippedTaskIds + missingTasks.map { it.id },
            revision = state.revision + missingTasks.size
        )
        return advancePhase(updatedState)
    }

    private fun advancePhase(state: MultiplayerGameState): MultiplayerGameState {
        val targetLength = 1 + (players.size - 1) * 2
        if (state.chains.all { it.entries.size >= targetLength }) {
            return state.copy(phase = Phase.REVEAL, tasks = emptyList(), isComplete = true)
        }
        val nextPhase = when (state.phase) {
            Phase.PROMPT -> Phase.DRAW
            Phase.DRAW -> Phase.CAPTION
            Phase.CAPTION -> Phase.DRAW
            Phase.REVEAL -> error("Reveal has no next phase.")
        }
        val nextTasks = createTasks(state, nextPhase)
        return state.copy(
            phase = nextPhase,
            tasks = nextTasks,
            taskOwners = state.taskOwners + nextTasks.associate { it.id to it.playerId }
        )
    }

    private fun createTasks(state: MultiplayerGameState, phase: Phase): List<GameTask> =
        state.chains.mapIndexed { chainIndex, chain ->
            val assignedPlayerIndex = if (phase == Phase.PROMPT) {
                chainIndex % players.size
            } else {
                (chainIndex + chain.entries.size) % players.size
            }
            GameTask(
                id = UUID.randomUUID().toString(),
                chainId = chain.id,
                playerId = players[assignedPlayerIndex].id,
                phase = phase,
                source = chain.entries.lastOrNull()
            )
        }
}

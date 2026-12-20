package com.airdoodle.domain

/** Pure game rules. No Android or Bluetooth dependencies. */
class GameEngine(
    private val players: List<Player>,
    private val roundMultiplier: Int = 1
) {
    init {
        require(players.size >= 2) { "A game needs at least two players." }
        require(roundMultiplier in 1..2) { "Round multiplier must be 100% or 200%." }
    }

    fun createEmptyGame(): GameState = GameState(
        players = players,
        chains = List(players.size * roundMultiplier) { index ->
            StoryChain(id = "chain-${index + 1}", entries = emptyList())
        },
        roundMultiplier = roundMultiplier
    )

    fun appendSubmission(state: GameState, chainIndex: Int, playerId: String, text: String? = null, drawing: Drawing? = null): GameState {
        require(!state.isComplete) { "Game is already complete." }
        require(chainIndex in state.chains.indices)
        require(players.any { it.id == playerId }) { "Unknown player." }
        val phase = state.currentPhase
        require(phase != Phase.REVEAL)
        if (phase == Phase.DRAW) require(drawing != null && DrawingValidator.isValid(drawing)) { "Invalid drawing." }
        else require(!text.isNullOrBlank() && text.length <= 500) { "Text must contain 1–500 characters." }

        val chain = state.chains[chainIndex]
        val updated = chain.copy(entries = chain.entries + ChainEntry(phase, playerId, text, drawing))
        val chains = state.chains.toMutableList().also { it[chainIndex] = updated }
        val lastChain = chainIndex == chains.lastIndex
        val complete = chains.all { it.entries.size >= 1 + (players.size - 1) * 2 }
        val nextPhase = if (!lastChain) phase else when (phase) {
            Phase.PROMPT -> Phase.DRAW
            Phase.DRAW -> Phase.CAPTION
            Phase.CAPTION -> if (complete) Phase.REVEAL else Phase.DRAW
            Phase.REVEAL -> Phase.REVEAL
        }
        val nextChain = if (lastChain) 0 else chainIndex + 1
        return state.copy(
            chains = chains,
            currentChainIndex = nextChain,
            currentPhase = if (complete) Phase.REVEAL else nextPhase,
            revision = state.revision + 1,
            isComplete = complete
        )
    }

    fun nextAssignee(chainIndex: Int, entryCount: Int): Player {
        val start = chainIndex % players.size
        val previous = players[(start + entryCount - 1).mod(players.size)]
        return players.firstOrNull { it.id != previous.id } ?: previous
    }
}

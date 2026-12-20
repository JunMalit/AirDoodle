package com.airdoodle.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiplayerGameEngineTest {
    private val players = listOf(
        Player("a", "A"),
        Player("b", "B"),
        Player("c", "C")
    )
    private val drawing = Drawing(
        1f,
        listOf(Stroke(0xff000000, 0.01f, listOf(Point(0.1f, 0.1f), Point(0.8f, 0.8f))))
    )

    @Test
    fun phaseDoesNotAdvanceUntilEveryAssignedPlayerSubmits() {
        val engine = MultiplayerGameEngine(players, gameId = "game")
        var state = engine.createGame()
        val initialTasks = state.tasks

        state = engine.submit(state, initialTasks.first().id, initialTasks.first().playerId, text = "Prompt A").state

        assertEquals(Phase.PROMPT, state.phase)
        assertEquals(1, state.revision)
        assertEquals(3, state.tasks.size)
    }

    @Test
    fun rejectsSubmissionsFromPlayersNotAssignedToTheTask() {
        val engine = MultiplayerGameEngine(players, gameId = "game")
        val state = engine.createGame()
        val task = state.tasks.first()
        val otherPlayer = players.first { it.id != task.playerId }

        val error = runCatching {
            engine.submit(state, task.id, otherPlayer.id, text = "Not your prompt")
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun acceptedTaskRetriesAreIdempotentAndRemainBoundToTheirOwner() {
        val engine = MultiplayerGameEngine(players, gameId = "game")
        var state = engine.createGame()
        val task = state.tasks.first()
        state = engine.submit(state, task.id, task.playerId, text = "A prompt").state

        val duplicate = engine.submit(state, task.id, task.playerId, text = "Changed prompt")

        assertTrue(duplicate.duplicate)
        assertEquals(1, duplicate.state.revision)
        assertEquals("A prompt", duplicate.state.chains.first { it.id == task.chainId }.entries.single().text)
        val wrongPlayer = players.first { it.id != task.playerId }
        assertTrue(runCatching { engine.submit(state, task.id, wrongPlayer.id, text = "Retry") }.isFailure)
    }

    @Test
    fun completeGameContainsOrderedPromptsDrawingsAndCaptions() {
        val engine = MultiplayerGameEngine(players, gameId = "game")
        var state = engine.createGame()
        while (!state.isComplete) {
            val phaseTasks = state.tasks
            phaseTasks.forEach { task ->
                state = if (task.phase == Phase.DRAW) {
                    engine.submit(state, task.id, task.playerId, drawing = drawing).state
                } else {
                    engine.submit(state, task.id, task.playerId, text = "${task.phase} item").state
                }
            }
        }

        assertEquals(Phase.REVEAL, state.phase)
        assertEquals(15, state.revision)
        assertTrue(state.chains.all { it.entries.size == 5 })
        assertTrue(state.chains.all { chain ->
            chain.entries.map { it.phase } == listOf(Phase.PROMPT, Phase.DRAW, Phase.CAPTION, Phase.DRAW, Phase.CAPTION)
        })
    }

    @Test
    fun twoHundredPercentDoublesStartingTasksAndBalancesTheirOwners() {
        val state = MultiplayerGameEngine(players, roundMultiplier = 2, gameId = "game").createGame()

        assertEquals(6, state.tasks.size)
        assertEquals(listOf("a", "b", "c", "a", "b", "c"), state.tasks.map { it.playerId })
        assertTrue(state.tasks.all { it.source == null && it.phase == Phase.PROMPT })
        assertFalse(state.isComplete)
    }

    @Test
    fun expiredPhaseSkipsMissingTasksAndKeepsChainsAlignedThroughReveal() {
        val engine = MultiplayerGameEngine(players.take(2), gameId = "timed-game")
        var state = engine.createGame()
        val firstPrompt = state.tasks.first()
        val expiredTask = state.tasks.last()
        state = engine.submit(state, firstPrompt.id, firstPrompt.playerId, text = "A prompt").state
        state = engine.expirePhase(state)

        assertEquals(Phase.DRAW, state.phase)
        assertTrue(state.chains.any { chain -> chain.entries.any { it.skipped } })
        assertTrue(state.chains.all { it.entries.size == 1 })
        assertTrue(runCatching {
            engine.submit(state, expiredTask.id, expiredTask.playerId, text = "Late prompt")
        }.isFailure)

        while (!state.isComplete) {
            state.tasks.toList().forEach { task ->
                state = if (task.phase == Phase.DRAW) {
                    engine.submit(state, task.id, task.playerId, drawing = drawing).state
                } else {
                    engine.submit(state, task.id, task.playerId, text = "Story item").state
                }
            }
        }

        assertEquals(Phase.REVEAL, state.phase)
        assertTrue(state.chains.all { it.entries.size == 3 })
        assertTrue(state.chains.any { chain -> chain.entries.any { it.skipped } })
    }
}

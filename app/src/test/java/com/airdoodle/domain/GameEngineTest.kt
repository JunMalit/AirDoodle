package com.airdoodle.domain

import org.junit.Assert.*
import org.junit.Test

class GameEngineTest {
    private val players = listOf(Player("a", "A"), Player("b", "B"), Player("c", "C"))

    @Test fun gameStartsWithOnePromptChainPerPlayer() {
        val state = GameEngine(players).createEmptyGame()
        assertEquals(3, state.chains.size)
        assertTrue(state.chains.all { it.entries.isEmpty() })
    }

    @Test fun assignmentAvoidsPreviousPlayerWhenPossible() {
        val engine = GameEngine(players)
        assertNotEquals("a", engine.nextAssignee(0, 1).id)
    }

    @Test fun drawingValidationRejectsOutOfRangePoints() {
        val drawing = Drawing(1f, listOf(Stroke(0xff000000, 0.01f, listOf(Point(1.2f, 0.5f)))))
        assertFalse(DrawingValidator.isValid(drawing))
    }

    @Test fun twoPlayerGameCompletesAfterPromptDrawAndCaptionForEachChain() {
        val engine = GameEngine(players.take(2))
        var state = engine.createEmptyGame()
        val drawing = Drawing(1f, listOf(Stroke(0xff000000, 0.01f, listOf(Point(0.1f, 0.1f), Point(0.8f, 0.8f)))))
        repeat(2) { index -> state = engine.appendSubmission(state, index, players[index].id, text = "Prompt $index") }
        repeat(2) { index -> state = engine.appendSubmission(state, index, engine.nextAssignee(index, 1).id, drawing = drawing) }
        repeat(2) { index -> state = engine.appendSubmission(state, index, engine.nextAssignee(index, 2).id, text = "Caption $index") }
        assertTrue(state.isComplete)
        assertEquals(Phase.REVEAL, state.currentPhase)
        assertTrue(state.chains.all { it.entries.size == 3 })
    }

    @Test fun acceptedSubmissionIncrementsRevision() {
        val engine = GameEngine(players)
        val state = engine.createEmptyGame()
        val updated = engine.appendSubmission(state, 0, "a", text = "A tiny dragon")
        assertEquals(1L, updated.revision)
        assertEquals(Phase.PROMPT, updated.currentPhase)
        assertEquals(1, updated.currentChainIndex)
    }
}

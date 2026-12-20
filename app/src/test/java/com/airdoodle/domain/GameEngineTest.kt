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

    @Test fun twoHundredPercentGameCreatesTwiceAsManyChainsAndKeepsStartingPlayersBalanced() {
        val state = GameEngine(players, roundMultiplier = 2).createEmptyGame()
        assertEquals(6, state.chains.size)
        assertEquals(2, state.roundMultiplier)
        assertEquals(
            listOf("a", "b", "c", "a", "b", "c"),
            state.chains.indices.map { state.players[it % state.players.size].id }
        )
    }

    @Test fun roundMultiplierOutsideSupportedOptionsIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            GameEngine(players, roundMultiplier = 3)
        }
    }

    @Test fun twoHundredPercentGameCompletesAllDoubledChains() {
        val engine = GameEngine(players, roundMultiplier = 2)
        var state = engine.createEmptyGame()
        val drawing = Drawing(1f, listOf(Stroke(0xff000000, 0.01f, listOf(Point(0.1f, 0.1f), Point(0.8f, 0.8f)))))
        while (!state.isComplete) {
            val chainIndex = state.currentChainIndex
            val chain = state.chains[chainIndex]
            val assignee = if (state.currentPhase == Phase.PROMPT) {
                state.players[chainIndex % state.players.size]
            } else {
                engine.nextAssignee(chainIndex, chain.entries.size)
            }
            state = if (state.currentPhase == Phase.DRAW) {
                engine.appendSubmission(state, chainIndex, assignee.id, drawing = drawing)
            } else {
                engine.appendSubmission(state, chainIndex, assignee.id, text = "Story item")
            }
        }
        assertTrue(state.chains.all { it.entries.size == 5 })
        assertEquals(30L, state.revision)
    }

    @Test fun assignmentAvoidsPreviousPlayerWhenPossible() {
        val engine = GameEngine(players)
        assertNotEquals("a", engine.nextAssignee(0, 1).id)
    }

    @Test fun drawingValidationRejectsOutOfRangePoints() {
        val drawing = Drawing(1f, listOf(Stroke(0xff000000, 0.01f, listOf(Point(1.2f, 0.5f)))))
        assertFalse(DrawingValidator.isValid(drawing))
    }

    @Test fun colorSamplerFindsColorAlongStrokeSegment() {
        val drawing = Drawing(
            1f,
            listOf(Stroke(0xff123456, 0.01f, listOf(Point(0.1f, 0.5f), Point(0.9f, 0.5f))))
        )
        assertEquals(0xff123456, DrawingColorSampler.sample(drawing, Point(0.5f, 0.52f)))
    }

    @Test fun colorSamplerFallsBackToCanvasBackground() {
        val drawing = Drawing(1f, emptyList(), backgroundArgb = 0xffabcdef)
        assertEquals(0xffabcdef, DrawingColorSampler.sample(drawing, Point(0.5f, 0.5f)))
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

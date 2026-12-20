package com.airdoodle.transport.protocol

import com.airdoodle.domain.Drawing
import com.airdoodle.domain.FillRegion
import com.airdoodle.domain.MultiplayerGameEngine
import com.airdoodle.domain.Phase
import com.airdoodle.domain.Player
import com.airdoodle.domain.Point
import com.airdoodle.domain.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MultiplayerGameMessagesTest {
    private val players = listOf(Player("host", "Host"), Player("guest", "Guest"))
    private val drawing = Drawing(
        1f,
        listOf(Stroke(0xff123456, 0.02f, listOf(Point(0.1f, 0.2f), Point(0.8f, 0.9f)))),
        backgroundArgb = 0xffabcdef
    )

    @Test
    fun gameStartAndPrivateTaskMessagesRoundTrip() {
        val state = MultiplayerGameEngine(players, gameId = "game").createGame()
        val start = roundTrip(MultiplayerGameMessages.gameStart("room", "host", state))
        val parsedStart = MultiplayerGameMessages.parseGameStart(start)
        assertEquals("game", parsedStart.gameId)
        assertEquals(players, parsedStart.players)

        val assignment = roundTrip(
            MultiplayerGameMessages.taskAssignment(
                "room", "host", "game", Phase.PROMPT, state.tasks.filter { it.playerId == "guest" }
            )
        )
        val (gameId, tasks) = MultiplayerGameMessages.parseTasks(assignment)
        assertEquals("game", gameId)
        assertEquals(1, tasks.size)
        assertEquals("guest", tasks.single().playerId)
        assertNull(tasks.single().source)
    }

    @Test
    fun submissionPreservesDrawingBackgroundAndStrokeData() {
        val drawingWithFill = drawing.copy(
            fills = listOf(FillRegion(1, Point(0.5f, 0.5f), 0xffffff00L))
        )
        val message = roundTrip(
            MultiplayerGameMessages.submission(
                sessionId = "room",
                playerId = "guest",
                gameId = "game",
                taskId = "task",
                phase = Phase.DRAW,
                drawing = drawingWithFill
            )
        )

        assertEquals(drawingWithFill, MultiplayerGameMessages.parseSubmission(message).drawing)
    }

    @Test
    fun phaseTimerMessagesRoundTrip() {
        val started = roundTrip(
            MultiplayerGameMessages.phaseStarted("room", "host", "game", Phase.DRAW, 60)
        )
        val details = MultiplayerGameMessages.parsePhaseStarted(started)
        assertEquals(Phase.DRAW, details.phase)
        assertEquals(60, details.timerDurationSeconds)

        val timeUp = roundTrip(
            MultiplayerGameMessages.phaseTimeUp("room", "host", "game", Phase.DRAW)
        )
        assertEquals("game" to Phase.DRAW, MultiplayerGameMessages.parsePhaseTimeUp(timeUp))
    }

    @Test
    fun revealEntriesRoundTripIndividually() {
        val entry = com.airdoodle.domain.ChainEntry(Phase.PROMPT, "guest", skipped = true)
        val message = roundTrip(
            MultiplayerGameMessages.revealEntry("room", "host", "game", 1, 2, entry)
        )

        val parsed = MultiplayerGameMessages.parseRevealEntry(message)
        assertEquals(1, parsed.first)
        assertEquals(2, parsed.second)
        assertEquals(entry, parsed.third)
    }

    private fun roundTrip(message: ProtocolEnvelope): ProtocolEnvelope =
        ProtocolJson.decode(ProtocolJson.encode(message))
}

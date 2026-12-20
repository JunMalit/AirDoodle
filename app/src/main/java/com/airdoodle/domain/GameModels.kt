package com.airdoodle.domain

import kotlinx.serialization.Serializable

@Serializable
data class Point(val x: Float, val y: Float)

@Serializable
data class Stroke(
    val colorArgb: Long,
    val width: Float,
    val points: List<Point>
)

@Serializable
data class Drawing(
    val canvasAspectRatio: Float,
    val strokes: List<Stroke>,
    val backgroundArgb: Long = -1L
)

@Serializable
enum class Phase { PROMPT, DRAW, CAPTION, REVEAL }

enum class ContentKind { TEXT, DRAWING }

@Serializable
data class ChainEntry(
    val phase: Phase,
    val playerId: String,
    val text: String? = null,
    val drawing: Drawing? = null
)

@Serializable
data class StoryChain(val id: String, val entries: List<ChainEntry>)

@Serializable
data class Player(val id: String, val name: String)

@Serializable
data class GameState(
    val players: List<Player>,
    val chains: List<StoryChain>,
    val roundMultiplier: Int = 1,
    val currentChainIndex: Int = 0,
    val currentPhase: Phase = Phase.PROMPT,
    val revision: Long = 0,
    val isComplete: Boolean = false
)

object DrawingValidator {
    const val MAX_STROKES = 400
    const val MAX_POINTS = 4_000
    fun isValid(drawing: Drawing): Boolean {
        if (!drawing.canvasAspectRatio.isFinite() || drawing.canvasAspectRatio <= 0f) return false
        if (drawing.strokes.size > MAX_STROKES) return false
        var total = 0
        return drawing.strokes.all { stroke ->
            total += stroke.points.size
            stroke.width.isFinite() && stroke.width in 0.001f..0.2f &&
                stroke.points.isNotEmpty() && stroke.points.all {
                    it.x.isFinite() && it.y.isFinite() && it.x in 0f..1f && it.y in 0f..1f
                } && total <= MAX_POINTS
        }
    }
}

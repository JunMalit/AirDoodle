package com.airdoodle.domain

import kotlinx.serialization.Serializable

@Serializable
data class Point(val x: Float, val y: Float)

/** [colorArgb] is a 32-bit ARGB value carried in a Long (see DrawingValidator.isArgb). */
@Serializable
data class Stroke(
    val colorArgb: Long,
    val width: Float,
    val points: List<Point>
)

/** Colors are 32-bit ARGB values carried in a Long; the default background is opaque white (-1). */
@Serializable
data class Drawing(
    val canvasAspectRatio: Float,
    val strokes: List<Stroke>,
    val backgroundArgb: Long = -1L,
    val fills: List<FillRegion> = emptyList()
)

@Serializable
enum class Phase { PROMPT, DRAW, CAPTION, REVEAL }

enum class ContentKind { TEXT, DRAWING }

@Serializable
data class ChainEntry(
    val phase: Phase,
    val playerId: String,
    val text: String? = null,
    val drawing: Drawing? = null,
    val skipped: Boolean = false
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
    const val MAX_FILLS = 128
    private const val MAX_UNSIGNED_ARGB = 0xFFFFFFFFL

    /**
     * A color must fit in 32 bits. Both the signed form (-1) and the unsigned form
     * (0xFFFFFFFF) are accepted. Anything wider, such as a packed Compose Color.value,
     * is rejected so a remote peer can never make the renderer throw.
     */
    fun isArgb(value: Long): Boolean = value in Int.MIN_VALUE.toLong()..MAX_UNSIGNED_ARGB

    fun isValid(drawing: Drawing): Boolean {
        if (!drawing.canvasAspectRatio.isFinite() || drawing.canvasAspectRatio <= 0f) return false
        if (!isArgb(drawing.backgroundArgb)) return false
        if (drawing.strokes.size > MAX_STROKES) return false
        if (drawing.fills.size > MAX_FILLS) return false
        if (drawing.fills.any { fill ->
                fill.afterStrokeCount !in 0..drawing.strokes.size ||
                    !isArgb(fill.colorArgb) ||
                    !fill.point.x.isFinite() || fill.point.x !in 0f..1f ||
                    !fill.point.y.isFinite() || fill.point.y !in 0f..1f
            }
        ) return false
        var total = 0
        return drawing.strokes.all { stroke ->
            total += stroke.points.size
            isArgb(stroke.colorArgb) &&
                stroke.width.isFinite() && stroke.width in 0.001f..0.2f &&
                stroke.points.isNotEmpty() && stroke.points.all {
                    it.x.isFinite() && it.y.isFinite() && it.x in 0f..1f && it.y in 0f..1f
                } && total <= MAX_POINTS
        }
    }
}

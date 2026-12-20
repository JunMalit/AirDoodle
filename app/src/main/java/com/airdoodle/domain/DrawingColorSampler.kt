package com.airdoodle.domain

object DrawingColorSampler {
    fun sample(drawing: Drawing, point: Point, maxDistance: Float = 0.06f): Long {
        require(maxDistance.isFinite() && maxDistance >= 0f)
        var nearestDistanceSquared = Float.MAX_VALUE
        var nearestColor = drawing.backgroundArgb

        drawing.strokes.forEach { stroke ->
            if (stroke.points.size == 1) {
                val only = stroke.points.single()
                val distanceSquared = squaredDistance(point.x, point.y, only.x, only.y)
                if (distanceSquared < nearestDistanceSquared) {
                    nearestDistanceSquared = distanceSquared
                    nearestColor = stroke.colorArgb
                }
            } else {
                stroke.points.zipWithNext().forEach { (start, end) ->
                    val dx = end.x - start.x
                    val dy = end.y - start.y
                    val lengthSquared = dx * dx + dy * dy
                    val projection = if (lengthSquared == 0f) 0f else (
                        ((point.x - start.x) * dx + (point.y - start.y) * dy) / lengthSquared
                    ).coerceIn(0f, 1f)
                    val nearestX = start.x + projection * dx
                    val nearestY = start.y + projection * dy
                    val distanceSquared = squaredDistance(point.x, point.y, nearestX, nearestY)
                    if (distanceSquared < nearestDistanceSquared) {
                        nearestDistanceSquared = distanceSquared
                        nearestColor = stroke.colorArgb
                    }
                }
            }
        }

        return if (nearestDistanceSquared <= maxDistance * maxDistance) nearestColor else drawing.backgroundArgb
    }

    private fun squaredDistance(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        (x1 - x2) * (x1 - x2) + (y1 - y2) * (y1 - y2)
}

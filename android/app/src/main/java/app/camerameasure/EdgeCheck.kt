package app.camerameasure

/**
 * Notices when the centre of the view just misses the edge of something. People
 * measure from edge to edge, and there the phone often sees what is behind the
 * object, which makes it read too big. The nearer surface is the one they mean.
 */
object EdgeCheck {
    private const val JUMP = 1.12f
    private const val BEND = 0.3f

    /**
     * How far away the nearer surface is, or null when the centre is not at an
     * edge. [pairs] are distances on opposite sides of the centre.
     *
     * On one flat surface, however steep, 1 / distance changes evenly across the
     * view, so the centre is midway between each pair. At an edge it is not.
     */
    fun nearer(centre: Float?, pairs: List<Pair<Float?, Float?>>): Float? {
        val near = pairs.mapNotNull { (a, b) ->
            val close = listOfNotNull(a, b).minOrNull() ?: return@mapNotNull null
            if (centre == null) return@mapNotNull close
            if (centre < close * JUMP) return@mapNotNull null
            // With nothing seen on the far side, it cannot be told from a slope.
            if (a == null || b == null) return@mapNotNull null
            val middle = (1 / a + 1 / b) / 2
            close.takeIf { middle - 1 / centre > BEND * (1 / close - 1 / centre) }
        }.sorted()
        // One stray reading is not an edge.
        return if (near.size >= 2) near[near.size / 2] else null
    }
}

package app.camerameasure

/** Chooses which surface is the bottom of a pit. */
object Pit {
    enum class Source { DEPTH, PLANE, POINT }

    /** A surface under the centre of the view. [level] is its height in the room. */
    data class Candidate(val source: Source, val level: Float, val distance: Float)

    /** Anything closer to ground level than this is the ground, not the pit. */
    const val MIN_DEPTH = 0.03f
    private const val PLANE_MARGIN = 0.05f

    /**
     * The index of the bottom in [candidates], or null when the view is on the ground.
     *
     * ARCore often stretches the ground surface across the hole, so the nearest
     * hit can be ground that is not there. Measured depth shows what the camera
     * really sees, so it decides whenever the phone has it.
     */
    fun bottom(groundLevel: Float, candidates: List<Candidate>): Int? {
        fun Candidate.isBelow() = groundLevel - level >= MIN_DEPTH
        val seen = candidates.indexOfFirst { it.source == Source.DEPTH }
        if (seen >= 0) {
            val depth = candidates[seen]
            if (!depth.isBelow()) return null
            // A flat surface at the same place is steadier than one depth reading.
            val flat = candidates.indexOfFirst {
                it.source == Source.PLANE && it.isBelow() && kotlin.math.abs(it.distance - depth.distance) < PLANE_MARGIN
            }
            return if (flat >= 0) flat else seen
        }
        return candidates.indices.filter { candidates[it].isBelow() }.minByOrNull { candidates[it].distance }
    }
}

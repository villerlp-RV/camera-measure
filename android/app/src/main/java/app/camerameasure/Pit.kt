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

/** A pit's size in metres. [length] and [width] are null when only the depth was measured. */
data class PitSize(val length: Float?, val width: Float?, val depth: Float) {
    /** Assumes straight sides and a flat bottom. */
    val volume: Float? get() = if (length != null && width != null) length * width * depth else null
    fun scaled(k: Float) = PitSize(length?.times(k), width?.times(k), depth * k)
}

/**
 * Measures a pit from its rim: two corners along one edge, the opposite edge,
 * then a spot at the bottom. The rim steps use ground level, not a surface the
 * phone has found, as the far side of a hole often has none.
 *
 * The first corner is the origin, y is up and the ground is y = 0.
 */
class PitCapture {
    enum class Step { CORNER, LENGTH, WIDTH, BOTTOM, DONE }
    enum class Placed { YES, NOT_AIMED, TOO_SMALL }

    var step = Step.CORNER
        private set
    private var edge: Baseline? = null
    private var across = 0f
    private var bottom = ORIGIN

    val size: PitSize?
        get() {
            if (step != Step.DONE) return null
            val sides = edge?.let { listOf(it.length, kotlin.math.abs(across)) }
            // Whichever edge came first, the longer side is the length.
            return PitSize(sides?.max(), sides?.min(), -bottom.y)
        }

    fun start() {
        if (step == Step.CORNER) step = Step.LENGTH
    }

    /** Skips the length and width. */
    fun depthOnly() {
        if (step == Step.LENGTH) {
            edge = null
            step = Step.BOTTOM
        }
    }

    /** What the current step would measure. [seen] is the bottom surface under the centre, if any. */
    fun aim(ray: Ray, seen: Vec3?): Vec3? = when (step) {
        Step.LENGTH -> ray.onLevel(0f, MAX_REACH)
        Step.WIDTH -> edge?.let { edge ->
            val middle = Vec3(edge.end.x / 2, 0f, edge.end.z / 2)
            ray.onLevel(0f, MAX_REACH)?.let { edge.moved(middle, edge.offsetOf(it)) }
        }
        Step.BOTTOM -> seen
        Step.CORNER, Step.DONE -> null
    }

    fun place(aim: Vec3?): Placed {
        if (aim == null) return Placed.NOT_AIMED
        when (step) {
            Step.LENGTH -> {
                if (aim.distanceTo(ORIGIN) < MIN_SIDE) return Placed.TOO_SMALL
                edge = Baseline(aim)
                step = Step.WIDTH
            }
            Step.WIDTH -> {
                val value = edge?.offsetOf(aim) ?: return Placed.NOT_AIMED
                if (kotlin.math.abs(value) < MIN_SIDE) return Placed.TOO_SMALL
                across = value
                step = Step.BOTTOM
            }
            Step.BOTTOM -> {
                if (-aim.y < Pit.MIN_DEPTH) return Placed.TOO_SMALL
                bottom = aim
                step = Step.DONE
            }
            Step.CORNER, Step.DONE -> return Placed.NOT_AIMED
        }
        return Placed.YES
    }

    /** Takes back the last tap. */
    fun undo() {
        step = when (step) {
            Step.CORNER, Step.LENGTH -> Step.CORNER
            Step.WIDTH -> Step.LENGTH
            Step.BOTTOM -> if (edge == null) Step.LENGTH else Step.WIDTH
            Step.DONE -> Step.BOTTOM
        }
    }

    fun reset() {
        step = Step.CORNER
        edge = null
    }

    fun edges(aim: Vec3?): List<Edge> = when (step) {
        Step.CORNER -> emptyList()
        Step.LENGTH -> listOfNotNull(aim?.let { Edge(ORIGIN, it, live = true, labelled = true) })
        Step.WIDTH -> edge?.let { edge ->
            val side = Edge(ORIGIN, edge.end, labelled = true)
            if (aim == null) listOf(side) else rim(edge, edge.offsetOf(aim), live = true)
        }.orEmpty()
        Step.BOTTOM -> rim() + aim?.let { down(it, live = true) }.orEmpty()
        Step.DONE -> rim() + down(bottom, live = false) + sides()
    }

    private fun rim() = edge?.let { rim(it, across, live = false) }.orEmpty()

    private fun rim(edge: Baseline, by: Float, live: Boolean): List<Edge> {
        val c = edge.moved(edge.end, by)
        val d = edge.moved(ORIGIN, by)
        return listOf(
            Edge(ORIGIN, edge.end, labelled = true),
            Edge(edge.end, c, live, labelled = true),
            Edge(c, d),
            Edge(d, ORIGIN),
        )
    }

    /** Straight down to [low], however far across the pit it is. */
    private fun down(low: Vec3, live: Boolean): List<Edge> {
        val above = low.copy(y = 0f)
        val drop = Edge(above, low, live, labelled = true)
        return if (edge == null) listOf(Edge(ORIGIN, above), drop) else listOf(drop)
    }

    private fun sides(): List<Edge> {
        val edge = edge ?: return emptyList()
        val top = listOf(ORIGIN, edge.end, edge.moved(edge.end, across), edge.moved(ORIGIN, across))
        val floor = top.map { it.copy(y = bottom.y) }
        return top.indices.flatMap { listOf(Edge(top[it], floor[it]), Edge(floor[it], floor[(it + 1) % 4])) }
    }

    companion object {
        const val MIN_SIDE = 0.03f
        const val MAX_REACH = 15f
    }
}

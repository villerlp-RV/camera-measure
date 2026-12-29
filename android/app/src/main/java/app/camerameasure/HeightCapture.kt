package app.camerameasure

/**
 * Measures straight up from a locked base. The top is read where the centre of
 * the view crosses the upright line above the base, so it needs no surface
 * there. That matters because the top of a wall, door or post is an edge, where
 * the phone often sees whatever is behind it instead.
 *
 * The base is the origin and y is up.
 */
class HeightCapture {
    enum class Step { BASE, TOP, DONE }

    /** [top] is straight above the base. [aimed] is level with it, where the view points. */
    data class Aim(val top: Vec3, val aimed: Vec3)

    var step = Step.BASE
        private set
    private var top = ORIGIN

    val height: Float? get() = if (step == Step.DONE) top.y else null

    fun start() {
        if (step == Step.BASE) step = Step.TOP
    }

    fun aim(ray: Ray): Aim? {
        if (step != Step.TOP) return null
        val aimed = ray.onUprightThrough(ORIGIN) ?: return null
        if (aimed.y < MIN_HEIGHT || aimed.y > MAX_HEIGHT) return null
        return Aim(Vec3(0f, aimed.y, 0f), aimed)
    }

    /** False when there is nothing to lock. */
    fun place(aim: Aim?): Boolean {
        if (step != Step.TOP || aim == null) return false
        top = aim.top
        step = Step.DONE
        return true
    }

    /** Takes back the last tap. */
    fun undo() {
        step = if (step == Step.DONE) Step.TOP else Step.BASE
    }

    fun reset() {
        step = Step.BASE
    }

    fun edges(aim: Aim?): List<Edge> = when {
        step == Step.DONE -> listOf(Edge(ORIGIN, top, labelled = true))
        step == Step.TOP && aim != null ->
            listOf(Edge(aim.top, aim.aimed), Edge(ORIGIN, aim.top, live = true, labelled = true))
        else -> emptyList()
    }

    companion object {
        const val MIN_HEIGHT = 0.01f
        const val MAX_HEIGHT = 20f
    }
}

package app.camerameasure

import kotlin.math.abs

/** The size of an object, in metres. */
data class BoxSize(val width: Float, val depth: Float, val height: Float) {
    val volume get() = width * depth * height
}

/**
 * Measures an object from corners that can all be seen from the front: two at
 * the foot of the front, then the top front edge, then the top back edge. The
 * hidden back corner on the ground is never needed.
 *
 * The first corner is the origin, y is up and the object stands on y = 0.
 */
class BoxCapture {
    enum class Step { FIRST, WIDTH, HEIGHT, DEPTH, DONE }
    enum class Placed { YES, NOT_AIMED, TOO_SMALL }

    var step = Step.FIRST
        private set
    private var second = ORIGIN
    private var height = 0f

    /** Signed, so the object can lie on either side of its front edge. */
    private var depth = 0f

    val width: Float get() = ORIGIN.distanceTo(second)
    val size: BoxSize? get() = if (step == Step.DONE) BoxSize(width, abs(depth), height) else null

    fun start() {
        if (step == Step.FIRST) step = Step.WIDTH
    }

    /** What the current step would measure if the user tapped now. */
    fun aim(ray: Ray): Vec3? = when (step) {
        Step.WIDTH -> onLevel(ray, 0f)
        Step.HEIGHT -> onFront(ray)
        Step.DEPTH -> onLevel(ray, height)?.let { atDepth(depthOf(it)) }
        Step.FIRST, Step.DONE -> null
    }

    fun place(aim: Vec3?): Placed {
        if (aim == null) return Placed.NOT_AIMED
        when (step) {
            Step.WIDTH -> {
                if (aim.distanceTo(ORIGIN) < MIN_SIZE) return Placed.TOO_SMALL
                second = aim
                step = Step.HEIGHT
            }
            Step.HEIGHT -> {
                if (aim.y < MIN_SIZE) return Placed.TOO_SMALL
                height = aim.y
                step = Step.DEPTH
            }
            Step.DEPTH -> {
                val value = depthOf(aim)
                if (abs(value) < MIN_SIZE) return Placed.TOO_SMALL
                depth = value
                step = Step.DONE
            }
            Step.FIRST, Step.DONE -> return Placed.NOT_AIMED
        }
        return Placed.YES
    }

    /** Takes back the last corner. */
    fun undo() {
        step = when (step) {
            Step.FIRST, Step.WIDTH -> Step.FIRST
            Step.HEIGHT -> Step.WIDTH
            Step.DEPTH -> Step.HEIGHT
            Step.DONE -> Step.DEPTH
        }
    }

    fun reset() {
        step = Step.FIRST
    }

    /** An edge to draw. The live edge is the one being measured now. */
    data class Edge(val from: Vec3, val to: Vec3, val live: Boolean, val labelled: Boolean)

    fun edges(aim: Vec3?): List<Edge> {
        val a = ORIGIN
        val b = second
        fun Vec3.up(by: Float) = copy(y = y + by)
        fun fixed(from: Vec3, to: Vec3, labelled: Boolean = false) = Edge(from, to, false, labelled)
        return when (step) {
            Step.FIRST -> emptyList()
            Step.WIDTH -> listOfNotNull(aim?.let { Edge(a, it, true, true) })
            Step.HEIGHT -> listOf(fixed(a, b, true)) + if (aim == null) emptyList() else listOf(
                Edge(aim.copy(y = 0f), aim, true, true),
                fixed(a, a.up(aim.y)),
                fixed(b, b.up(aim.y)),
                fixed(a.up(aim.y), b.up(aim.y)),
            )
            Step.DEPTH, Step.DONE -> {
                val top = height
                val deep = if (step == Step.DONE) depth else aim?.let(::depthOf)
                val front = listOf(
                    fixed(a, b, true), fixed(a, a.up(top), true), fixed(b, b.up(top)), fixed(a.up(top), b.up(top)),
                )
                if (deep == null) return front
                val c = back(b, deep)
                val d = back(a, deep)
                front + listOf(
                    Edge(b.up(top), c.up(top), step == Step.DEPTH, true),
                    fixed(a.up(top), d.up(top)), fixed(d.up(top), c.up(top)),
                    fixed(a, d), fixed(b, c), fixed(d, c), fixed(c, c.up(top)), fixed(d, d.up(top)),
                )
            }
        }
    }

    /** At right angles to the front edge, along the ground. */
    private val inward: Vec3 get() = Vec3(-second.z / width, 0f, second.x / width)

    private fun depthOf(p: Vec3) = p.x * inward.x + p.z * inward.z
    private fun back(p: Vec3, by: Float) = Vec3(p.x + inward.x * by, p.y, p.z + inward.z * by)
    private fun atDepth(by: Float) = back(Vec3(second.x / 2, height, second.z / 2), by)

    private fun onLevel(ray: Ray, level: Float): Vec3? {
        // Nearly level aim would land far away and swing wildly.
        if (ray.direction.y > -0.05f || ray.origin.y <= level) return null
        val t = (level - ray.origin.y) / ray.direction.y
        return if (t > MAX_REACH) null else ray.at(t).copy(y = level)
    }

    private fun onFront(ray: Ray): Vec3? {
        val facing = ray.direction.x * inward.x + ray.direction.z * inward.z
        if (abs(facing) < 0.05f) return null
        val t = -depthOf(ray.origin) / facing
        if (t <= 0f || t > MAX_REACH) return null
        val hit = ray.at(t)
        val along = ((hit.x * second.x + hit.z * second.z) / width / width).coerceIn(0f, 1f)
        return Vec3(second.x * along, hit.y.coerceAtLeast(0f), second.z * along)
    }

    companion object {
        val ORIGIN = Vec3(0f, 0f, 0f)
        const val MIN_SIZE = 0.01f
        const val MAX_REACH = 10f
    }
}

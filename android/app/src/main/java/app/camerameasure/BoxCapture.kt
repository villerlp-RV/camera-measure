package app.camerameasure

import kotlin.math.abs
import kotlin.math.hypot

/** The size of an object, in metres. */
data class BoxSize(val width: Float, val depth: Float, val height: Float) {
    val volume get() = width * depth * height
    val topArea get() = width * depth
    val frontArea get() = width * height
    fun scaled(k: Float) = BoxSize(width * k, depth * k, height * k)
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
    private var front = Baseline(Vec3(1f, 0f, 0f))
    private var height = 0f

    /** Signed, as the corners of the front can be marked from left or right. */
    private var depth = 0f

    /** Which side of the front the phone was on while the front was marked. The object is on the other. */
    private var eyeOffset = 0f

    /** The back edge is being aimed for on the phone's side of the front, where the object cannot be. */
    var isInFront = false
        private set

    /** The second corner is being aimed behind or in front of the first, not beside it. */
    var isInLine = false
        private set

    val width: Float get() = front.length
    val size: BoxSize? get() = if (step == Step.DONE) BoxSize(width, abs(depth), height) else null

    fun start() {
        if (step == Step.FIRST) step = Step.WIDTH
    }

    /** What the current step would measure if the user tapped now. */
    fun aim(ray: Ray): Vec3? = when (step) {
        Step.WIDTH -> ray.onLevel(0f, MAX_REACH).let { corner ->
            isInLine = corner != null && isInLine(ray.origin, corner)
            corner.takeIf { !isInLine }
        }
        Step.HEIGHT -> onFront(ray)?.also { eyeOffset = front.offsetOf(ray.origin) }
        Step.DEPTH -> ray.onLevel(height, MAX_REACH).let { back ->
            val offset = back?.let(front::offsetOf)
            isInFront = offset != null && offset * eyeOffset > 0f
            offset?.takeIf { !isInFront }?.let { front.moved(topCentre, it) }
        }
        Step.FIRST, Step.DONE -> null
    }

    fun place(aim: Vec3?): Placed {
        if (aim == null) return Placed.NOT_AIMED
        when (step) {
            Step.WIDTH -> {
                if (aim.distanceTo(ORIGIN) < MIN_SIZE) return Placed.TOO_SMALL
                front = Baseline(aim)
                step = Step.HEIGHT
            }
            Step.HEIGHT -> {
                if (aim.y < MIN_SIZE) return Placed.TOO_SMALL
                height = aim.y
                step = Step.DEPTH
            }
            Step.DEPTH -> {
                val value = front.offsetOf(aim)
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

    fun edges(aim: Vec3?): List<Edge> {
        val a = ORIGIN
        val b = front.end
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
                val deep = if (step == Step.DONE) depth else aim?.let(front::offsetOf)
                val face = listOf(
                    fixed(a, b, true), fixed(a, a.up(top), true), fixed(b, b.up(top)), fixed(a.up(top), b.up(top)),
                )
                if (deep == null) return face
                val c = front.moved(b, deep)
                val d = front.moved(a, deep)
                face + listOf(
                    Edge(b.up(top), c.up(top), step == Step.DEPTH, true),
                    fixed(a.up(top), d.up(top)), fixed(d.up(top), c.up(top)),
                    fixed(a, d), fixed(b, c), fixed(d, c), fixed(c, c.up(top)), fixed(d, d.up(top)),
                )
            }
        }
    }

    /**
     * True when the front would be seen edge on. That happens when the user aims
     * up the object, which lands on the surface behind it. The height could not
     * be read off such a front.
     */
    private fun isInLine(eye: Vec3, corner: Vec3): Boolean {
        val length = hypot(corner.x, corner.z)
        val away = hypot(eye.x, eye.z)
        if (length < MIN_FRONT || away < MIN_FRONT) return false
        return abs(corner.x * eye.x + corner.z * eye.z) / (length * away) > IN_LINE
    }

    private val topCentre get() = Vec3(front.end.x / 2, height, front.end.z / 2)

    private fun onFront(ray: Ray): Vec3? {
        val facing = front.offsetOf(ray.direction)
        if (abs(facing) < 0.05f) return null
        val t = -front.offsetOf(ray.origin) / facing
        if (t <= 0f || t > MAX_REACH) return null
        val hit = ray.at(t)
        val end = front.end
        val along = ((hit.x * end.x + hit.z * end.z) / width / width).coerceIn(0f, 1f)
        return Vec3(end.x * along, hit.y.coerceAtLeast(0f), end.z * along)
    }

    companion object {
        const val MIN_SIZE = 0.01f
        const val MAX_REACH = 10f
        private const val MIN_FRONT = 0.03f

        /** The cosine of 20 degrees. */
        private const val IN_LINE = 0.94f
    }
}

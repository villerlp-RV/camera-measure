package app.camerameasure

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** Works out which way a flat surface faces from spots the phone has seen on it. */
object SurfaceFit {
    private const val MIN_SPOTS = 6
    private const val MAX_ROUGHNESS = 0.015f

    /** The sine of 5 degrees. */
    private const val NEARLY = 0.087f

    /**
     * The direction the surface faces, towards [eye], or null when the spots are
     * too few or not flat. [spots] are spread around the centre of the view.
     */
    fun normal(spots: List<Vec3>, eye: Vec3): Vec3? {
        if (spots.size < MIN_SPOTS) return null
        val middle = Vec3(
            spots.map { it.x }.average().toFloat(),
            spots.map { it.y }.average().toFloat(),
            spots.map { it.z }.average().toFloat(),
        )
        // Fit how far each spot lies along the view, given where it is across it.
        val w = (eye - middle).unit()
        val u = (if (abs(w.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)).cross(w).unit()
        val v = w.cross(u)
        var uu = 0.0
        var uv = 0.0
        var vv = 0.0
        var uw = 0.0
        var vw = 0.0
        for (spot in spots) {
            val d = spot - middle
            val a = d.dot(u).toDouble()
            val b = d.dot(v).toDouble()
            val c = d.dot(w).toDouble()
            uu += a * a
            uv += a * b
            vv += b * b
            uw += a * c
            vw += b * c
        }
        val scale = uu * vv - uv * uv
        if (scale < 1e-12) return null
        val slopeU = ((uw * vv - vw * uv) / scale).toFloat()
        val slopeV = ((vw * uu - uw * uv) / scale).toFloat()
        val normal = Vec3(
            w.x - u.x * slopeU - v.x * slopeV,
            w.y - u.y * slopeU - v.y * slopeV,
            w.z - u.z * slopeU - v.z * slopeV,
        ).unit()
        if (spots.any { abs((it - middle).dot(normal)) > MAX_ROUGHNESS }) return null
        return squared(normal)
    }

    /**
     * Most surfaces are level or upright, and a fit from a small patch is a few
     * degrees out, so one that is nearly level or upright is taken to be exactly so.
     */
    private fun squared(n: Vec3): Vec3 {
        val sideways = hypot(n.x, n.z)
        return when {
            sideways < NEARLY -> Vec3(0f, if (n.y > 0) 1f else -1f, 0f)
            abs(n.y) < NEARLY -> Vec3(n.x / sideways, 0f, n.z / sideways)
            else -> n
        }
    }

    /** The rotation (x, y, z, w) that turns straight up to [normal]. */
    fun rotationTo(normal: Vec3): FloatArray {
        if (normal.y < -0.9999f) return floatArrayOf(1f, 0f, 0f, 0f)
        val size = sqrt(normal.x * normal.x + normal.z * normal.z + (1 + normal.y) * (1 + normal.y))
        return floatArrayOf(normal.z / size, 0f, -normal.x / size, (1 + normal.y) / size)
    }
}

/**
 * Measures how far a spot is in or out from a flat surface, square to it.
 *
 * The first tap is the origin and y points out of the surface, so a spot's y is
 * the answer: above 0 sticks out, below 0 is deeper.
 */
class DepthCapture {
    enum class Step { SURFACE, SPOT, DONE }

    /** A surface under the centre of the view. [offset] is how far out it is. */
    data class Candidate(val source: Pit.Source, val offset: Float, val distance: Float)

    var step = Step.SURFACE
        private set
    private var spot = ORIGIN

    val offset: Float? get() = if (step == Step.DONE) spot.y else null

    fun start() {
        if (step == Step.SURFACE) step = Step.SPOT
    }

    /** False when there is nothing to lock. */
    fun place(aim: Vec3?): Boolean {
        if (step != Step.SPOT || aim == null) return false
        spot = aim
        step = Step.DONE
        return true
    }

    /** Takes back the last tap. */
    fun undo() {
        step = if (step == Step.DONE) Step.SPOT else Step.SURFACE
    }

    fun reset() {
        step = Step.SURFACE
    }

    fun edges(aim: Vec3?): List<Edge> {
        val end = when (step) {
            Step.SURFACE -> null
            Step.SPOT -> aim
            Step.DONE -> spot
        } ?: return emptyList()
        val beside = end.copy(y = 0f)
        return listOf(Edge(ORIGIN, beside), Edge(beside, end, live = step == Step.SPOT, labelled = true))
    }

    companion object {
        /** Closer than this, the spot counts as level with the surface. */
        const val LEVEL = 0.01f
        private const val PLANE_MARGIN = 0.05f

        /**
         * The index of what the camera really sees, or null when it sees nothing.
         *
         * ARCore often stretches a flat surface across a gap in it, so measured
         * depth decides when the phone has it. Without it, anything off the first
         * surface is more likely to be real than the surface itself.
         */
        fun seen(candidates: List<Candidate>): Int? {
            val depth = candidates.indexOfFirst { it.source == Pit.Source.DEPTH }
            if (depth >= 0) {
                // A flat surface at the same place is steadier than one depth reading.
                val flat = candidates.indexOfFirst {
                    it.source == Pit.Source.PLANE &&
                        abs(it.distance - candidates[depth].distance) < PLANE_MARGIN &&
                        abs(it.offset - candidates[depth].offset) < LEVEL
                }
                return if (flat >= 0) flat else depth
            }
            val nearest = candidates.indices.sortedBy { candidates[it].distance }
            return nearest.firstOrNull { abs(candidates[it].offset) >= LEVEL } ?: nearest.firstOrNull()
        }
    }
}

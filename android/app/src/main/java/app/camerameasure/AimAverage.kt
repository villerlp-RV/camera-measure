package app.camerameasure

import kotlin.math.abs
import kotlin.math.max

/**
 * Steadies how far away the aimed spot is, from the last half second of frames. A
 * single frame can be well out. The direction is always the newest one, so a point
 * still lands exactly where the ring is.
 */
class AimAverage {
    private val seen = ArrayDeque<Vec3>()

    fun reset() = seen.clear()

    /** Adds the spot seen in this frame along [ray], and gives the steadied one. */
    fun add(ray: Ray, spot: Vec3): Vec3 {
        seen.addLast(spot)
        if (seen.size > FRAMES) seen.removeFirst()
        // Frames from before the phone was moved here say nothing about this spot.
        val here = seen.mapNotNull { old ->
            val along = (old - ray.origin).dot(ray.direction)
            along.takeIf { it > 0f && old.distanceTo(ray.at(it)) < it * NEARBY }
        }.sorted()
        return if (here.size < MIN_FRAMES) spot else ray.at(here[here.size / 2])
    }

    private companion object {
        const val FRAMES = 15
        const val MIN_FRAMES = 5

        /** About 1 degree. */
        const val NEARBY = 0.018f
    }
}

/**
 * A finished length. The reading stays as it was when the second point was locked.
 * AR goes on improving its map, and can move the points afterwards. When that would
 * have changed the reading by much, the reading was not to be trusted.
 */
class LockedLength(val metres: Float) {
    /** Once true, it stays so. */
    var isDoubtful = false
        private set

    /** What AR makes the length lately, smoothed so that it can be read. */
    var recent = metres
        private set

    /** [now] is the length between the points as AR places them in this frame. */
    fun update(now: Float) {
        recent += (now - recent) * SMOOTH
        if (abs(now - metres) > max(metres * MAX_CHANGE, MIN_CHANGE)) isDoubtful = true
    }

    private companion object {
        const val SMOOTH = 0.1f
        const val MAX_CHANGE = 0.03f
        const val MIN_CHANGE = 0.006f
    }
}

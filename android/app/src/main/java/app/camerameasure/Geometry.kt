package app.camerameasure

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A position in the room, in metres. */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun distanceTo(other: Vec3): Float {
        val dx = other.x - x
        val dy = other.y - y
        val dz = other.z - z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun unit(): Vec3 = sqrt(dot(this)).let { Vec3(x / it, y / it, z / it) }
}

/** A line of sight in room coordinates: y is up and the floor is y = 0. */
data class Ray(val origin: Vec3, val direction: Vec3) {
    fun at(t: Float) = Vec3(origin.x + direction.x * t, origin.y + direction.y * t, origin.z + direction.z * t)

    /** Where it comes down onto a level surface, or null when that is out of [reach]. */
    fun onLevel(level: Float, reach: Float): Vec3? {
        // Nearly level aim would land far away and swing wildly.
        if (direction.y > -0.05f || origin.y <= level) return null
        val t = (level - origin.y) / direction.y
        return if (t > reach) null else at(t).copy(y = level)
    }
}

/**
 * Where the view meets an upright surface through [foot] that faces the phone,
 * or null when it is too close, or the view is so steep that a tiny movement
 * would change the height a lot.
 */
fun Ray.onUprightThrough(foot: Vec3): Vec3? {
    val dx = foot.x - origin.x
    val dz = foot.z - origin.z
    val away = hypot(dx, dz)
    if (away < 0.2f) return null
    val facing = (direction.x * dx + direction.z * dz) / away
    return if (facing < 0.2f) null else at(away / facing)
}

/** A measured edge from the origin to [end], both at the same height. */
class Baseline(val end: Vec3) {
    val length = ORIGIN.distanceTo(end)

    /** At right angles to the edge, along the ground. */
    val inward = Vec3(-end.z / length, 0f, end.x / length)

    /** How far [p] is from the edge's line. Signed, as it can be on either side. */
    fun offsetOf(p: Vec3) = p.x * inward.x + p.z * inward.z

    fun moved(p: Vec3, by: Float) = Vec3(p.x + inward.x * by, p.y, p.z + inward.z * by)
}

val ORIGIN = Vec3(0f, 0f, 0f)

/** An edge to draw. The live edge is the one being measured now. */
data class Edge(val from: Vec3, val to: Vec3, val live: Boolean = false, val labelled: Boolean = false)

/** A position on the screen, in pixels from the top left. */
data class ScreenPoint(val x: Float, val y: Float)

data class ScreenLine(val start: ScreenPoint, val end: ScreenPoint)

/** Turns room positions into screen positions for one camera frame. */
class Projector(private val viewProjection: FloatArray, private val width: Int, private val height: Int) {

    private class Clip(val x: Float, val y: Float, val w: Float)

    private fun clip(p: Vec3): Clip {
        val m = viewProjection
        return Clip(
            m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
            m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
            m[3] * p.x + m[7] * p.y + m[11] * p.z + m[15],
        )
    }

    private fun toScreen(c: Clip) =
        ScreenPoint((c.x / c.w + 1f) / 2f * width, (1f - c.y / c.w) / 2f * height)

    /** Null when the point is behind the camera. */
    fun point(p: Vec3): ScreenPoint? = clip(p).takeIf { it.w >= NEAR }?.let(::toScreen)

    /** Cuts off any part behind the camera. Null when all of it is. */
    fun line(a: Vec3, b: Vec3): ScreenLine? {
        val from = clip(a)
        val to = clip(b)
        if (from.w < NEAR && to.w < NEAR) return null
        fun cut(inside: Clip, outside: Clip): Clip {
            val t = (inside.w - NEAR) / (inside.w - outside.w)
            return Clip(inside.x + (outside.x - inside.x) * t, inside.y + (outside.y - inside.y) * t, NEAR)
        }
        return ScreenLine(
            toScreen(if (from.w < NEAR) cut(to, from) else from),
            toScreen(if (to.w < NEAR) cut(from, to) else to),
        )
    }

    private companion object {
        const val NEAR = 0.01f
    }
}

/** The area of the screen the label may use, clear of the other controls. */
data class LabelArea(val left: Float, val top: Float, val right: Float, val bottom: Float)

object LabelPlacement {
    /**
     * The centre of a label sitting just above the visible part of the line.
     * Null when no part of the line is inside the area.
     */
    fun above(line: ScreenLine, labelWidth: Float, labelHeight: Float, gap: Float, area: LabelArea): ScreenPoint? {
        val visible = clipToArea(line, area) ?: return null
        val midX = (visible.start.x + visible.end.x) / 2f
        val midY = (visible.start.y + visible.end.y) / 2f

        val dx = line.end.x - line.start.x
        val dy = line.end.y - line.start.y
        val length = hypot(dx, dy)
        // The direction at right angles to the line that points up the screen.
        var nx = if (length < 1f) 0f else dy / length
        var ny = if (length < 1f) -1f else -dx / length
        if (ny > 0f) {
            nx = -nx
            ny = -ny
        }
        // Far enough that no corner of the label touches the line.
        val offset = gap + abs(nx) * labelWidth / 2f + abs(ny) * labelHeight / 2f
        return ScreenPoint(
            (midX + nx * offset).within(area.left + labelWidth / 2f, area.right - labelWidth / 2f),
            (midY + ny * offset).within(area.top + labelHeight / 2f, area.bottom - labelHeight / 2f),
        )
    }

    /** Moves a label to the left of [block] when it would cover it. */
    fun clearOf(center: ScreenPoint, labelWidth: Float, labelHeight: Float, block: LabelArea, gap: Float): ScreenPoint {
        val covers = center.x + labelWidth / 2f > block.left - gap && center.x - labelWidth / 2f < block.right &&
            center.y + labelHeight / 2f > block.top && center.y - labelHeight / 2f < block.bottom
        return if (covers) center.copy(x = block.left - gap - labelWidth / 2f) else center
    }

    private fun Float.within(low: Float, high: Float) = if (low > high) (low + high) / 2f else coerceIn(low, high)

    private fun clipToArea(line: ScreenLine, area: LabelArea): ScreenLine? {
        val (a, b) = line
        val dx = b.x - a.x
        val dy = b.y - a.y
        var from = 0f
        var to = 1f
        val edges = arrayOf(
            -dx to a.x - area.left,
            dx to area.right - a.x,
            -dy to a.y - area.top,
            dy to area.bottom - a.y,
        )
        for ((p, q) in edges) {
            if (p == 0f) {
                if (q < 0f) return null
            } else {
                val t = q / p
                if (p < 0f) from = max(from, t) else to = min(to, t)
            }
        }
        if (from > to) return null
        return ScreenLine(
            ScreenPoint(a.x + dx * from, a.y + dy * from),
            ScreenPoint(a.x + dx * to, a.y + dy * to),
        )
    }
}

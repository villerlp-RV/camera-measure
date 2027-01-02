package app.camerameasure

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A flat upright surface that AR has found, from [a] to [b] on the plan and from [low] to [high] above the floor. */
data class WallPiece(val a: Corner, val b: Corner, val low: Float, val high: Float)

/** A level surface overhead, with its area in square metres. */
data class Ceiling(val height: Float, val area: Float)

/**
 * Finds the outline of a room from what the phone sees while it is swept around. All
 * lengths are in metres, with the floor at y = 0. It has no Android or AR code, so it
 * can be tested on made-up rooms.
 *
 * It looks for walls that meet at right angles. The walls cut the plan into blocks, and
 * the blocks that the phone has seen into, and that are joined to where it stood, are the
 * room. So furniture in front of a wall does not move the wall.
 */
class RoomScan {
    /** [seen] tells for each wall, from its corner to the next, whether enough of it was really seen. */
    data class Result(val corners: List<Corner>, val seen: List<Boolean>, val height: Float?) {
        val guessed get() = seen.indices.filter { !seen[it] }.toSet()
        val isComplete get() = seen.all { it } && height != null
        val area get() = abs(Polygon.signedArea(corners))
    }

    /** Which heights were seen in each square of the plan, a bit for each [BAND]. */
    private val heights = IntArray(SIDE * SIDE)
    private val sumX = FloatArray(SIDE * SIDE)
    private val sumZ = FloatArray(SIDE * SIDE)
    private val count = IntArray(SIDE * SIDE)

    /** How often the phone saw through each square. */
    private val clear = ByteArray(SIDE * SIDE)
    private val eyes = mutableMapOf<Int, Int>()

    /** Level spots overhead: for each height, the squares where something was seen and how high. */
    private val overhead = mutableMapOf<Int, MutableMap<Int, Float>>()

    /** The phone at [eye] sees something at [hit]. */
    fun see(eye: Vec3, hit: Vec3) {
        val from = square(eye.x, eye.z) ?: return
        val away = hypot(hit.x - eye.x, hit.z - eye.z)
        if (eye.distanceTo(hit) > REACH) return
        eyes[from] = (eyes[from] ?: 0) + 1
        // Stops short, as the spot itself is not clear.
        val steps = ((away - 2 * GRID) / GRID).toInt()
        for (i in 0..steps) {
            val t = i * GRID / away
            val at = square(eye.x + (hit.x - eye.x) * t, eye.z + (hit.z - eye.z) * t) ?: break
            if (clear[at] < Byte.MAX_VALUE) clear[at]++
        }
        val at = square(hit.x, hit.z) ?: return
        if (hit.y > LOWEST && hit.y < BAND * 32) {
            heights[at] = heights[at] or (1 shl (hit.y / BAND).toInt())
            sumX[at] += hit.x
            sumZ[at] += hit.z
            count[at]++
        }
        if (hit.y > MIN_CEILING && hit.y < RoomCapture.MAX_HEIGHT) {
            val wide = (at / SIDE / WIDE) * SIDE + at % SIDE / WIDE
            overhead.getOrPut((hit.y / LEVEL).toInt()) { mutableMapOf() }[wide] = hit.y
        }
    }

    fun reset() {
        heights.fill(0)
        sumX.fill(0f)
        sumZ.fill(0f)
        count.fill(0)
        clear.fill(0)
        eyes.clear()
        overhead.clear()
    }

    /** Spots on walls, with how much each counts, on axes turned along the walls. */
    private class Spots(val u: FloatArray, val v: FloatArray, val weight: FloatArray)

    /** The best outline so far, or null while there is none. */
    fun solve(pieces: List<WallPiece>, ceilings: List<Ceiling>): Result? {
        val spots = wallSpots(pieces)
        if (spots.u.size < 20) return null
        val angle = direction(spots)
        val turned = turn(spots, angle)
        val c = cos(angle)
        val s = sin(angle)
        fun clearAt(u: Float, v: Float) = square(u * c - v * s, u * s + v * c)?.let { clear[it] >= 2 } == true

        val reach = clearReach(c, s) ?: return null
        val us = withEnds(lines(turned.u, turned.v, turned.weight), reach[0], reach[1])
        val vs = withEnds(lines(turned.v, turned.u, turned.weight), reach[2], reach[3])
        if (us.size < 2 || vs.size < 2) return null

        val columns = us.size - 1
        val rows = vs.size - 1
        val open = BooleanArray(columns * rows) { i ->
            val x = i % columns
            val y = i / columns
            shareClear(us[x], us[x + 1], vs[y], vs[y + 1], ::clearAt) >= INSIDE
        }
        fun wallAcross(x: Int, y: Int) = covered(turned.u, turned.v, us[x], vs[y], vs[y + 1]) >= SOLID
        fun wallAlong(x: Int, y: Int) = covered(turned.v, turned.u, vs[y], us[x], us[x + 1]) >= SOLID

        val start = standing(us, vs, c, s)?.takeIf { open[it] } ?: return null
        val room = BooleanArray(columns * rows)
        val next = ArrayDeque(listOf(start))
        room[start] = true
        fun visit(i: Int) {
            if (!open[i] || room[i]) return
            room[i] = true
            next += i
        }
        while (next.isNotEmpty()) {
            val i = next.removeFirst()
            val x = i % columns
            val y = i / columns
            if (x > 0 && !wallAcross(x, y)) visit(i - 1)
            if (x < columns - 1 && !wallAcross(x + 1, y)) visit(i + 1)
            if (y > 0 && !wallAlong(x, y)) visit(i - columns)
            if (y < rows - 1 && !wallAlong(x, y + 1)) visit(i + columns)
        }

        val outline = outline(columns, rows, room)
        val flat = outline.map { (x, y) -> Corner(us[x], vs[y]) }
        val seen = flat.indices.map { i ->
            val a = flat[i]
            val b = flat[(i + 1) % flat.size]
            val share = if (a.x == b.x) covered(turned.u, turned.v, a.x, min(a.y, b.y), max(a.y, b.y))
            else covered(turned.v, turned.u, a.y, min(a.x, b.x), max(a.x, b.x))
            share >= SEEN
        }
        val corners = flat.map { Corner(it.x * c - it.y * s, it.x * s + it.y * c) }
        if (abs(Polygon.signedArea(corners)) < MIN_ROOM) return null
        return Result(corners, seen, ceiling(corners, ceilings))
    }

    private fun wallSpots(pieces: List<WallPiece>): Spots {
        val x = mutableListOf<Float>()
        val z = mutableListOf<Float>()
        val w = mutableListOf<Float>()
        for (row in 1 until SIDE - 1) for (column in 1 until SIDE - 1) {
            val i = row * SIDE + column
            if (count[i] == 0) continue
            // Rough depth scatters a wall over the squares next to it.
            var around = 0
            for (dy in -1..1) for (dx in -1..1) around = around or heights[i + dy * SIDE + dx]
            // Most furniture is lower, and the ceiling above it has only one or two heights.
            if ((around ushr (ABOVE / BAND).toInt()).countOneBits() < 3) continue
            x += sumX[i] / count[i]
            z += sumZ[i] / count[i]
            w += heights[i].countOneBits().coerceAtMost(8).toFloat()
        }
        for (piece in pieces) {
            if (piece.high < TALL || piece.high - piece.low < 0.4f) continue
            val length = piece.a.distanceTo(piece.b)
            val steps = ceil(length / GRID).toInt().coerceIn(1, 300)
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                x += piece.a.x + (piece.b.x - piece.a.x) * t
                z += piece.a.y + (piece.b.y - piece.a.y) * t
                // Steadier than single spots, so worth more.
                w += 3 * ((piece.high - piece.low) / BAND).coerceAtMost(8f)
            }
        }
        return Spots(x.toFloatArray(), z.toFloatArray(), w.toFloatArray())
    }

    private fun turn(spots: Spots, angle: Float): Spots {
        val c = cos(angle)
        val s = sin(angle)
        return Spots(
            FloatArray(spots.u.size) { spots.u[it] * c + spots.v[it] * s },
            FloatArray(spots.u.size) { -spots.u[it] * s + spots.v[it] * c },
            spots.weight,
        )
    }

    /** The turn from 0 to 90 degrees that lines most spots up. */
    private fun direction(spots: Spots): Float {
        val skip = spots.u.size / 4000 + 1
        val bins = FloatArray((2 * SIDE * GRID / 0.05f).toInt())
        fun sharpness(angle: Float): Double {
            val c = cos(angle)
            val s = sin(angle)
            var total = 0.0
            for (axis in 0..1) {
                bins.fill(0f)
                for (i in spots.u.indices step skip) {
                    val along = if (axis == 0) spots.u[i] * c + spots.v[i] * s else -spots.u[i] * s + spots.v[i] * c
                    val at = along / 0.05f + bins.size / 2
                    val low = floor(at).toInt()
                    if (low < 0 || low + 1 >= bins.size) continue
                    bins[low] += spots.weight[i] * (low + 1 - at)
                    bins[low + 1] += spots.weight[i] * (at - low)
                }
                for (b in bins) total += b.toDouble() * b
            }
            return total
        }
        fun best(angles: List<Float>) = angles.maxBy(::sharpness)
        val degree = (PI / 180).toFloat()
        val rough = best((0 until 90).map { it * degree })
        return best((-10..10).map { rough + it * 0.1f * degree })
    }

    /** Where walls stand across one axis. [along] is each spot's place on the other axis. */
    private fun lines(at: FloatArray, along: FloatArray, weight: FloatArray): List<Float> {
        val half = (SIDE * GRID / FINE).toInt()
        val bins = FloatArray(2 * half)
        for (i in at.indices) {
            val bin = (at[i] / FINE).toInt() + half
            if (bin in bins.indices) bins[bin] += weight[i]
        }
        val near = (NEAR / FINE).toInt()
        val sums = FloatArray(bins.size) { b -> (max(0, b - near)..min(bins.lastIndex, b + near)).sumOf { bins[it].toDouble() }.toFloat() }
        val found = mutableListOf<Pair<Float, Float>>()
        repeat(30) {
            val top = sums.indices.maxBy { sums[it] }
            val strength = sums[top]
            if (strength <= 0f) return@repeat
            var place = (top - half + 0.5f) * FINE
            repeat(3) {
                var sum = 0f
                var total = 0f
                for (i in at.indices) if (abs(at[i] - place) < NEAR) {
                    sum += at[i] * weight[i]
                    total += weight[i]
                }
                if (total > 0f) place = sum / total
            }
            val length = at.indices.filter { abs(at[it] - place) < NEAR }.map { floor(along[it] / 0.1f).toInt() }.toSet().size
            // Rough depth leaves a faint copy of a wall just beside it.
            val copies = found.any { (other, stronger) ->
                abs(other - place) < APART || abs(other - place) < FAINT && strength < 0.35f * stronger
            }
            if (length >= 6 && !copies && found.size < 14) found += place to strength
            val clearBy = (APART / FINE).toInt()
            for (b in max(0, top - clearBy)..min(sums.lastIndex, top + clearBy)) sums[b] = 0f
        }
        return found.map { it.first }.sorted()
    }

    /** How far the phone has seen along each axis, leaving out the odd stray. */
    private fun clearReach(c: Float, s: Float): FloatArray? {
        val u = mutableListOf<Float>()
        val v = mutableListOf<Float>()
        for (row in 0 until SIDE step 2) for (column in 0 until SIDE step 2) {
            if (clear[row * SIDE + column] < 2) continue
            val x = (column + 0.5f - SIDE / 2) * GRID
            val z = (row + 0.5f - SIDE / 2) * GRID
            u += x * c + z * s
            v += -x * s + z * c
        }
        if (u.size < 20) return null
        u.sort()
        v.sort()
        val cut = u.size / 100
        return floatArrayOf(u[cut], u[u.size - 1 - cut], v[cut], v[v.size - 1 - cut])
    }

    /** Ends the plan at the edge of what was seen, where there is no wall yet. */
    private fun withEnds(lines: List<Float>, low: Float, high: Float): List<Float> = buildList {
        if (lines.isEmpty() || low < lines.first() - APART) add(low)
        addAll(lines)
        if (lines.isEmpty() || high > lines.last() + APART) add(high)
    }

    private fun shareClear(u0: Float, u1: Float, v0: Float, v1: Float, isClear: (Float, Float) -> Boolean): Float {
        // Away from the walls, which are never clear themselves.
        val edge = min(0.1f, min(u1 - u0, v1 - v0) / 4)
        val across = ((u1 - u0 - 2 * edge) / 0.08f).toInt() + 1
        val down = ((v1 - v0 - 2 * edge) / 0.08f).toInt() + 1
        var seen = 0
        for (i in 0..across) for (j in 0..down) {
            if (isClear(u0 + edge + (u1 - u0 - 2 * edge) * i / across, v0 + edge + (v1 - v0 - 2 * edge) * j / down)) seen++
        }
        return seen / ((across + 1f) * (down + 1f))
    }

    /** The share of a stretch of wall, from [from] to [to], that was seen. */
    private fun covered(at: FloatArray, along: FloatArray, place: Float, from: Float, to: Float): Float {
        val bins = BooleanArray(max(1, ((to - from) / 0.1f).toInt()))
        for (i in at.indices) {
            if (abs(at[i] - place) > 0.12f || along[i] < from || along[i] >= to) continue
            bins[((along[i] - from) / (to - from) * bins.size).toInt().coerceAtMost(bins.lastIndex)] = true
        }
        return bins.count { it } / bins.size.toFloat()
    }

    /** The block where the phone was most of the time. */
    private fun standing(us: List<Float>, vs: List<Float>, c: Float, s: Float): Int? {
        val times = IntArray((us.size - 1) * (vs.size - 1))
        for ((at, n) in eyes) {
            val x = (at % SIDE + 0.5f - SIDE / 2) * GRID
            val z = (at / SIDE + 0.5f - SIDE / 2) * GRID
            val column = us.indexOfLast { it <= x * c + z * s }
            val row = vs.indexOfLast { it <= -x * s + z * c }
            if (column in 0 until us.size - 1 && row in 0 until vs.size - 1) times[row * (us.size - 1) + column] += n
        }
        return times.indices.maxByOrNull { times[it] }?.takeIf { times[it] > 0 }
    }

    /** Walks round the outer edge of the marked blocks and gives the corners where it turns. */
    private fun outline(columns: Int, rows: Int, room: BooleanArray): List<Pair<Int, Int>> {
        fun marked(x: Int, y: Int) = x in 0 until columns && y in 0 until rows && room[y * columns + x]
        val first = room.indexOfFirst { it }
        val startX = first % columns
        val startY = first / columns
        val corners = mutableListOf(startX to startY)
        var x = startX
        var y = startY
        var dx = 1
        var dy = 0
        while (true) {
            x += dx
            y += dy
            if (x == startX && y == startY) return corners
            val left = marked(x + (dx + dy - 1) / 2, y + (dy - dx - 1) / 2)
            val right = marked(x + (dx - dy - 1) / 2, y + (dy + dx - 1) / 2)
            if (right && !left) continue
            corners += x to y
            val turn = if (right) -1 else 1
            val was = dx
            dx = -dy * turn
            dy = was * turn
        }
    }

    private fun ceiling(corners: List<Corner>, ceilings: List<Ceiling>): Float? {
        ceilings.filter { it.height in MIN_CEILING..RoomCapture.MAX_HEIGHT && it.area >= 0.4f }
            .maxByOrNull { it.area }?.let { return it.height }
        // Spots well inside the room, as walls have spots at every height too.
        val inside = overhead.mapValues { (_, spots) ->
            spots.filterKeys { key ->
                val x = ((key % SIDE + 0.5f) * WIDE - SIDE / 2) * GRID
                val z = ((key / SIDE + 0.5f) * WIDE - SIDE / 2) * GRID
                isInside(corners, x, z)
            }.values
        }
        val (level, spots) = inside.maxByOrNull { it.value.size } ?: return null
        if (spots.size < 12) return null
        // Rough depth can fall on both sides of a step between heights.
        val all = (-1..1).flatMap { inside[level + it].orEmpty() }
        return all.average().toFloat()
    }

    private fun isInside(corners: List<Corner>, x: Float, z: Float): Boolean {
        var inside = false
        for (i in corners.indices) {
            val a = corners[i]
            val b = corners[(i + 1) % corners.size]
            val length = a.distanceTo(b)
            val t = (((x - a.x) * (b.x - a.x) + (z - a.y) * (b.y - a.y)) / (length * length)).coerceIn(0f, 1f)
            if (hypot(x - a.x - t * (b.x - a.x), z - a.y - t * (b.y - a.y)) < 0.35f) return false
            if ((a.y > z) != (b.y > z) && x < (b.x - a.x) * (z - a.y) / (b.y - a.y) + a.x) inside = !inside
        }
        return inside
    }

    private fun square(x: Float, z: Float): Int? {
        val column = floor(x / GRID).toInt() + SIDE / 2
        val row = floor(z / GRID).toInt() + SIDE / 2
        return if (column in 0 until SIDE && row in 0 until SIDE) row * SIDE + column else null
    }

    private companion object {
        /** The plan is kept in squares of 5 cm, 24 m each way. */
        const val GRID = 0.05f
        const val SIDE = 480
        const val BAND = 0.15f
        const val LOWEST = 0.2f
        const val ABOVE = 1f
        const val TALL = 1.2f
        const val MIN_CEILING = 1.6f
        const val LEVEL = 0.06f
        const val WIDE = 5

        /** Phone depth gets too rough beyond this. */
        const val REACH = 7f
        const val FINE = 0.02f
        const val NEAR = 0.08f

        /** Walls nearer together than this are taken as one. */
        const val APART = 0.2f
        const val FAINT = 0.5f
        const val INSIDE = 0.5f
        const val SOLID = 0.6f
        const val SEEN = 0.4f
        const val MIN_ROOM = 0.5f
    }
}

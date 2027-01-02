package app.camerameasure

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Something of known size that lies flat beside the corrosion in the photo. Sizes are in metres. */
enum class SizeReference(val label: Int, val long: Float, val short: Float) {
    CARD(R.string.reference_card, 0.0856f, 0.05398f),
    LETTER(R.string.reference_letter, 0.2794f, 0.2159f),
    NOTE(R.string.reference_note, 0.0762f, 0.0762f),

    /** Two marks on a ruler or tape, with the length between them typed in. */
    RULER(R.string.reference_ruler, 0f, 0f);

    val handles get() = if (this == RULER) 2 else 4
}

/** Turns places in a photo of a flat surface into metres on that surface, and back. */
class FlatScale private constructor(private val toSurface: DoubleArray) {
    private val toPhoto = invert(toSurface)

    fun surface(p: ScreenPoint) = map(toSurface, p)
    fun photo(p: ScreenPoint) = map(toPhoto, p)

    /** Square metres covered by one square pixel at [p]. */
    fun areaAt(p: ScreenPoint): Float = slopes(p).let { abs(it[0] * it[3] - it[1] * it[2]) }.toFloat()

    /** How many times further a pixel reaches one way than the other: 1 when looking straight at the surface. */
    fun stretchAt(p: ScreenPoint): Float {
        val (a, b, c, d) = slopes(p).toList()
        val sum = a * a + b * b + c * c + d * d
        val product = abs(a * d - b * c)
        val root = sqrt(max(0.0, sum * sum / 4 - product * product))
        return sqrt((sum / 2 + root) / max(sum / 2 - root, 1e-30)).toFloat()
    }

    /**
     * How badly this fits what a camera can see: 0 when a metre along one side of the card is as long
     * as a metre along the other. Looks alone do not tell, as a card seen at a slant looks shorter.
     */
    private fun distortion(photo: ScreenPoint): Double {
        val focal = FOCAL * max(photo.x, photo.y).toDouble()
        fun side(column: Int): Double {
            val z = toPhoto[6 + column]
            val x = (toPhoto[column] - photo.x / 2 * z) / focal
            val y = (toPhoto[3 + column] - photo.y / 2 * z) / focal
            return sqrt(x * x + y * y + z * z)
        }
        return abs(ln(side(0) / side(1)))
    }

    private fun slopes(p: ScreenPoint): DoubleArray {
        val m = toSurface
        val w = m[6] * p.x + m[7] * p.y + m[8]
        val u = (m[0] * p.x + m[1] * p.y + m[2]) / w
        val v = (m[3] * p.x + m[4] * p.y + m[5]) / w
        return doubleArrayOf((m[0] - u * m[6]) / w, (m[1] - u * m[7]) / w, (m[3] - v * m[6]) / w, (m[4] - v * m[7]) / w)
    }

    companion object {
        /** How far off a phone's main camera sees, as a share of the long side of its photo. */
        private const val FOCAL = 0.75f

        /** Null when the corners are crossed or nearly in a line. [photo] is the width and height of the whole photo. */
        fun rectangle(corners: List<ScreenPoint>, long: Float, short: Float, photo: ScreenPoint): FlatScale? {
            if (!isConvex(corners)) return null
            // The corners may have been marked with the long side either way.
            return listOfNotNull(solve(corners, long, short), solve(corners, short, long)).minByOrNull { it.distortion(photo) }
        }

        /** Right only when the photo was taken straight on. */
        fun line(a: ScreenPoint, b: ScreenPoint, metres: Float): FlatScale? {
            val pixels = hypot(b.x - a.x, b.y - a.y)
            if (pixels < 10f || metres <= 0f) return null
            val k = (metres / pixels).toDouble()
            return FlatScale(doubleArrayOf(k, 0.0, 0.0, 0.0, k, 0.0, 0.0, 0.0, 1.0))
        }

        private fun map(m: DoubleArray, p: ScreenPoint): ScreenPoint {
            val w = m[6] * p.x + m[7] * p.y + m[8]
            return ScreenPoint(
                ((m[0] * p.x + m[1] * p.y + m[2]) / w).toFloat(), ((m[3] * p.x + m[4] * p.y + m[5]) / w).toFloat(),
            )
        }

        private fun isConvex(p: List<ScreenPoint>): Boolean {
            val turns = p.indices.map { i ->
                val (a, b, c) = listOf(p[i], p[(i + 1) % 4], p[(i + 2) % 4])
                (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            }
            return turns.all { it > 50f } || turns.all { it < -50f }
        }

        private fun solve(from: List<ScreenPoint>, width: Float, height: Float): FlatScale? {
            val to = listOf(0f to 0f, width to 0f, width to height, 0f to height)
            val rows = Array(8) { DoubleArray(9) }
            for (i in 0..3) {
                val x = from[i].x.toDouble()
                val y = from[i].y.toDouble()
                val u = to[i].first.toDouble()
                val v = to[i].second.toDouble()
                rows[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                rows[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            for (i in 0..7) {
                val best = (i..7).maxBy { abs(rows[it][i]) }
                if (abs(rows[best][i]) < 1e-12) return null
                rows[i] = rows[best].also { rows[best] = rows[i] }
                for (j in 0..7) if (j != i) {
                    val k = rows[j][i] / rows[i][i]
                    for (c in i..8) rows[j][c] -= k * rows[i][c]
                }
            }
            return FlatScale(DoubleArray(9) { if (it == 8) 1.0 else rows[it][8] / rows[it][it] })
        }

        private fun invert(m: DoubleArray) = doubleArrayOf(
            m[4] * m[8] - m[5] * m[7], m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4],
            m[5] * m[6] - m[3] * m[8], m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
            m[3] * m[7] - m[4] * m[6], m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3],
        )
    }
}

/** One corroded patch. [outline] and [box] are places in the photo. Sizes are in metres. */
class Patch(val outline: List<ScreenPoint>, val box: List<ScreenPoint>, val length: Float, val width: Float, val area: Float)

/** A finger correction. One point is a tap, and more are a stroke of the finger. */
data class PatchEdit(val add: Boolean, val points: List<ScreenPoint>)

/**
 * Finds corroded patches in a photo by colour. Rust is found unaided, and anything else
 * from a tap on it. It sees colour alone, so the outline has to be checked by eye.
 */
class PatchFinder(pixels: IntArray, val width: Int, val height: Int) {
    private val size = width * height
    private val light = FloatArray(size)
    private val red = FloatArray(size)
    private val yellow = FloatArray(size)

    init {
        for (i in 0 until size) {
            val c = pixels[i]
            val r = LINEAR[c shr 16 and 255]
            val g = LINEAR[c shr 8 and 255]
            val b = LINEAR[c and 255]
            val x = curve((0.4124f * r + 0.3576f * g + 0.1805f * b) / 0.9505f)
            val y = curve(0.2126f * r + 0.7152f * g + 0.0722f * b)
            val z = curve((0.0193f * r + 0.1192f * g + 0.9505f * b) / 1.089f)
            light[i] = 116 * y - 16
            red[i] = 500 * (x - y)
            yellow[i] = 200 * (y - z)
        }
        // Takes out the grain of the photo and single bright specks.
        for (channel in listOf(light, red, yellow)) blur(channel)
    }

    /**
     * Marks the corroded pixels. [ignored] is the outline of the card or paper, [spread] runs from
     * -1 for a tighter outline to 1 for a looser one.
     */
    fun find(ignored: List<ScreenPoint>, edits: List<PatchEdit>, spread: Float): BooleanArray {
        val skip = BooleanArray(size)
        if (ignored.size == 4) fillShape(ignored, skip)
        val mask = rust(skip, spread)
        for (edit in edits) {
            val tap = edit.points.singleOrNull()
            when {
                tap == null -> stroke(edit.points) { mask[it] = edit.add }
                edit.add -> like(tap, skip, spread).forEachIndexed { i, on -> if (on) mask[i] = true }
                else -> erase(mask, tap)
            }
        }
        return mask
    }

    /** The patches in [mask], with the largest first. */
    fun patches(mask: BooleanArray, scale: FlatScale): List<Patch> = regions(mask)
        .filter { it.size >= MIN_PIXELS }
        .mapNotNull { measure(it, scale) }
        .sortedByDescending { it.area }

    private fun rust(skip: BooleanArray, spread: Float): BooleanArray {
        // Rust runs from orange to dark brown: redder than bare metal and yellower too.
        val score = FloatArray(size) { i -> if (red[i] < 3f || yellow[i] < 3f) 0f else min(60f, red[i] + 0.5f * yellow[i]) }
        val split = split(score, skip) ?: return BooleanArray(size)
        if (split.high - split.low < 9f) return BooleanArray(size)
        val limit = split.middle - spread * (split.high - split.low) * 0.45f
        val found = tidy(BooleanArray(size) { !skip[it] && score[it] > max(limit, 4f) }, skip)
        val regions = regions(found)
        val smallest = (regions.maxOfOrNull { it.size } ?: 0) * 0.04f
        for (region in regions) if (region.size < max(smallest, MIN_PIXELS.toFloat())) for (i in region) found[i] = false
        return found
    }

    /** What touches [tap] and has about its colour. */
    private fun like(tap: ScreenPoint, skip: BooleanArray, spread: Float): BooleanArray {
        val x = tap.x.toInt().coerceIn(0, width - 1)
        val y = tap.y.toInt().coerceIn(0, height - 1)
        val near = (max(0, y - 2)..min(height - 1, y + 2)).flatMap { row ->
            (max(0, x - 2)..min(width - 1, x + 2)).map { row * width + it }
        }
        val l = near.map { light[it] }.average().toFloat()
        val a = near.map { red[it] }.average().toFloat()
        val b = near.map { yellow[it] }.average().toFloat()
        val far = FloatArray(size) { i ->
            val dl = (light[i] - l) * 0.7f
            min(60f, sqrt(dl * dl + (red[i] - a) * (red[i] - a) + (yellow[i] - b) * (yellow[i] - b)))
        }
        fun within(limit: Float): IntArray {
            val alike = tidy(BooleanArray(size) { !skip[it] && far[it] < limit }, skip)
            val start = near.firstOrNull { alike[it] } ?: return IntArray(0)
            return region(alike, start, BooleanArray(size))
        }
        // The right limit is the one whose outline follows the sharpest change of colour.
        val best = LIMITS.maxBy { edge(within(it), far, skip) }
        val out = BooleanArray(size)
        for (i in within(best * 1.6f.pow(spread))) out[i] = true
        return out
    }

    /** How much further from the tapped colour it is just outside [region] than just inside, on average. */
    private fun edge(region: IntArray, far: FloatArray, skip: BooleanArray): Float {
        val inside = BooleanArray(size)
        for (i in region) inside[i] = true
        var sum = 0f
        var count = 0
        for (i in region) {
            val x = i % width
            val y = i / width
            for (d in 0..3) {
                val dx = if (d == 0) 1 else if (d == 1) -1 else 0
                val dy = if (d == 2) 1 else if (d == 3) -1 else 0
                if (x + 3 * dx !in 0 until width || y + 3 * dy !in 0 until height) continue
                if (x - 3 * dx !in 0 until width || y - 3 * dy !in 0 until height) continue
                val step = dy * width + dx
                if (inside[i + step] || skip[i + 3 * step]) continue
                sum += far[i + 3 * step] - far[i - 3 * step]
                count++
            }
        }
        return if (count < 12) 0f else sum / count
    }

    private class Split(val middle: Float, val low: Float, val high: Float)

    /** Otsu's method: the value from 0 to 60 that best divides the photo into two groups. */
    private fun split(values: FloatArray, skip: BooleanArray): Split? {
        val counts = IntArray(BINS)
        for (i in 0 until size) if (!skip[i]) counts[(values[i] * (BINS - 1) / 60f).toInt()]++
        val total = counts.sum().toDouble()
        val sum = counts.indices.sumOf { it.toDouble() * counts[it] }
        var below = 0.0
        var belowSum = 0.0
        var best = 0.0
        var found: Split? = null
        for (i in 0 until BINS - 1) {
            below += counts[i]
            belowSum += i.toDouble() * counts[i]
            if (below == 0.0 || below == total) continue
            val low = belowSum / below
            val high = (sum - belowSum) / (total - below)
            val between = below * (total - below) * (high - low) * (high - low)
            if (between > best) {
                best = between
                val k = 60f / (BINS - 1)
                // Half way between the groups follows the edge of a patch more closely than the split itself.
                found = Split(((low + high) / 2).toFloat() * k, low.toFloat() * k, high.toFloat() * k)
            }
        }
        return found
    }

    /** Closes thin gaps, drops thin threads and fills holes. */
    private fun tidy(mask: BooleanArray, skip: BooleanArray): BooleanArray {
        val smooth = grow(grow(grow(mask, 2, true), 4, false), 2, true)
        // What cannot be reached from the edge of the photo is a hole, such as the dark middle of a pit.
        val outside = BooleanArray(size)
        val open = BooleanArray(size) { !smooth[it] }
        for (x in 0 until width) {
            for (y in intArrayOf(0, height - 1)) (y * width + x).let { if (open[it] && !outside[it]) region(open, it, outside) }
        }
        for (y in 0 until height) {
            for (x in intArrayOf(0, width - 1)) (y * width + x).let { if (open[it] && !outside[it]) region(open, it, outside) }
        }
        return BooleanArray(size) { !outside[it] && !skip[it] }
    }

    /** Grows the marked part by [by] pixels, or shrinks it. */
    private fun grow(mask: BooleanArray, by: Int, out: Boolean): BooleanArray {
        fun pass(from: BooleanArray, step: Int, along: Int, across: Int, next: Int) = from.copyOf().also { to ->
            for (row in 0 until across) for (k in 0 until along) {
                val i = row * next + k * step
                if (from[i] == out) for (d in max(0, k - by)..min(along - 1, k + by)) to[row * next + d * step] = out
            }
        }
        return pass(pass(mask, 1, width, height, width), width, height, width, 1)
    }

    private fun regions(mask: BooleanArray): List<IntArray> {
        val seen = BooleanArray(size)
        return (0 until size).mapNotNull { if (mask[it] && !seen[it]) region(mask, it, seen) else null }
    }

    /** The marked pixels joined to [start], which are also marked in [seen]. */
    private fun region(mask: BooleanArray, start: Int, seen: BooleanArray): IntArray {
        var list = IntArray(256)
        var count = 0
        fun visit(i: Int) {
            if (!mask[i] || seen[i]) return
            seen[i] = true
            if (count == list.size) list = list.copyOf(count * 2)
            list[count++] = i
        }
        visit(start)
        var next = 0
        while (next < count) {
            val i = list[next++]
            val x = i % width
            if (x > 0) visit(i - 1)
            if (x < width - 1) visit(i + 1)
            if (i >= width) visit(i - width)
            if (i < size - width) visit(i + width)
        }
        return list.copyOf(count)
    }

    private fun erase(mask: BooleanArray, tap: ScreenPoint) {
        val reach = brush.toInt()
        val x = tap.x.toInt()
        val y = tap.y.toInt()
        val near = (max(0, y - reach)..min(height - 1, y + reach)).flatMap { row ->
            (max(0, x - reach)..min(width - 1, x + reach)).map { row * width + it }
        }
        val start = near.filter { mask[it] }.minByOrNull { hypot((it % width - x).toFloat(), (it / width - y).toFloat()) } ?: return
        for (i in region(mask, start, BooleanArray(size))) mask[i] = false
    }

    /** Half the thickness of a finger stroke. */
    val brush get() = max(width, height) * 0.018f

    private fun stroke(points: List<ScreenPoint>, mark: (Int) -> Unit) {
        for ((a, b) in points.zipWithNext()) {
            val steps = (hypot(b.x - a.x, b.y - a.y) / 2).toInt() + 1
            for (s in 0..steps) {
                val x = a.x + (b.x - a.x) * s / steps
                val y = a.y + (b.y - a.y) * s / steps
                for (row in max(0, (y - brush).toInt())..min(height - 1, (y + brush).toInt())) {
                    for (column in max(0, (x - brush).toInt())..min(width - 1, (x + brush).toInt())) {
                        if (hypot(column + 0.5f - x, row + 0.5f - y) <= brush) mark(row * width + column)
                    }
                }
            }
        }
    }

    /** Marks the inside of a card or paper, and a little around it, as its edge blends with what is behind. */
    private fun fillShape(corners: List<ScreenPoint>, mask: BooleanArray) {
        val cx = corners.map { it.x }.average().toFloat()
        val cy = corners.map { it.y }.average().toFloat()
        val wide = corners.map {
            val away = hypot(it.x - cx, it.y - cy).coerceAtLeast(1f)
            ScreenPoint(it.x + (it.x - cx) / away * 5, it.y + (it.y - cy) / away * 5)
        }
        for (y in 0 until height) for (x in 0 until width) {
            val sides = wide.indices.map { i ->
                val a = wide[i]
                val b = wide[(i + 1) % 4]
                (b.x - a.x) * (y + 0.5f - a.y) - (b.y - a.y) * (x + 0.5f - a.x) > 0
            }
            if (sides.all { it } || sides.none { it }) mask[y * width + x] = true
        }
    }

    private fun measure(region: IntArray, scale: FlatScale): Patch? {
        val inside = BooleanArray(size)
        for (i in region) inside[i] = true
        val outline = trace(inside, region.min())
        val hull = hull(outline.map(scale::surface))
        if (hull.size < 3) return null
        var box: List<ScreenPoint>? = null
        var length = 0f
        var breadth = 0f
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            val side = hypot(b.x - a.x, b.y - a.y)
            if (side == 0f) continue
            val ux = (b.x - a.x) / side
            val uy = (b.y - a.y) / side
            val along = hull.map { it.x * ux + it.y * uy }
            val across = hull.map { it.y * ux - it.x * uy }
            val w = along.max() - along.min()
            val h = across.max() - across.min()
            if (box != null && w * h >= length * breadth) continue
            fun corner(s: Float, t: Float) = ScreenPoint(s * ux - t * uy, s * uy + t * ux)
            val corners = listOf(
                corner(along.min(), across.min()), corner(along.max(), across.min()),
                corner(along.max(), across.max()), corner(along.min(), across.max()),
            )
            // The first side is always the long one.
            box = if (w >= h) corners else corners.drop(1) + corners.first()
            length = max(w, h)
            breadth = min(w, h)
        }
        val area = region.sumOf { scale.areaAt(ScreenPoint(it % width + 0.5f, it / width + 0.5f)).toDouble() }.toFloat()
        return Patch(smooth(outline), (box ?: return null).map(scale::photo), length, breadth, area)
    }

    /** Walks round the outer edge of a patch, keeping it on the right, from the corner of its first pixel. */
    private fun trace(inside: BooleanArray, first: Int): List<ScreenPoint> {
        fun marked(x: Int, y: Int) = x in 0 until width && y in 0 until height && inside[y * width + x]
        val startX = first % width
        val startY = first / width
        val points = mutableListOf<ScreenPoint>()
        var x = startX
        var y = startY
        var dx = 1
        var dy = 0
        do {
            points += ScreenPoint(x.toFloat(), y.toFloat())
            x += dx
            y += dy
            // The pixels ahead of this corner, on the left and on the right.
            val leftX = x + (dx + dy - 1) / 2
            val leftY = y + (dy - dx - 1) / 2
            val rightX = x + (dx - dy - 1) / 2
            val rightY = y + (dy + dx - 1) / 2
            if (!marked(rightX, rightY)) {
                dx = -dy.also { dy = dx }
            } else if (marked(leftX, leftY)) {
                dx = dy.also { dy = -dx }
            }
        } while (x != startX || y != startY)
        return points
    }

    /** Takes the steps of the pixels out of a line, for drawing. */
    private fun smooth(points: List<ScreenPoint>): List<ScreenPoint> {
        val n = points.size
        if (n < 12) return points
        return (0 until n step 2).map { i ->
            val near = (-3..3).map { points[(i + it + n) % n] }
            ScreenPoint(near.map { it.x }.average().toFloat(), near.map { it.y }.average().toFloat())
        }
    }

    private fun blur(channel: FloatArray) {
        for ((step, along, across, next) in listOf(listOf(1, width, height, width), listOf(width, height, width, 1))) {
            val line = FloatArray(along)
            for (row in 0 until across) {
                for (k in 0 until along) line[k] = channel[row * next + k * step]
                for (k in 0 until along) {
                    var sum = 0f
                    for (d in -1..1) sum += line[(k + d).coerceIn(0, along - 1)]
                    channel[row * next + k * step] = sum / 3
                }
            }
        }
    }

    companion object {
        /** The longest side of the photo that is searched. */
        const val SIDE = 600
        private const val MIN_PIXELS = 25
        private const val BINS = 121
        private val LIMITS = floatArrayOf(6f, 8f, 10.5f, 14f, 18f, 24f)
        private val LINEAR = FloatArray(256) { i ->
            val v = i / 255f
            if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        }

        private fun curve(t: Float) = if (t > 0.008856f) cbrt(t) else 7.787f * t + 16f / 116

        internal fun hull(points: List<ScreenPoint>): List<ScreenPoint> {
            val sorted = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
            if (sorted.size < 3) return sorted
            fun half(list: List<ScreenPoint>): List<ScreenPoint> {
                val out = mutableListOf<ScreenPoint>()
                for (p in list) {
                    while (out.size >= 2) {
                        val a = out[out.size - 2]
                        val b = out.last()
                        if ((b.x - a.x).toDouble() * (p.y - a.y) - (b.y - a.y).toDouble() * (p.x - a.x) > 0) break
                        out.removeAt(out.lastIndex)
                    }
                    out += p
                }
                return out.dropLast(1)
            }
            return half(sorted) + half(sorted.reversed())
        }
    }
}

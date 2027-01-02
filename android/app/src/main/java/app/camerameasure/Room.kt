package app.camerameasure

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** A position on the floor plan, in metres, seen from above. */
data class Corner(val x: Float, val y: Float) {
    fun distanceTo(other: Corner) = hypot(other.x - x, other.y - y)
}

enum class OpeningKind { DOOR, WINDOW }

/** A door or window. [start] is measured along its wall and [bottom] up from the floor. */
data class Opening(
    val kind: OpeningKind,
    val wall: Int,
    val start: Float,
    val width: Float,
    val bottom: Float,
    val height: Float,
)

data class Room(
    val id: String,
    val name: String,
    val createdAt: Long,
    val corners: List<Corner>,
    val height: Float,
    val openings: List<Opening> = emptyList(),
    val description: String = "",
    /** Walls that a scan did not see, and only worked out from the rest. */
    val guessed: Set<Int> = emptySet(),
) {
    /** Whether the length of a wall is only a guess. */
    fun isUnsure(wall: Int) = Polygon.isUnsure(guessed, wall, corners.size)

    fun wall(index: Int): Pair<Corner, Corner> = corners[index] to corners[(index + 1) % corners.size]
    fun wallLength(index: Int): Float = wall(index).let { (a, b) -> a.distanceTo(b) }

    /** A position along a wall, [distance] metres from its first corner. */
    fun along(wall: Int, distance: Float): Corner {
        val (a, b) = wall(wall)
        val t = distance / a.distanceTo(b)
        return Corner(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }

    val perimeter: Float get() = corners.indices.sumOf { wallLength(it).toDouble() }.toFloat()
    val floorArea: Float get() = abs(Polygon.signedArea(corners))
    val wallArea: Float
        get() = (perimeter * height - openings.sumOf { (it.width * it.height).toDouble() }.toFloat()).coerceAtLeast(0f)
    val volume: Float get() = floorArea * height

    /** Every length made [k] times as long. */
    fun scaled(k: Float) = copy(
        corners = corners.map { Corner(it.x * k, it.y * k) },
        height = height * k,
        openings = openings.map {
            it.copy(start = it.start * k, width = it.width * k, bottom = it.bottom * k, height = it.height * k)
        },
    )

    fun toJson(): String = JSONObject()
        .put("guessed", JSONArray(guessed.sorted()))
        .put("version", 1)
        .put("id", id)
        .put("name", name)
        .put("createdAt", createdAt)
        .put("description", description)
        .put("height", height.toDouble())
        .put("corners", JSONArray(corners.map { JSONArray(listOf(it.x.toDouble(), it.y.toDouble())) }))
        .put(
            "openings",
            JSONArray(
                openings.map {
                    JSONObject()
                        .put("kind", it.kind.name)
                        .put("wall", it.wall)
                        .put("start", it.start.toDouble())
                        .put("width", it.width.toDouble())
                        .put("bottom", it.bottom.toDouble())
                        .put("height", it.height.toDouble())
                },
            ),
        )
        .toString()

    companion object {
        fun fromJson(text: String): Room {
            val json = JSONObject(text)
            val corners = json.getJSONArray("corners")
            val openings = json.getJSONArray("openings")
            return Room(
                id = json.getString("id"),
                name = json.getString("name"),
                createdAt = json.getLong("createdAt"),
                corners = List(corners.length()) { i ->
                    corners.getJSONArray(i).let { Corner(it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) }
                },
                height = json.getDouble("height").toFloat(),
                openings = List(openings.length()) { i ->
                    openings.getJSONObject(i).let {
                        Opening(
                            OpeningKind.valueOf(it.getString("kind")),
                            it.getInt("wall"),
                            it.getDouble("start").toFloat(),
                            it.getDouble("width").toFloat(),
                            it.getDouble("bottom").toFloat(),
                            it.getDouble("height").toFloat(),
                        )
                    }
                },
                // Rooms saved before 1.16 have none.
                description = json.optString("description"),
                // And before 1.24 none of this.
                guessed = json.optJSONArray("guessed")?.let { all -> List(all.length()) { all.getInt(it) }.toSet() }.orEmpty(),
            )
        }
    }
}

object Polygon {
    /** A wall runs up to the walls on either side, so its length is a guess when any of the three is. */
    fun isUnsure(guessed: Set<Int>, wall: Int, count: Int) =
        wall in guessed || (wall + 1) % count in guessed || (wall + count - 1) % count in guessed

    /** Positive when the corners run clockwise as drawn on the plan. */
    fun signedArea(corners: List<Corner>): Float {
        var sum = 0.0
        for (i in corners.indices) {
            val a = corners[i]
            val b = corners[(i + 1) % corners.size]
            sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
        }
        return (sum / 2).toFloat()
    }

    /** True when any two walls that are not neighbours cross. */
    fun crossesItself(corners: List<Corner>): Boolean {
        val n = corners.size
        for (i in 0 until n) for (j in i + 1 until n) {
            if (j == i + 1 || (i == 0 && j == n - 1)) continue
            if (cross(corners[i], corners[(i + 1) % n], corners[j], corners[(j + 1) % n])) return true
        }
        return false
    }

    private fun side(a: Corner, b: Corner, p: Corner) = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)

    private fun cross(a: Corner, b: Corner, c: Corner, d: Corner) =
        side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0
}

/**
 * Builds a room from where the user aims. Corners are marked on the floor, then
 * the ceiling height on any wall, then doors and windows. The height can also be
 * taken early, straight up from the corner just marked. It has no Android or AR
 * code, so all of it can be tested.
 */
class RoomCapture {
    enum class Step { CORNERS, HEIGHT, OPENINGS }

    sealed interface Aim {
        val position: Vec3

        data class Floor(override val position: Vec3, val closes: Boolean) : Aim
        data class Wall(override val position: Vec3, val wall: Int, val along: Float) : Aim

        /** Straight above the corner marked last. */
        data class Up(override val position: Vec3) : Aim
    }

    enum class Placed { YES, NOT_AIMED, TOO_CLOSE, WALLS_CROSS, TOO_SMALL }

    var step = Step.CORNERS
        private set
    var kind = OpeningKind.DOOR
        private set
    var height = 0f
        private set

    /** How many corners there were when the height was taken early, or null when it was not. */
    private var heightAfter: Int? = null

    /** The corner that the early height stands on. */
    val heightCorner: Corner? get() = heightAfter?.let { mutableCorners.getOrNull(it - 1) }
    val corners: List<Corner> get() = mutableCorners
    val openings: List<Opening> get() = mutableOpenings

    /** Square metres of floor. Before the outline is closed, as if it were closed now. Null while the walls cross. */
    val floorArea: Float?
        get() = if (mutableCorners.size < 3 || Polygon.crossesItself(mutableCorners)) null
        else abs(Polygon.signedArea(mutableCorners))
    var openingStart: Aim.Wall? = null
        private set

    private val guessedWalls = mutableSetOf<Int>()

    /** The wall back to the first corner was guessed, and so was that corner. */
    private var guessedClosing = false

    /** Walls that a scan did not see. Taking corners back leaves the rest as unsure as they were. */
    val guessed: Set<Int>
        get() = guessedWalls.filter { it < mutableCorners.size }.toSet() +
            if (guessedClosing) setOf(mutableCorners.lastIndex) else emptySet()

    private val mutableCorners = mutableListOf<Corner>()
    private val mutableOpenings = mutableListOf<Opening>()

    /** [seen] is the nearest thing the phone sees at the centre of the view, if any. */
    fun aim(ray: Ray, seen: Vec3? = null): Aim? = when (step) {
        Step.CORNERS -> aimUp(ray, seen) ?: aimAtFloor(ray, seen)
        Step.HEIGHT, Step.OPENINGS -> aimAtWall(ray)
    }

    private fun aimUp(ray: Ray, seen: Vec3?): Aim.Up? {
        val foot = mutableCorners.lastOrNull()?.let { Vec3(it.x, 0f, it.y) } ?: return null
        // The floor beyond an outward corner can be in plain view.
        if (seen != null && seen.y < FLOOR_SEEN) return null
        val aimed = ray.onUprightThrough(foot) ?: return null
        if (aimed.y < MIN_HEIGHT || aimed.y > MAX_HEIGHT) return null
        if (hypot(aimed.x - foot.x, aimed.z - foot.z) > UPRIGHT_REACH) return null
        return Aim.Up(foot.copy(y = aimed.y))
    }

    private fun aimAtFloor(ray: Ray, seen: Vec3?): Aim.Floor? {
        // Nearly level aim would land far away and swing wildly.
        if (ray.direction.y > -0.05f || ray.origin.y <= 0f) return null
        val hit = ray.at(-ray.origin.y / ray.direction.y)
        if (hypot(hit.x - ray.origin.x, hit.z - ray.origin.z) > MAX_REACH) return null
        // A wall is in the way. Lower things may be furniture in front of a corner, which is fine.
        if (seen != null && seen.y > FURNITURE && ray.origin.distanceTo(seen) < ray.origin.distanceTo(hit)) return null
        val first = mutableCorners.firstOrNull()
        val closes = mutableCorners.size >= 3 && first != null && first.distanceTo(hit.onPlan()) < CLOSE_DISTANCE
        return Aim.Floor(if (closes) Vec3(first!!.x, 0f, first.y) else hit.copy(y = 0f), closes)
    }

    private fun aimAtWall(ray: Ray): Aim.Wall? {
        val locked = openingStart?.wall
        var best: Aim.Wall? = null
        var bestT = Float.MAX_VALUE
        for (i in mutableCorners.indices) {
            if (locked != null && locked != i) continue
            val a = mutableCorners[i]
            val b = mutableCorners[(i + 1) % mutableCorners.size]
            val length = a.distanceTo(b)
            val ux = (b.x - a.x) / length
            val uz = (b.y - a.y) / length
            val facing = -uz * ray.direction.x + ux * ray.direction.z
            if (abs(facing) < 0.05f) continue
            val t = (-uz * (a.x - ray.origin.x) + ux * (a.y - ray.origin.z)) / facing
            if (t <= 0.05f || t >= bestT) continue
            val hit = ray.at(t)
            val along = (hit.x - a.x) * ux + (hit.z - a.y) * uz
            // Once an opening is started, aim past the end of its wall stops at the end.
            if (locked == null && (along < 0f || along > length)) continue
            val held = along.coerceIn(0f, length)
            val top = if (step == Step.OPENINGS) height else MAX_HEIGHT
            bestT = t
            best = Aim.Wall(Vec3(a.x + ux * held, hit.y.coerceIn(0f, top), a.y + uz * held), i, held)
        }
        return best
    }

    fun place(aim: Aim?): Placed = when (aim) {
        null -> Placed.NOT_AIMED
        is Aim.Floor -> if (step == Step.CORNERS) placeCorner(aim) else Placed.NOT_AIMED
        is Aim.Up -> if (step == Step.CORNERS) {
            height = aim.position.y
            heightAfter = mutableCorners.size
            Placed.YES
        } else {
            Placed.NOT_AIMED
        }
        is Aim.Wall -> when (step) {
            Step.CORNERS -> Placed.NOT_AIMED
            Step.HEIGHT -> setHeight(aim.position.y)
            Step.OPENINGS -> placeOpening(aim)
        }
    }

    private fun placeCorner(aim: Aim.Floor): Placed {
        if (aim.closes) return close()
        val corner = aim.position.onPlan()
        if (mutableCorners.any { it.distanceTo(corner) < MIN_WALL }) return Placed.TOO_CLOSE
        mutableCorners += corner
        return Placed.YES
    }

    /** Takes over an outline that was found by scanning, with its height if that was found too. */
    fun adopt(found: List<Corner>, height: Float?, guessed: Set<Int> = emptySet()): Placed {
        if (step != Step.CORNERS || mutableCorners.isNotEmpty()) return Placed.NOT_AIMED
        mutableCorners += found
        guessedWalls += guessed - found.lastIndex
        guessedClosing = found.lastIndex in guessed
        if (height != null) {
            this.height = height
            heightAfter = found.size
        }
        return close().also { if (it != Placed.YES) reset() }
    }

    fun close(): Placed {
        if (step != Step.CORNERS || mutableCorners.size < 3) return Placed.TOO_SMALL
        if (Polygon.crossesItself(mutableCorners)) return Placed.WALLS_CROSS
        if (abs(Polygon.signedArea(mutableCorners)) < MIN_AREA) return Placed.TOO_SMALL
        step = if (heightAfter == null) Step.HEIGHT else Step.OPENINGS
        return Placed.YES
    }

    fun setHeight(metres: Float): Placed {
        if (step != Step.HEIGHT || metres < MIN_HEIGHT || metres > MAX_HEIGHT) return Placed.TOO_SMALL
        height = metres
        step = Step.OPENINGS
        return Placed.YES
    }

    fun choose(kind: OpeningKind) {
        this.kind = kind
        openingStart = null
    }

    /** The door or window being drawn, from its first corner to where the user aims. */
    fun preview(aim: Aim?): Opening? {
        val start = openingStart ?: return null
        val end = aim as? Aim.Wall ?: return null
        val low = min(start.position.y, end.position.y)
        val high = maxOf(start.position.y, end.position.y)
        val bottom = if (kind == OpeningKind.DOOR) 0f else low
        return Opening(kind, start.wall, min(start.along, end.along), abs(end.along - start.along), bottom, high - bottom)
    }

    private fun placeOpening(aim: Aim.Wall): Placed {
        if (openingStart == null) {
            openingStart = aim
            return Placed.YES
        }
        val opening = preview(aim) ?: return Placed.NOT_AIMED
        if (opening.width < MIN_OPENING || opening.height < MIN_OPENING) return Placed.TOO_SMALL
        mutableOpenings += opening
        openingStart = null
        return Placed.YES
    }

    /** Takes back the last thing placed. False when there is nothing left. */
    fun undo(): Boolean {
        when {
            openingStart != null -> openingStart = null
            mutableOpenings.isNotEmpty() -> mutableOpenings.removeAt(mutableOpenings.lastIndex)
            step == Step.OPENINGS && heightAfter != null -> step = Step.CORNERS
            step == Step.OPENINGS -> {
                step = Step.HEIGHT
                height = 0f
            }
            step == Step.HEIGHT -> step = Step.CORNERS
            heightAfter != null && heightAfter == mutableCorners.size -> {
                heightAfter = null
                height = 0f
            }
            mutableCorners.isNotEmpty() -> {
                mutableCorners.removeAt(mutableCorners.lastIndex)
                guessedWalls.removeAll { it >= mutableCorners.size }
                if (mutableCorners.isEmpty()) guessedClosing = false
            }
            else -> return false
        }
        return true
    }

    fun reset() {
        while (undo()) Unit
    }

    fun toRoom(id: String, name: String, createdAt: Long): Room? =
        if (step == Step.OPENINGS) Room(id, name, createdAt, corners.toList(), height, openings.toList(), guessed = guessed) else null

    private fun Vec3.onPlan() = Corner(x, z)

    companion object {
        const val CLOSE_DISTANCE = 0.2f
        const val MIN_WALL = 0.05f
        const val MAX_REACH = 15f
        const val MIN_AREA = 0.05f
        const val MIN_HEIGHT = 0.3f
        const val MAX_HEIGHT = 12f
        const val MIN_OPENING = 0.1f
        private const val UPRIGHT_REACH = 0.2f
        private const val FLOOR_SEEN = 0.15f
        private const val FURNITURE = 1f
    }
}

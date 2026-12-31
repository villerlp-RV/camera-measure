package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState

data class RoomState(
    val step: RoomCapture.Step = RoomCapture.Step.CORNERS,
    val corners: Int = 0,
    val openings: Int = 0,
    val kind: OpeningKind = OpeningKind.DOOR,
    val openingStarted: Boolean = false,
    val aiming: Boolean = false,
    val closes: Boolean = false,
    /** Aiming straight up from the last corner, for the height. */
    val rising: Boolean = false,
    val metres: Float? = null,
    val floorArea: Float? = null,
    val problem: Problem = Problem.STARTING,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            step == RoomCapture.Step.CORNERS -> when {
                corners == 0 -> if (aiming) R.string.room_first_corner else R.string.room_find_floor
                closes -> R.string.room_close
                rising -> R.string.room_rising
                !aiming -> R.string.room_aim_lower
                corners < 3 -> R.string.room_next_corner
                else -> R.string.room_next_or_close
            }
            step == RoomCapture.Step.HEIGHT -> R.string.room_height
            openingStarted -> R.string.room_opening_end
            kind == OpeningKind.DOOR -> R.string.room_door
            else -> R.string.room_window
        }
}

/**
 * Outlines a room. The first corner is anchored to the real floor, and all else
 * is kept relative to it, so the plan stays rigid as ARCore refines its map.
 */
class RoomRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (RoomState) -> Unit,
    private val onRejected: (RoomCapture.Placed) -> Unit,
) : ArRenderer(density, onLabels) {

    private val capture = RoomCapture()
    private var anchor: Anchor? = null
    private var floorHit: FloorHit? = null
    private var aim: RoomCapture.Aim? = null
    private var lastState: RoomState? = null

    fun place() = onNextFrame {
        if (anchor == null) {
            anchor = floorHit?.createAnchor() ?: return@onNextFrame
            capture.place(RoomCapture.Aim.Floor(Vec3(0f, 0f, 0f), closes = false))
            confirmLock()
        } else {
            val result = capture.place(aim)
            if (result == RoomCapture.Placed.YES) confirmLock()
            report(result)
        }
        aim = null
    }

    fun close() = onNextFrame { report(capture.close()) }

    fun enterHeight(metres: Float) = onNextFrame { report(capture.setHeight(metres)) }

    fun choose(kind: OpeningKind) = onNextFrame { capture.choose(kind) }

    fun undo() = onNextFrame {
        capture.undo()
        if (capture.corners.isEmpty()) release()
    }

    /** Hands over the finished room. [onRoom] runs on the GL thread. */
    fun finish(id: String, name: String, createdAt: Long, onRoom: (Room) -> Unit) =
        onNextFrame { capture.toRoom(id, name, createdAt)?.let(onRoom) }

    private fun report(result: RoomCapture.Placed) {
        if (result != RoomCapture.Placed.YES && result != RoomCapture.Placed.NOT_AIMED) onRejected(result)
    }

    private fun release() {
        anchor?.detach()
        anchor = null
    }

    override val isMeasuring get() = true

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (anchor?.trackingState == TrackingState.STOPPED) {
            capture.reset()
            release()
        }
        updateAim(frame, view)
        runActions()
        if (aim == null) updateAim(frame, view)

        val base = anchor?.pose
        val labels = if (base == null) emptyList() else draw(base, view.projector)
        val aiming = if (base == null) floorHit != null else aim != null
        drawAim(aiming)
        publish(aiming, Problem.NONE)
        return labels
    }

    override fun onNotTracking(problem: Problem) = publish(false, problem)

    private fun updateAim(frame: Frame, view: View) {
        val base = anchor?.pose
        val seen = surfaces(frame).firstOrNull()?.hitPose?.position()
        if (base == null) {
            aim = null
            floorHit = findFloor(view.center, seen)
        } else {
            aim = capture.aim(view.center.from(base), seen?.let { base.inverse().apply(it) })
        }
    }

    /**
     * Where the centre meets the floor. ARCore's floor outline usually stops short
     * of the walls, so the floor is treated as reaching all the way to a corner.
     * The lowest surface is the floor; tables and beds are above it.
     */
    private fun findFloor(center: Ray, seen: Vec3?): FloorHit? {
        val floor = session?.getAllTrackables(Plane::class.java)?.filter {
            it.trackingState == TrackingState.TRACKING && it.subsumedBy == null &&
                it.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                it.extentX >= MIN_FLOOR && it.extentZ >= MIN_FLOOR
        }?.minByOrNull { it.centerPose.ty() } ?: return null
        val level = floor.centerPose.ty()
        val aboveFloor = Ray(center.origin.copy(y = center.origin.y - level), center.direction)
        val hit = RoomCapture().aim(aboveFloor, seen?.copy(y = seen.y - level))?.position ?: return null
        return FloorHit(floor, Pose.makeTranslation(hit.x, level, hit.z))
    }

    private class FloorHit(private val floor: Plane, private val pose: Pose) {
        fun createAnchor(): Anchor = floor.createAnchor(pose)
    }

    private fun draw(base: Pose, projector: Projector): List<LineLabel> {
        val labels = mutableListOf<LineLabel>()
        fun line(a: Vec3, b: Vec3, color: FloatArray, label: Boolean, strong: Boolean = false) {
            val line = projector.line(base.apply(a), base.apply(b)) ?: return
            drawLine(line, color)
            if (label) labels += LineLabel(line, a.distanceTo(b), strong)
        }

        val corners = capture.corners
        val step = capture.step
        val closed = step != RoomCapture.Step.CORNERS
        val aim = aim
        for (i in 0 until if (closed) corners.size else corners.size - 1) {
            line(corners[i].up(0f), corners[(i + 1) % corners.size].up(0f), GREEN, label = step != RoomCapture.Step.HEIGHT)
        }
        when (step) {
            RoomCapture.Step.CORNERS -> {
                capture.heightCorner?.let { line(it.up(0f), it.up(capture.height), AMBER, label = true) }
                if (aim != null) {
                    val color = if (aim is RoomCapture.Aim.Up) AMBER else GREEN
                    line(corners.last().up(0f), aim.position, color, label = true, strong = true)
                }
            }
            RoomCapture.Step.HEIGHT ->
                if (aim != null) line(aim.position.copy(y = 0f), aim.position, AMBER, label = true, strong = true)
            RoomCapture.Step.OPENINGS -> {
                for (i in corners.indices) {
                    line(corners[i].up(capture.height), corners[(i + 1) % corners.size].up(capture.height), GREEN, false)
                    line(corners[i].up(0f), corners[i].up(capture.height), GREEN, false)
                }
                capture.openings.forEach { outline(it, corners, ::line, strong = false) }
                capture.preview(aim)?.let { outline(it, corners, ::line, strong = true) }
            }
        }
        corners.forEach { drawPoint(projector, base.apply(it.up(0f))) }
        return labels
    }

    private fun outline(
        opening: Opening,
        corners: List<Corner>,
        line: (Vec3, Vec3, FloatArray, Boolean, Boolean) -> Unit,
        strong: Boolean,
    ) {
        val room = Room("", "", 0, corners, capture.height)
        val left = room.along(opening.wall, opening.start)
        val right = room.along(opening.wall, opening.start + opening.width)
        val top = opening.bottom + opening.height
        line(left.up(top), right.up(top), AMBER, strong, strong)
        line(left.up(opening.bottom), left.up(top), AMBER, strong, strong)
        line(right.up(opening.bottom), right.up(top), AMBER, false, false)
        line(left.up(opening.bottom), right.up(opening.bottom), AMBER, false, false)
    }

    private fun publish(aiming: Boolean, problem: Problem) {
        val aim = aim
        val state = RoomState(
            step = capture.step,
            corners = capture.corners.size,
            openings = capture.openings.size,
            kind = capture.kind,
            openingStarted = capture.openingStart != null,
            aiming = aiming,
            closes = (aim as? RoomCapture.Aim.Floor)?.closes == true,
            rising = aim is RoomCapture.Aim.Up,
            metres = when {
                problem != Problem.NONE || aim == null -> null
                capture.step == RoomCapture.Step.CORNERS ->
                    capture.corners.lastOrNull()?.up(0f)?.distanceTo(aim.position)
                capture.step == RoomCapture.Step.HEIGHT -> aim.position.y
                else -> capture.preview(aim)?.width
            },
            floorArea = capture.floorArea,
            problem = problem,
        )
        if (state == lastState) return
        lastState = state
        onState(state)
    }

    private fun Corner.up(y: Float) = Vec3(x, y, this.y)

    private companion object {
        /** Ignores small stray surfaces, such as reflections below the floor. */
        const val MIN_FLOOR = 0.3f
    }
}

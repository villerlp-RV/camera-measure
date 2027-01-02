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
    val scanning: Boolean = false,
    /** What a scan has found so far. */
    val scan: RoomScan.Result? = null,
    /** Some walls were only guessed, so the floor area is a guess too. */
    val guessed: Boolean = false,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            scanning -> when {
                scan == null -> if (aiming) R.string.scan_start else R.string.room_find_floor
                !scan.seen.all { it } -> R.string.scan_amber
                scan.height == null -> R.string.scan_ceiling
                else -> R.string.scan_done
            }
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

    /** Set while scanning. */
    private var scan: RoomScan? = null

    /** Set by the Stop button, which has to work while tracking is lost too. */
    @Volatile private var dropScan = false
    private var found: RoomScan.Result? = null
    private val eye = ScanEye()
    private var solvedAt = 0L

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

    /** Starts finding the room by itself as the phone is swept around. */
    fun startScan() = onNextFrame {
        if (anchor != null || scan != null) return@onNextFrame
        scan = RoomScan()
        found = null
        eye.reset()
    }

    fun stopScan() {
        dropScan = true
    }

    private fun dropIfAsked() {
        if (!dropScan) return
        dropScan = false
        if (scan == null) return
        scan = null
        found = null
        release()
    }

    /** Ends the scan, and keeps what was found as a room to check and finish. */
    fun finishScan() = onNextFrame {
        if (scan == null) return@onNextFrame
        scan = null
        val room = found
        found = null
        val result = if (room != null) capture.adopt(room.corners, room.height, room.guessed) else RoomCapture.Placed.NOT_AIMED
        if (result == RoomCapture.Placed.YES) confirmLock() else release()
        report(result)
    }

    private fun report(result: RoomCapture.Placed) {
        if (result != RoomCapture.Placed.YES && result != RoomCapture.Placed.NOT_AIMED) onRejected(result)
    }

    private fun release() {
        anchor?.detach()
        anchor = null
    }

    override val isMeasuring get() = true

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        dropIfAsked()
        if (anchor?.trackingState == TrackingState.STOPPED) {
            capture.reset()
            release()
            scan?.reset()
            found = null
            eye.reset()
        }
        if (scan != null) {
            runActions()
            scan?.let { return sweep(it, frame, view) }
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

    override fun onNotTracking(problem: Problem) {
        dropIfAsked()
        publish(false, problem)
    }

    private fun sweep(scan: RoomScan, frame: Frame, view: View): List<LineLabel> {
        aim = null
        val floor = floors().minByOrNull { it.centerPose.ty() }
        val kept = anchor
        // A table or bed can be found before the floor is.
        val isLower = kept != null && floor != null && floor.extentX * floor.extentZ > 1f &&
            floor.centerPose.ty() < kept.pose.ty() - 0.15f
        if (floor != null && (kept == null || isLower)) {
            release()
            scan.reset()
            eye.reset()
            found = null
            val at = floor.centerPose
            anchor = floor.createAnchor(Pose.makeTranslation(at.tx(), at.ty(), at.tz()))
        }
        val base = anchor?.pose
        if (base == null) {
            publish(false, Problem.NONE)
            return emptyList()
        }
        eye.look(frame, base, width, height, scan::see)
        val now = System.nanoTime()
        val planes = session?.getAllTrackables(Plane::class.java).orEmpty()
        if (now - solvedAt > SOLVE_NANOS) {
            solvedAt = now
            found = scan.solve(eye.walls(planes, base), eye.ceilings(planes, base))
        }
        publish(true, Problem.NONE)
        val room = found ?: return emptyList()
        return drawFound(room, base, view.projector)
    }

    /** Green where a wall was really seen, and amber where it is only a guess. */
    private fun drawFound(room: RoomScan.Result, base: Pose, projector: Projector): List<LineLabel> {
        val labels = mutableListOf<LineLabel>()
        for (i in room.corners.indices) {
            val a = room.corners[i]
            val b = room.corners[(i + 1) % room.corners.size]
            val color = if (room.seen[i]) GREEN else AMBER
            projector.line(base.apply(a.up(0f)), base.apply(b.up(0f)))?.let {
                drawLine(it, color)
                if (room.seen[i]) {
                    val unsure = Polygon.isUnsure(room.guessed, i, room.corners.size)
                    labels += LineLabel(it, a.distanceTo(b), false, unsure)
                }
            }
            val top = room.height ?: continue
            drawLine(projector.line(base.apply(a.up(top)), base.apply(b.up(top))), color)
            drawLine(projector.line(base.apply(a.up(0f)), base.apply(a.up(top))), color)
        }
        return labels
    }

    private fun floors() = session?.getAllTrackables(Plane::class.java).orEmpty().filter {
        it.trackingState == TrackingState.TRACKING && it.subsumedBy == null &&
            it.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
            it.extentX >= MIN_FLOOR && it.extentZ >= MIN_FLOOR
    }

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
        val floor = floors().minByOrNull { it.centerPose.ty() } ?: return null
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
        fun line(a: Vec3, b: Vec3, color: FloatArray, label: Boolean, strong: Boolean = false, unsure: Boolean = false) {
            val line = projector.line(base.apply(a), base.apply(b)) ?: return
            drawLine(line, color)
            if (label) labels += LineLabel(line, a.distanceTo(b), strong, unsure)
        }

        fun plain(a: Vec3, b: Vec3, color: FloatArray, label: Boolean, strong: Boolean) = line(a, b, color, label, strong)

        val corners = capture.corners
        val step = capture.step
        val closed = step != RoomCapture.Step.CORNERS
        val aim = aim
        val guessed = capture.guessed
        fun color(wall: Int) = if (wall in guessed) AMBER else GREEN
        for (i in 0 until if (closed) corners.size else corners.size - 1) {
            line(
                corners[i].up(0f), corners[(i + 1) % corners.size].up(0f), color(i),
                label = step != RoomCapture.Step.HEIGHT, unsure = Polygon.isUnsure(guessed, i, corners.size),
            )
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
                    line(corners[i].up(capture.height), corners[(i + 1) % corners.size].up(capture.height), color(i), false)
                    line(corners[i].up(0f), corners[i].up(capture.height), GREEN, false)
                }
                capture.openings.forEach { outline(it, corners, ::plain, strong = false) }
                capture.preview(aim)?.let { outline(it, corners, ::plain, strong = true) }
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
            floorArea = if (scan == null) capture.floorArea else found?.area,
            problem = problem,
            scanning = scan != null,
            scan = found,
            guessed = (if (scan == null) capture.guessed else found?.guessed).orEmpty().isNotEmpty(),
        )
        if (state == lastState) return
        lastState = state
        onState(state)
    }

    private fun Corner.up(y: Float) = Vec3(x, y, this.y)

    private companion object {
        /** Ignores small stray surfaces, such as reflections below the floor. */
        const val MIN_FLOOR = 0.3f
        const val SOLVE_NANOS = 800_000_000L
    }
}

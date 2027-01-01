package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState

data class BoxState(
    val step: BoxCapture.Step = BoxCapture.Step.FIRST,
    val aiming: Boolean = false,
    val metres: Float? = null,
    val size: BoxSize? = null,
    val problem: Problem = Problem.STARTING,
    /** The second corner is aimed behind the first, not beside it. */
    val inLine: Boolean = false,
    /** The back edge is aimed for in front of the object. */
    val inFront: Boolean = false,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            step == BoxCapture.Step.FIRST -> if (aiming) R.string.box_first else R.string.box_find_surface
            step == BoxCapture.Step.WIDTH -> if (inLine) R.string.box_in_line else R.string.box_width
            step == BoxCapture.Step.HEIGHT -> R.string.box_height
            step == BoxCapture.Step.DEPTH -> when {
                aiming -> R.string.box_depth
                inFront -> R.string.box_in_front
                else -> R.string.box_depth_higher
            }
            else -> R.string.box_done
        }
}

/** Measures the width, height and depth of an object standing on a flat surface. */
class BoxRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (BoxState) -> Unit,
    private val onTooSmall: () -> Unit,
) : ArRenderer(density, onLabels) {

    private val capture = BoxCapture()
    private var anchor: Anchor? = null
    private var hit: HitResult? = null
    private var aim: Vec3? = null
    private var lastState: BoxState? = null

    fun place() = onNextFrame {
        if (anchor == null) {
            val found = hit ?: return@onNextFrame
            // Level with the room, whichever way the surface was detected.
            val at = found.hitPose
            anchor = found.trackable.createAnchor(Pose.makeTranslation(at.tx(), at.ty(), at.tz()))
            capture.start()
            confirmLock()
        } else {
            when (capture.place(aim)) {
                BoxCapture.Placed.YES -> confirmLock()
                BoxCapture.Placed.TOO_SMALL -> onTooSmall()
                BoxCapture.Placed.NOT_AIMED -> Unit
            }
        }
        aim = null
    }

    fun undo() = onNextFrame {
        capture.undo()
        if (capture.step == BoxCapture.Step.FIRST) release()
        aim = null
    }

    fun clear() = onNextFrame(::release)

    private fun release() {
        capture.reset()
        anchor?.detach()
        anchor = null
        aim = null
    }

    override val isMeasuring get() = capture.step != BoxCapture.Step.DONE

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (anchor?.trackingState == TrackingState.STOPPED) release()
        updateAim(frame, view)
        runActions()
        if (aim == null) updateAim(frame, view)

        val base = anchor?.pose
        val edges = if (base == null) emptyList() else capture.edges(aim)
        val labels = mutableListOf<LineLabel>()
        if (base != null) {
            for (edge in edges) {
                val line = view.projector.line(base.apply(edge.from), base.apply(edge.to)) ?: continue
                drawLine(line, if (edge.live) AMBER else GREEN)
                if (edge.labelled) labels += LineLabel(line, edge.from.distanceTo(edge.to), edge.live)
            }
            drawPoint(view.projector, base.apply(ORIGIN))
        }
        val aiming = if (base == null) hit != null else aim != null
        if (capture.step != BoxCapture.Step.DONE) drawAim(aiming)

        val live = edges.firstOrNull { it.live }
        val metres = live?.let { it.from.distanceTo(it.to) }
        publish(BoxState(capture.step, aiming, metres, capture.size, Problem.NONE, capture.isInLine, capture.isInFront))
        return labels
    }

    override fun onNotTracking(problem: Problem) =
        publish(BoxState(step = capture.step, size = capture.size, problem = problem))

    private fun updateAim(frame: Frame, view: View) {
        val base = anchor?.pose
        aim = if (base == null) null else capture.aim(view.center.from(base))
        hit = if (base == null) findLevelSurface(frame) else null
    }

    /**
     * The nearest level surface under the centre: the one the object stands on,
     * which may be a table or a truck bed rather than the lowest surface around.
     */
    private fun findLevelSurface(frame: Frame): HitResult? {
        val level = frame.hitTest(width / 2f, height / 2f).filter {
            (it.trackable as? Plane)?.type == Plane.Type.HORIZONTAL_UPWARD_FACING
        }
        return level.firstOrNull { (it.trackable as Plane).isPoseInPolygon(it.hitPose) }
            ?: level.firstOrNull { (it.trackable as Plane).isPoseInExtents(it.hitPose) }
    }

    private fun publish(state: BoxState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }
}

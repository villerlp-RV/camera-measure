package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import kotlin.math.abs

data class DepthState(
    val step: DepthCapture.Step = DepthCapture.Step.SURFACE,
    val aiming: Boolean = false,
    /** How far out from the surface. Below 0 is deeper. */
    val offset: Float? = null,
    val problem: Problem = Problem.STARTING,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            step == DepthCapture.Step.SURFACE -> if (aiming) R.string.depth_surface else R.string.depth_find_surface
            step == DepthCapture.Step.SPOT -> if (aiming) R.string.depth_spot else R.string.depth_find_spot
            offset == null || abs(offset) < DepthCapture.LEVEL -> R.string.depth_done_level
            offset < 0 -> R.string.depth_done_in
            else -> R.string.depth_done_out
        }
}

/** Measures how far a spot is in or out from any flat surface. */
class DepthRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (DepthState) -> Unit,
) : ArRenderer(density, onLabels) {

    private val capture = DepthCapture()
    private var anchor: Anchor? = null

    /** The surface under the centre, with y pointing out of it. */
    private var surface: Pose? = null
    private var aim: Vec3? = null
    private var lastState: DepthState? = null

    fun place() = onNextFrame {
        if (anchor == null) {
            anchor = surface?.let { session?.createAnchor(it) } ?: return@onNextFrame
            capture.start()
            confirmLock()
        } else if (capture.place(aim)) {
            confirmLock()
        }
        aim = null
    }

    fun undo() = onNextFrame {
        capture.undo()
        if (capture.step == DepthCapture.Step.SURFACE) release()
        aim = null
    }

    fun clear() = onNextFrame(::release)

    private fun release() {
        capture.reset()
        anchor?.detach()
        anchor = null
        aim = null
    }

    override val isMeasuring get() = capture.step != DepthCapture.Step.DONE

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (anchor?.trackingState == TrackingState.STOPPED) release()
        updateAim(frame, view)
        runActions()
        if (aim == null) updateAim(frame, view)

        val base = anchor?.pose
        val labels = mutableListOf<LineLabel>()
        if (base != null) {
            for (edge in capture.edges(aim)) {
                val line = view.projector.line(base.apply(edge.from), base.apply(edge.to)) ?: continue
                if (edge.labelled) {
                    drawLine(line, if (edge.live) AMBER else GREEN)
                    labels += LineLabel(line, edge.from.distanceTo(edge.to), true)
                } else {
                    drawLine(line, WHITE, 2f)
                }
                if (edge.labelled && !edge.live) drawPoint(view.projector, base.apply(edge.to))
            }
            drawPoint(view.projector, base.apply(ORIGIN))
        }
        val aiming = if (base == null) surface != null else aim != null
        if (capture.step != DepthCapture.Step.DONE) drawAim(aiming)
        publish(DepthState(capture.step, aiming, capture.offset ?: aim?.y, Problem.NONE))
        return labels
    }

    override fun onNotTracking(problem: Problem) =
        publish(DepthState(capture.step, offset = capture.offset, problem = problem))

    private fun updateAim(frame: Frame, view: View) {
        val base = anchor?.pose
        surface = if (base == null) findFlat(frame, view) else null
        aim = if (base != null && capture.step == DepthCapture.Step.SPOT) findSpot(frame, base) else null
    }

    private fun findFlat(frame: Frame, view: View): Pose? {
        val eye = view.center.origin
        // An edge does not say which way its surface faces.
        val found = findSurface(frame, view)
        val hit = found?.hit ?: return null
        val at = found.pose.position()
        val normal = if (hit.trackable is Plane) {
            val up = hit.hitPose.yAxis.let { Vec3(it[0], it[1], it[2]) }
            if (up.dot(eye - at) < 0) Vec3(-up.x, -up.y, -up.z) else up
        } else {
            // No flat surface found yet, so look at a small patch around the centre.
            val step = width * PATCH
            val spots = (-1..1).flatMap { i ->
                (-1..1).mapNotNull { j ->
                    surfaces(frame, width / 2f + i * step, height / 2f + j * step).firstOrNull()?.hitPose?.position()
                }
            }
            SurfaceFit.normal(spots, eye) ?: return null
        }
        return Pose(at.toArray(), SurfaceFit.rotationTo(normal))
    }

    private fun findSpot(frame: Frame, base: Pose): Vec3? {
        val toSurface = base.inverse()
        val hits = surfaces(frame)
        val spots = hits.map { toSurface.apply(it.hitPose.position()) }
        val index = DepthCapture.seen(
            hits.mapIndexed { i, hit ->
                val source = when (hit.trackable) {
                    is DepthPoint -> Pit.Source.DEPTH
                    is Plane -> Pit.Source.PLANE
                    else -> Pit.Source.POINT
                }
                DepthCapture.Candidate(source, spots[i].y, hit.distance)
            },
        )
        return index?.let(spots::get)
    }

    private fun publish(state: DepthState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }

    private companion object {
        /** How far around the centre to look, as a share of the screen's width. */
        const val PATCH = 0.04f
    }
}

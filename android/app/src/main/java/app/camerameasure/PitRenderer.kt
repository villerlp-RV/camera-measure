package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState

data class PitState(
    val step: PitCapture.Step = PitCapture.Step.CORNER,
    val aiming: Boolean = false,
    val metres: Float? = null,
    val size: PitSize? = null,
    val problem: Problem = Problem.STARTING,
    /** Something is in view, but it is not far enough below ground level. */
    val tooShallow: Boolean = false,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            step == PitCapture.Step.DONE -> if (size?.volume != null) R.string.pit_size_done else R.string.pit_done
            step == PitCapture.Step.BOTTOM && tooShallow -> R.string.pit_too_shallow
            step == PitCapture.Step.BOTTOM -> if (aiming) R.string.pit_bottom else R.string.pit_find_bottom
            step == PitCapture.Step.CORNER -> if (aiming) R.string.pit_ground else R.string.pit_find_ground
            !aiming -> R.string.pit_aim_lower
            step == PitCapture.Step.LENGTH -> R.string.pit_length
            else -> R.string.pit_width
        }
}

/** Measures a pit's rim at ground level, then straight down to the bottom. */
class PitRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (PitState) -> Unit,
    private val onTooSmall: () -> Unit,
) : ArRenderer(density, onLabels) {

    private val capture = PitCapture()
    private var ground: Anchor? = null
    private var groundHit: HitResult? = null
    private var aim: Vec3? = null
    private var tooShallow = false
    private var lastState: PitState? = null

    fun place() = onNextFrame {
        if (ground == null) {
            val found = groundHit ?: return@onNextFrame
            // Level with the world, whichever way the surface was detected.
            val at = found.hitPose
            ground = session?.createAnchor(Pose.makeTranslation(at.tx(), at.ty(), at.tz())) ?: return@onNextFrame
            capture.start()
            confirmLock()
        } else {
            when (capture.place(aim)) {
                PitCapture.Placed.YES -> confirmLock()
                PitCapture.Placed.TOO_SMALL -> onTooSmall()
                PitCapture.Placed.NOT_AIMED -> Unit
            }
        }
        aim = null
    }

    fun depthOnly() = onNextFrame {
        capture.depthOnly()
        aim = null
    }

    fun undo() = onNextFrame {
        capture.undo()
        if (capture.step == PitCapture.Step.CORNER) release()
        aim = null
    }

    fun clear() = onNextFrame(::release)

    private fun release() {
        capture.reset()
        ground?.detach()
        ground = null
        aim = null
    }

    override val isMeasuring get() = capture.step != PitCapture.Step.DONE

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (ground?.trackingState == TrackingState.STOPPED) release()
        updateAim(frame, view)
        runActions()
        if (aim == null) updateAim(frame, view)

        val base = ground?.pose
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
        val aiming = if (base == null) groundHit != null else aim != null
        if (capture.step != PitCapture.Step.DONE) drawAim(aiming)

        val size = capture.size
        val metres = size?.depth ?: edges.firstOrNull { it.live }?.let { it.from.distanceTo(it.to) }
        publish(PitState(capture.step, aiming, metres, size, Problem.NONE, tooShallow))
        return labels
    }

    override fun onNotTracking(problem: Problem) =
        publish(PitState(step = capture.step, metres = capture.size?.depth, size = capture.size, problem = problem))

    private fun updateAim(frame: Frame, view: View) {
        val base = ground?.pose
        tooShallow = false
        groundHit = if (base == null) findSurface(frame) else null
        aim = if (base == null) {
            null
        } else {
            val seen = if (capture.step == PitCapture.Step.BOTTOM) findBottom(frame, base) else null
            capture.aim(view.center.from(base), seen)
        }
    }

    private fun findBottom(frame: Frame, base: Pose): Vec3? {
        val hits = surfaces(frame)
        val index = Pit.bottom(
            base.ty(),
            hits.map {
                val source = when (it.trackable) {
                    is DepthPoint -> Pit.Source.DEPTH
                    is Plane -> Pit.Source.PLANE
                    else -> Pit.Source.POINT
                }
                Pit.Candidate(source, it.hitPose.ty(), it.distance)
            },
        )
        tooShallow = index == null && hits.isNotEmpty()
        if (index == null) return null
        return base.inverse().apply(hits[index].hitPose.position())
    }

    private fun publish(state: PitState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }
}

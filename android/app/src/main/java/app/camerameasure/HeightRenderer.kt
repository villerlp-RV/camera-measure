package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState

data class HeightState(
    val step: HeightCapture.Step = HeightCapture.Step.BASE,
    val aiming: Boolean = false,
    val metres: Float? = null,
    val problem: Problem = Problem.STARTING,
    /** The base looks to be nearer than what is really there. */
    val doubtful: Boolean = false,
    val unsteady: Boolean = false,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            doubtful -> R.string.height_doubtful
            step == HeightCapture.Step.DONE -> R.string.height_done
            step == HeightCapture.Step.TOP -> if (aiming) R.string.height_top else R.string.height_step_back
            aiming -> R.string.height_base
            else -> if (unsteady) R.string.hint_unsteady else R.string.height_find_base
        }
}

/** Measures straight up from a base point that stays locked to the real spot. */
class HeightRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (HeightState) -> Unit,
) : ArRenderer(density, onLabels) {

    private val capture = HeightCapture()
    private val check = BaseCheck()
    private var base: Anchor? = null
    private var hit: Found? = null
    private var aim: HeightCapture.Aim? = null
    private var lastState: HeightState? = null

    fun place() = onNextFrame {
        if (base == null) {
            val at = hit?.pose ?: return@onNextFrame
            // Upright, whichever way the surface faces.
            base = session?.createAnchor(Pose.makeTranslation(at.tx(), at.ty(), at.tz())) ?: return@onNextFrame
            capture.start()
            confirmLock()
        } else if (capture.place(aim)) {
            confirmLock()
        }
        aim = null
    }

    fun undo() = onNextFrame {
        capture.undo()
        if (capture.step == HeightCapture.Step.BASE) release()
        aim = null
    }

    fun clear() = onNextFrame(::release)

    private fun release() {
        capture.reset()
        check.reset()
        base?.detach()
        base = null
        aim = null
    }

    override val isMeasuring get() = capture.step != HeightCapture.Step.DONE

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (base?.trackingState == TrackingState.STOPPED) release()
        updateAim(frame, view)
        runActions()
        if (aim == null) updateAim(frame, view)

        val pose = base?.pose
        val labels = mutableListOf<LineLabel>()
        if (pose != null) {
            val at = pose.position()
            view.projector.point(at)?.let { check.update(view.center.origin.distanceTo(at), distanceSeen(frame, it)) }
            for (edge in capture.edges(aim)) {
                val line = view.projector.line(pose.apply(edge.from), pose.apply(edge.to)) ?: continue
                if (edge.labelled) {
                    drawLine(line)
                    labels += LineLabel(line, edge.from.distanceTo(edge.to), true)
                } else {
                    drawLine(line, WHITE, 2f)
                }
            }
            drawPoint(view.projector, pose.apply(ORIGIN))
            capture.height?.let { drawPoint(view.projector, pose.apply(Vec3(0f, it, 0f))) }
        }
        val aiming = if (pose == null) hit != null else aim != null
        if (capture.step != HeightCapture.Step.DONE) drawAim(aiming)
        publish(HeightState(capture.step, aiming, capture.height ?: aim?.top?.y, Problem.NONE, check.isDoubtful, isUnsteady))
        return labels
    }

    override fun onNotTracking(problem: Problem) =
        publish(HeightState(capture.step, metres = capture.height, problem = problem, doubtful = check.isDoubtful))

    private fun updateAim(frame: Frame, view: View) {
        val pose = base?.pose
        hit = if (pose == null) findSurface(frame, view) else null
        aim = if (pose == null) null else capture.aim(view.center.from(pose))
    }

    private fun publish(state: HeightState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }
}

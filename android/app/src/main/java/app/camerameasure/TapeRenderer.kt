package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState
import kotlin.math.roundToInt

data class TapeState(
    val placed: Int = 0,
    val aiming: Boolean = false,
    val metres: Float? = null,
    val problem: Problem = Problem.STARTING,
    /** What AR makes the finished length now, when it has moved the points enough to matter. */
    val changedTo: Float? = null,
    /** The distance to the surface is still jumping about. */
    val unsteady: Boolean = false,
) {
    val done get() = placed == 2
    val doubtful get() = changedTo != null

    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            done -> if (doubtful) R.string.hint_doubtful else R.string.hint_done
            !aiming && unsteady -> R.string.hint_unsteady
            !aiming -> if (placed == 1) R.string.hint_no_surface_second else R.string.hint_no_surface_first
            placed == 1 -> R.string.hint_second
            else -> R.string.hint_first
        }
}

/**
 * Measures between two points. Each is an ARCore anchor, so it stays locked to
 * the real spot when the phone moves, even out of view.
 */
class TapeRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (TapeState) -> Unit,
) : ArRenderer(density, onLabels) {

    private val anchors = mutableListOf<Anchor>()
    private var hit: Found? = null
    private var locked: LockedLength? = null
    private var lastState: TapeState? = null

    fun placePoint() = onNextFrame {
        if (anchors.size < 2) {
            hit?.createAnchor()?.let {
                anchors += it
                confirmLock()
            }
        }
    }

    /** Takes back the last point. */
    fun undo() = onNextFrame { anchors.removeLastOrNull()?.detach() }

    fun clear() = onNextFrame(::clearAnchors)

    override val isMeasuring get() = anchors.size < 2

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        // ARCore drops an anchor for good only when it can no longer place it.
        if (anchors.any { it.trackingState == TrackingState.STOPPED }) clearAnchors()
        hit = findSurface(frame, view)
        runActions()

        val aim = hit?.pose?.position().takeIf { anchors.size < 2 }
        val start = anchors.getOrNull(0)?.pose?.position()
        val end = anchors.getOrNull(1)?.pose?.position() ?: aim.takeIf { anchors.size == 1 }
        val now = if (start != null && end != null) start.distanceTo(end) else null
        if (anchors.size == 2 && now != null) {
            locked = (locked ?: LockedLength(now)).also { it.update(now) }
        } else {
            locked = null
        }
        val metres = locked?.metres ?: now
        val line = if (start != null && end != null) view.projector.line(start, end) else null

        drawLine(line)
        anchors.forEach { drawPoint(view.projector, it.pose.position()) }
        if (anchors.size < 2) drawAim(aim != null)

        publish(
            TapeState(anchors.size, aim != null, metres, Problem.NONE, changedTo(), isUnsteady),
        )
        return if (line != null && metres != null) listOf(LineLabel(line, metres, true)) else emptyList()
    }

    override fun onNotTracking(problem: Problem) = publish(
        TapeState(anchors.size, metres = locked?.metres, problem = problem, changedTo = changedTo()),
    )

    /** To the nearest millimetre, so that the screen is not redrawn for less. */
    private fun changedTo(): Float? = locked?.takeIf { it.isDoubtful }?.let { (it.recent * 1000).roundToInt() / 1000f }

    private fun clearAnchors() {
        anchors.forEach { it.detach() }
        anchors.clear()
    }

    private fun publish(state: TapeState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }
}

package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException

data class TapeState(
    val placed: Int = 0,
    val aiming: Boolean = false,
    val metres: Float? = null,
    val problem: Problem = Problem.STARTING,
) {
    val done get() = placed == 2

    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            done -> R.string.hint_done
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
    private var hit: HitResult? = null
    private var lastState: TapeState? = null

    fun placePoint() = onNextFrame { if (anchors.size < 2) hit?.let { anchors += it.createAnchor() } }

    fun clear() = onNextFrame(::clearAnchors)

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        // ARCore drops an anchor for good only when it can no longer place it.
        if (anchors.any { it.trackingState == TrackingState.STOPPED }) clearAnchors()
        hit = findSurface(frame)
        runActions()

        val aim = hit?.hitPose?.position().takeIf { anchors.size < 2 }
        val start = anchors.getOrNull(0)?.pose?.position()
        val end = anchors.getOrNull(1)?.pose?.position() ?: aim.takeIf { anchors.size == 1 }
        val metres = if (start != null && end != null) start.distanceTo(end) else null
        val line = if (start != null && end != null) view.projector.line(start, end) else null

        drawLine(line)
        anchors.forEach { drawPoint(view.projector, it.pose.position()) }
        if (anchors.size < 2) drawAim(aim != null)

        publish(TapeState(anchors.size, aim != null, metres, Problem.NONE))
        return if (line != null && metres != null) listOf(LineLabel(line, metres, true)) else emptyList()
    }

    override fun onNotTracking(problem: Problem) = publish(TapeState(placed = anchors.size, problem = problem))

    /**
     * The nearest real surface under the centre. A flat surface wins over raw
     * depth at about the same distance because it is steadier.
     */
    private fun findSurface(frame: Frame): HitResult? {
        val hits = try {
            frame.hitTest(width / 2f, height / 2f).filter { it.isOnSurface() }
        } catch (_: NotYetAvailableException) {
            return null
        }
        val nearest = hits.firstOrNull() ?: return null
        return hits.firstOrNull { it.trackable is Plane && it.distance - nearest.distance < PLANE_MARGIN_METRES }
            ?: nearest
    }

    private fun HitResult.isOnSurface(): Boolean = when (val target = trackable) {
        is Plane -> target.isPoseInPolygon(hitPose)
        is DepthPoint -> true
        is Point -> target.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
        else -> false
    }

    private fun clearAnchors() {
        anchors.forEach { it.detach() }
        anchors.clear()
    }

    private fun publish(state: TapeState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }

    private companion object {
        const val PLANE_MARGIN_METRES = 0.03f
    }
}

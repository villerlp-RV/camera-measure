package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState

data class PitState(
    val placed: Int = 0,
    val aiming: Boolean = false,
    val metres: Float? = null,
    val problem: Problem = Problem.STARTING,
) {
    val done get() = placed == 2

    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            done -> R.string.pit_done
            placed == 1 -> if (aiming) R.string.pit_bottom else R.string.pit_find_bottom
            else -> if (aiming) R.string.pit_ground else R.string.pit_find_ground
        }
}

/** Measures straight down from the ground beside a pit to a spot at the bottom. */
class PitRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (PitState) -> Unit,
) : ArRenderer(density, onLabels) {

    private var ground: Anchor? = null
    private var bottom: Anchor? = null
    private var hit: HitResult? = null
    private var lastState: PitState? = null

    fun place() = onNextFrame {
        val found = hit ?: return@onNextFrame
        if (ground == null) ground = found.createAnchor() else if (bottom == null) bottom = found.createAnchor()
        hit = null
    }

    fun undo() = onNextFrame {
        if (bottom != null) {
            bottom?.detach()
            bottom = null
        } else {
            clearAnchors()
        }
        hit = null
    }

    fun clear() = onNextFrame(::clearAnchors)

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (ground?.trackingState == TrackingState.STOPPED || bottom?.trackingState == TrackingState.STOPPED) clearAnchors()
        hit = find(frame)
        runActions()
        if (hit == null) hit = find(frame)

        val edge = ground?.pose?.position()
        val low = bottom?.pose?.position() ?: hit?.hitPose?.position().takeIf { edge != null }
        val labels = mutableListOf<LineLabel>()
        var depth: Float? = null
        if (edge != null && low != null) {
            // Straight down, however far across the pit the bottom spot is.
            val above = low.copy(y = edge.y)
            depth = edge.y - low.y
            drawLine(view.projector.line(edge, above), WHITE, 2f)
            view.projector.line(above, low)?.let {
                drawLine(it, if (bottom == null) AMBER else GREEN)
                labels += LineLabel(it, depth, true)
            }
        }
        edge?.let { drawPoint(view.projector, it) }
        bottom?.let { drawPoint(view.projector, it.pose.position()) }

        val placed = if (bottom != null) 2 else if (ground != null) 1 else 0
        if (placed < 2) drawAim(hit != null)
        publish(PitState(placed, hit != null, depth, Problem.NONE))
        return labels
    }

    override fun onNotTracking(problem: Problem) =
        publish(PitState(placed = if (bottom != null) 2 else if (ground != null) 1 else 0, problem = problem))

    private fun find(frame: Frame): HitResult? {
        val level = ground?.pose?.ty() ?: return findSurface(frame)
        if (bottom != null) return null
        val hits = surfaces(frame)
        return Pit.bottom(
            level,
            hits.map {
                val source = when (it.trackable) {
                    is DepthPoint -> Pit.Source.DEPTH
                    is Plane -> Pit.Source.PLANE
                    else -> Pit.Source.POINT
                }
                Pit.Candidate(source, it.hitPose.ty(), it.distance)
            },
        )?.let(hits::get)
    }

    private fun clearAnchors() {
        ground?.detach()
        bottom?.detach()
        ground = null
        bottom = null
    }

    private fun publish(state: PitState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }
}

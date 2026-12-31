package app.camerameasure

import kotlin.math.abs

/**
 * ARCore stretches a flat surface, such as a bed or table, past its real edge. The
 * stretched part floats in front of what is really there, so a point lands on it, too
 * near. The phone's own depth sees past it.
 */
object StretchedSurface {
    enum class Verdict { FINE, SEEN_THROUGH, UNCLEAR }

    /**
     * [planes] are the distances to flat surfaces along one line of sight. [depth] is
     * what the phone sees there itself, if it can. SEEN_THROUGH needs another surface to
     * back the depth up, as depth alone can be fooled by glass and gloss.
     */
    fun judge(planes: List<Float>, depth: Float?): Verdict {
        val nearest = planes.minOrNull() ?: return Verdict.FINE
        if (depth == null || depth > MAX_DEPTH || depth < nearest * BEYOND || depth - nearest < MIN_GAP) return Verdict.FINE
        return if (planes.any { agrees(it, depth) }) Verdict.SEEN_THROUGH else Verdict.UNCLEAR
    }

    fun agrees(plane: Float, depth: Float) = abs(plane / depth - 1) < AGREES

    private const val BEYOND = 1.25f
    private const val MIN_GAP = 0.15f
    private const val AGREES = 0.15f

    /** ARCore's depth gets rough further away than this. */
    private const val MAX_DEPTH = 8f
}

/**
 * Goes on looking at a locked base. When the phone keeps seeing something well beyond
 * it, the base was locked too near, and everything measured from it is too small.
 * Seeing something nearer only means that something is in the way.
 */
class BaseCheck {
    private var frames = 0

    /** Once true, it stays so until [reset]. */
    var isDoubtful = false
        private set

    fun reset() {
        frames = 0
        isDoubtful = false
    }

    /** Once a frame. [base] is how far the base is, and [seen] what the phone sees in its place, or null. */
    fun update(base: Float, seen: Float?) {
        frames = if (seen != null && seen > base * BEYOND && seen - base > MIN_GAP) frames + 1 else 0
        if (frames >= FRAMES) isDoubtful = true
    }

    private companion object {
        const val BEYOND = 1.2f
        const val MIN_GAP = 0.15f
        const val FRAMES = 20
    }
}

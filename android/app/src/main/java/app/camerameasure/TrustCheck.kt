package app.camerameasure

import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Spots when AR's idea of the room cannot be trusted, though it says that it is
 * tracking. Each check is separate, as each catches a different failure.
 */
class TrustCheck {
    private var low: Vec3? = null
    private var high = ORIGIN
    private var tiltedSince = 0L
    private val distances = ArrayDeque<Float>()

    /** How far the phone has moved about since AR started, in metres. Turning in place adds little. */
    val moved: Float get() = low?.distanceTo(high) ?: 0f

    /** Degrees between AR's up and the phone's own, or null when the phone cannot tell. */
    var tilt: Float? = null
        private set

    fun reset() {
        low = null
        tiltedSince = 0L
        tilt = null
        distances.clear()
    }

    /** Once a frame. [up] is the way the gravity sensor says is up, in AR's coordinates. */
    fun update(position: Vec3, up: Vec3?, surface: Float?, nanos: Long) {
        val from = low
        if (from == null) {
            low = position
            high = position
        } else {
            low = Vec3(min(from.x, position.x), min(from.y, position.y), min(from.z, position.z))
            high = Vec3(max(high.x, position.x), max(high.y, position.y), max(high.z, position.z))
        }
        tilt = up?.let(::degreesFromUp)
        if ((tilt ?: 0f) <= MAX_TILT) tiltedSince = 0L else if (tiltedSince == 0L) tiltedSince = nanos
        if (surface == null) {
            distances.clear()
        } else {
            distances.addLast(surface)
            if (distances.size > FRAMES) distances.removeFirst()
        }
    }

    /** AR has tipped over. It has to last, as shaking the phone upsets the gravity sensor for a moment. */
    fun isTilted(nanos: Long): Boolean = tiltedSince != 0L && nanos - tiltedSince > TILT_NANOS

    /** The phone judges distance by seeing a spot from two places, further apart for something further away. */
    fun needsStep(surface: Float?): Boolean = surface != null && moved < min(surface * STEP, MAX_STEP)

    /** False while the distance to what is aimed at jumps about, as it does on a plain wall. */
    val isSteady: Boolean get() = distances.isNotEmpty() && distances.max() <= distances.min() * SPREAD

    companion object {
        const val MAX_TILT = 3f
        private const val TILT_NANOS = 500_000_000L
        private const val STEP = 0.05f
        private const val MAX_STEP = 0.4f
        private const val FRAMES = 8
        private const val SPREAD = 1.25f

        fun degreesFromUp(v: Vec3): Float {
            val length = sqrt(v.dot(v))
            return Math.toDegrees(acos((v.y / length).coerceIn(-1f, 1f)).toDouble()).toFloat()
        }
    }
}

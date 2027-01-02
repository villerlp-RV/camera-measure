package app.camerameasure

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.google.ar.core.Anchor
import com.google.ar.core.Camera
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.ImageMetadata
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.MetadataNotFoundException
import com.google.ar.core.exceptions.NotYetAvailableException
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Why no position is available right now. */
enum class Problem(val hint: Int) {
    NONE(0),
    STARTING(R.string.hint_starting),
    TOO_DARK(R.string.hint_too_dark),
    TOO_FAST(R.string.hint_too_fast),
    TOO_PLAIN(R.string.hint_too_plain),
    TOO_CLOSE(R.string.hint_too_close),
    TILTED(R.string.hint_tilted),
    NEEDS_STEP(R.string.hint_needs_step),
    CAMERA_BUSY(R.string.hint_camera_busy),
}

/** A measurement to show just above a line. An [unsure] one is only a guess. */
data class LineLabel(val line: ScreenLine, val metres: Float, val strong: Boolean, val unsure: Boolean = false)

/** What AR is doing, for finding out why a reading is off. */
data class Diagnostics(
    val tracking: String,
    val surfaces: Int,
    val hit: String,
    val metres: Float?,
    val focusMetres: Float?,
    /** From 0, far, to 1, as near as the lens goes. */
    val focusShare: Float?,
    /** Degrees between AR's up and the phone's own. */
    val tilt: Float?,
    val moved: Float,
    val autofocus: Boolean,
    val depth: Boolean,
)

/**
 * Shows the camera image and runs once per camera frame on the GL thread.
 * Subclasses decide what is measured and draw it.
 */
abstract class ArRenderer(protected val density: Float, private val onLabels: (List<LineLabel>) -> Unit) :
    GLSurfaceView.Renderer {

    @Volatile var session: Session? = null
    @Volatile var displayRotation = 0

    /** False when this phone's lens only gives rough focus positions, not distances. */
    @Volatile var focusIsDistance = false

    /** The lens's position at its nearest focus, or null when not known. */
    @Volatile var nearestFocus: Float? = null
    private var closeSince = 0L

    /** What the phone's gravity sensor last gave, or null when it has none. */
    @Volatile var gravity: FloatArray? = null
    private val trust = TrustCheck()
    private val average = AimAverage()

    /** How far the surface under the centre is, and the nearer one when the centre is at its edge. */
    private var nearestMetres: Float? = null
    private var edgeMetres: Float? = null

    /** The furthest thing AR reports under the centre. When AR is unsure, this asks for enough movement. */
    private var furthestMetres: Float? = null

    /** A flat surface and the phone's own depth do not agree about the centre. */
    private var isUnclear = false

    /** Called a few times a second on the GL thread while set. */
    @Volatile var onDiagnostics: ((Diagnostics) -> Unit)? = null
    private var diagnosedAt = 0L
    private var lockedAt = 0L

    private val actions = ConcurrentLinkedQueue<() -> Unit>()
    private var lastLabels: List<LineLabel> = emptyList()
    private var textureSession: Session? = null
    private var geometryChanged = true
    private var lastRotation = -1
    private lateinit var background: CameraBackground
    protected lateinit var shapes: ShapeRenderer
        private set
    protected var width = 1
        private set
    protected var height = 1
        private set

    /** Runs [action] on the GL thread while the next frame is being handled. */
    protected fun onNextFrame(action: () -> Unit) {
        actions += action
    }

    /** False once a measurement is finished, so it stays on screen however close the phone gets. */
    protected abstract val isMeasuring: Boolean

    /** Draws the measurement and returns the labels to show. */
    protected abstract fun onTracking(frame: Frame, view: View): List<LineLabel>
    protected abstract fun onNotTracking(problem: Problem)

    /** The camera for one frame: where things appear, and where the centre points. */
    protected class View(val projector: Projector, val center: Ray)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        background = CameraBackground()
        shapes = ShapeRenderer()
        textureSession = null
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
        geometryChanged = true
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val session = session ?: return

        if (textureSession !== session) {
            session.setCameraTextureName(background.textureId)
            textureSession = session
            geometryChanged = true
            trust.reset()
            average.reset()
        }
        if (geometryChanged || lastRotation != displayRotation) {
            session.setDisplayGeometry(displayRotation, width, height)
            lastRotation = displayRotation
            geometryChanged = false
        }

        val frame = try {
            session.update()
        } catch (_: CameraNotAvailableException) {
            lose(Problem.CAMERA_BUSY)
            return
        }
        if (frame.timestamp == 0L) return

        frame.transformCoordinates2d(
            Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
            background.corners.rewind() as FloatBuffer,
            Coordinates2d.TEXTURE_NORMALIZED,
            background.textureCorners.rewind() as FloatBuffer,
        )
        background.draw()

        val camera = frame.camera
        val tracking = camera.trackingState == TrackingState.TRACKING
        val under = if (tracking) hits(frame, width / 2f, height / 2f) else emptyList()
        isUnclear = judge(under) == StretchedSurface.Verdict.UNCLEAR
        furthestMetres = under.lastOrNull()?.distance
        nearestMetres = if (tracking) surfaces(frame).firstOrNull()?.distance else null
        edgeMetres = if (tracking) EdgeCheck.nearer(nearestMetres, distancesAround(frame)) else null
        if (tracking) {
            val up = gravity?.let { frame.androidSensorPose.rotateVector(it) }?.let { Vec3(it[0], it[1], it[2]) }
            trust.update(camera.pose.position(), up, edgeMetres ?: nearestMetres, frame.timestamp)
        }
        diagnose(session, frame)
        if (!tracking) {
            lose(camera.problem())
            return
        }
        if (isMeasuring && isTooClose(frame)) {
            lose(Problem.TOO_CLOSE)
            return
        }
        if (isMeasuring && trust.isTilted(frame.timestamp)) {
            lose(Problem.TILTED)
            return
        }
        if (isMeasuring && trust.needsStep(edgeMetres ?: furthestMetres)) {
            lose(Problem.NEEDS_STEP)
            return
        }
        shapes.begin(width, height)
        val labels = onTracking(frame, camera.view())
        drawLock()
        shapes.end()
        showLabels(labels)
    }

    protected fun runActions() {
        while (true) (actions.poll() ?: return)()
    }

    private fun lose(problem: Problem) {
        // Taps made while the position is unknown must not land somewhere later.
        actions.clear()
        onNotTracking(problem)
        showLabels(emptyList())
    }

    private fun showLabels(labels: List<LineLabel>) {
        if (labels == lastLabels) return
        lastLabels = labels
        onLabels(labels)
    }

    /** Every real surface under a spot on the screen, the centre unless given, nearest first. */
    protected fun surfaces(frame: Frame, x: Float = width / 2f, y: Float = height / 2f): List<HitResult> {
        val hits = hits(frame, x, y)
        if (judge(hits) != StretchedSurface.Verdict.SEEN_THROUGH) return hits
        val depth = hits.first { it.trackable is DepthPoint }.distance
        return hits.filterNot { it.trackable is Plane && it.distance < depth && !StretchedSurface.agrees(it.distance, depth) }
    }

    /** How far the phone sees at a spot on the screen, by its own depth where it has any. */
    protected fun distanceSeen(frame: Frame, at: ScreenPoint): Float? {
        if (at.x < 0f || at.y < 0f || at.x >= width || at.y >= height) return null
        val hits = hits(frame, at.x, at.y)
        return (hits.firstOrNull { it.trackable is DepthPoint } ?: hits.firstOrNull())?.distance
    }

    private fun hits(frame: Frame, x: Float, y: Float): List<HitResult> = try {
        frame.hitTest(x, y).filter { it.isOnSurface() }
    } catch (_: NotYetAvailableException) {
        emptyList()
    }

    private fun judge(hits: List<HitResult>) = StretchedSurface.judge(
        hits.filter { it.trackable is Plane }.map { it.distance },
        hits.firstOrNull { it.trackable is DepthPoint }?.distance,
    )

    /**
     * The nearest real surface under the centre. A flat surface wins over raw
     * depth at about the same distance because it is steadier. Just off the edge
     * of something, it is the edge and not what lies behind. Null while the
     * distance is still jumping about.
     */
    protected fun findSurface(frame: Frame, view: View): Found? {
        val found = findNow(frame, view)
        if (found == null) {
            average.reset()
            return null
        }
        val steadied = average.add(view.center, found.pose.position())
        if (!trust.isSteady || isUnclear) return null
        // A flat surface is already steady, and its anchor is best tied to it.
        if (found.hit?.trackable is Plane) return found
        return Found(Pose(steadied.toArray(), found.pose.rotationQuaternion), found.hit)
    }

    /** A surface is in view, but how far away it is still jumps about. */
    protected val isUnsteady get() = nearestMetres != null && (!trust.isSteady || isUnclear)

    private fun findNow(frame: Frame, view: View): Found? {
        val hits = surfaces(frame)
        val nearest = hits.firstOrNull()
        edgeMetres?.let { metres ->
            val at = view.center.at(metres)
            return Found(Pose.makeTranslation(at.x, at.y, at.z), null)
        }
        if (nearest == null) return null
        val best = hits.firstOrNull { it.trackable is Plane && it.distance - nearest.distance < PLANE_MARGIN_METRES }
            ?: nearest
        return Found(best.hitPose, best)
    }

    /** A spot to measure from. [hit] is null at an edge. */
    protected class Found(val pose: Pose, val hit: HitResult?)

    protected fun Found.createAnchor(): Anchor? =
        if (hit?.trackable is Plane) hit.createAnchor() else session?.createAnchor(pose)

    /** Distances on opposite sides of the centre, about where the aim ring is drawn. */
    private fun distancesAround(frame: Frame): List<Pair<Float?, Float?>> {
        val far = width * RING
        val near = far * 0.7f
        fun at(x: Float, y: Float) = surfaces(frame, width / 2f + x, height / 2f + y).firstOrNull()?.distance
        return listOf(far to 0f, 0f to far, near to near, near to -near).map { (x, y) -> at(x, y) to at(-x, -y) }
    }

    private fun HitResult.isOnSurface(): Boolean = when (val target = trackable) {
        is Plane -> target.isPoseInPolygon(hitPose)
        is DepthPoint -> true
        is Point -> target.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
        else -> false
    }

    /** Waits a moment before saying so, as the lens passes through near focus while it hunts. */
    private fun isTooClose(frame: Frame): Boolean {
        val now = System.nanoTime()
        val surface = edgeMetres ?: nearestMetres
        val lens = lens(frame)
        val close = CloseCheck.isTooClose(focusMetres(lens), surface) ||
            !focusIsDistance && CloseCheck.isMismatch(CloseCheck.focusShare(lens, nearestFocus), surface)
        if (!close) {
            closeSince = 0L
            return false
        }
        if (closeSince == 0L) closeSince = now
        return now - closeSince > CLOSE_NANOS
    }

    private fun focusMetres(lens: Float?): Float? = if (focusIsDistance) CloseCheck.focusMetres(lens) else null

    /** Where the lens is focused, as the phone reports it. Higher is nearer. */
    private fun lens(frame: Frame): Float? = try {
        frame.imageMetadata.getFloat(ImageMetadata.LENS_FOCUS_DISTANCE)
    } catch (_: NotYetAvailableException) {
        null
    } catch (_: MetadataNotFoundException) {
        null
    }

    /** Shows a short pulse, so it is clear that a tap was taken. */
    protected fun confirmLock() {
        lockedAt = System.nanoTime()
    }

    private fun drawLock() {
        val progress = (System.nanoTime() - lockedAt) / LOCK_NANOS
        if (lockedAt == 0L || progress >= 1f) return
        val radius = (20f + 26f * progress) * density
        shapes.ring(ScreenPoint(width / 2f, height / 2f), radius - 7f * (1f - progress) * density, radius, GREEN)
    }

    private fun diagnose(session: Session, frame: Frame) {
        val report = onDiagnostics ?: return
        val now = System.nanoTime()
        if (now - diagnosedAt < DIAGNOSE_NANOS) return
        diagnosedAt = now
        val camera = frame.camera
        val tracking = camera.trackingState == TrackingState.TRACKING
        val hit = if (tracking) surfaces(frame).firstOrNull() else null
        val config = session.config
        val lens = lens(frame)
        report(
            Diagnostics(
                tracking = if (tracking) "TRACKING" else "${camera.trackingState} ${camera.trackingFailureReason}",
                surfaces = session.getAllTrackables(Plane::class.java)
                    .count { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null },
                hit = when {
                    edgeMetres != null -> "edge"
                    isUnclear -> "unclear"
                    hit == null -> "none"
                    hit.trackable is Plane -> "plane"
                    hit.trackable is DepthPoint -> "depth"
                    else -> "point"
                },
                metres = edgeMetres ?: nearestMetres,
                focusMetres = focusMetres(lens),
                focusShare = CloseCheck.focusShare(lens, nearestFocus),
                tilt = trust.tilt,
                moved = trust.moved,
                autofocus = config.focusMode == Config.FocusMode.AUTO,
                depth = config.depthMode != Config.DepthMode.DISABLED,
            ),
        )
    }

    /** The ring that marks the exact centre of the view. */
    protected fun drawAim(found: Boolean) {
        val center = ScreenPoint(width / 2f, height / 2f)
        val color = if (found) WHITE else FAINT
        shapes.ring(center, 17f * density, 20f * density, color)
        shapes.ring(center, 0f, 2.5f * density, color)
    }

    protected fun drawPoint(projector: Projector, position: Vec3) {
        projector.point(position)?.let {
            shapes.ring(it, 0f, 9f * density, DARK)
            shapes.ring(it, 0f, 7f * density, GREEN)
        }
    }

    protected fun drawLine(line: ScreenLine?, color: FloatArray = GREEN, thickness: Float = 4f) {
        if (line != null) shapes.line(line, thickness * density, color)
    }

    private fun Camera.view(): View {
        val projection = FloatArray(16)
        val view = FloatArray(16)
        val both = FloatArray(16)
        getProjectionMatrix(projection, 0, 0.01f, 100f)
        getViewMatrix(view, 0)
        Matrix.multiplyMM(both, 0, projection, 0, view, 0)

        val inverse = FloatArray(16)
        Matrix.invertM(inverse, 0, both, 0)
        val far = FloatArray(4)
        Matrix.multiplyMV(far, 0, inverse, 0, floatArrayOf(0f, 0f, 1f, 1f), 0)
        val origin = pose.position()
        val target = Vec3(far[0] / far[3], far[1] / far[3], far[2] / far[3])
        val length = origin.distanceTo(target)
        val direction = Vec3(
            (target.x - origin.x) / length,
            (target.y - origin.y) / length,
            (target.z - origin.z) / length,
        )
        return View(Projector(both, width, height), Ray(origin, direction))
    }

    private fun Camera.problem(): Problem = when (trackingFailureReason) {
        TrackingFailureReason.INSUFFICIENT_LIGHT -> Problem.TOO_DARK
        TrackingFailureReason.EXCESSIVE_MOTION -> Problem.TOO_FAST
        TrackingFailureReason.INSUFFICIENT_FEATURES -> Problem.TOO_PLAIN
        TrackingFailureReason.CAMERA_UNAVAILABLE -> Problem.CAMERA_BUSY
        else -> Problem.STARTING
    }

    protected companion object {
        /** As a share of the screen's width. */
        private const val RING = 0.04f
        private const val LOCK_NANOS = 350_000_000f
        private const val CLOSE_NANOS = 400_000_000L
        private const val DIAGNOSE_NANOS = 250_000_000L
        private const val PLANE_MARGIN_METRES = 0.03f
        val GREEN = floatArrayOf(0.29f, 0.87f, 0.5f, 1f)
        val AMBER = floatArrayOf(0.98f, 0.75f, 0.14f, 1f)
        val WHITE = floatArrayOf(1f, 1f, 1f, 1f)
        val FAINT = floatArrayOf(0.6f, 0.6f, 0.65f, 1f)
        val DARK = floatArrayOf(0.05f, 0.05f, 0.09f, 1f)

        fun Pose.position() = Vec3(tx(), ty(), tz())
        fun Vec3.toArray() = floatArrayOf(x, y, z)
        fun Pose.apply(p: Vec3) = transformPoint(p.toArray()).let { Vec3(it[0], it[1], it[2]) }

        /** The same line of sight, seen from [base]. */
        fun Ray.from(base: Pose): Ray {
            val inverse = base.inverse()
            val turned = inverse.rotateVector(direction.toArray())
            return Ray(inverse.apply(origin), Vec3(turned[0], turned[1], turned[2]))
        }
    }
}

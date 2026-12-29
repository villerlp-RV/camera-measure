# Camera Measure: brief for Grok

Camera Measure is a **native Android phone app** (Kotlin, ARCore, OpenGL ES 2). All development is for Android. The older website code at the root of this repository is no longer being developed.

## What it does

- **Measure a length.** Point 1 locks to the real spot. A green line follows from it to the centre of the camera view, with the live distance just above the line. A second tap sets point 2.
- **Measure a room.** Mark each corner on the floor, close the outline, aim at the top of a wall for the height (or type it), then add doors and windows. The app makes a floor plan, a 3D view that turns when dragged, floor area, perimeter, wall area and volume.
- Rooms are saved on the phone. A plan can be shared as a PDF or a picture.
- Units: cm, mm, m, in, ft.

## Design direction

The user wants the kinds of features that room-measuring apps such as AR Plan 3D offer, **without copying them**. Use original code, wording, layout, icons and artwork. Do not take text, images or screen designs from another app.

## How it works

- `ArActivity` handles camera permission, installing ARCore, the session and the labels. `TapeActivity` and `RoomActivity` build on it.
- `ArRenderer` draws the camera image and runs once per frame on the GL thread. `TapeRenderer` and `RoomRenderer` build on it.
- `RoomCapture` (in `Room.kt`) holds all the room logic with no Android or AR code, so it can be tested.
- `PlanDrawing.kt` draws the plan and 3D view for both the screen and the shared sheet.

## Rules

1. Keep `focusMode = AUTO`. ARCore's default is fixed focus, which blurs anything close. This was the user's main complaint.
2. Points are ARCore anchors or are relative to one. Never store a point as a screen position.
3. ARCore objects may only be used on the GL thread. Queue taps with `onNextFrame`.
4. Show no reading and place no point while tracking is lost.
5. Floor corners use the lowest floor surface extended to the walls, because ARCore's floor outline usually stops short of them.
6. A room's shape uses metres: x to the right and y down on the plan, seen from above.
7. Text the user sees goes in `strings.xml`.
8. Give complete files, not fragments.

## Build and test

In `android/`: `./gradlew testDebugUnitTest lintDebug assembleDebug`. The app file is `app/build/outputs/apk/debug/app-debug.apk`. It needs Android 8 or later and a phone that supports ARCore.

## Not checked yet

The room maths, saving, drawing and screen layouts are covered by tests. The camera, tracking and accuracy have **not** been tried on a real phone.

## Not built yet

Automatic room scanning, several rooms in one home plan, moving a corner after saving, side views of walls, material costs, and DWG export.

## Main files

### `android/app/src/main/java/app/camerameasure/ArRenderer.kt`

```kotlin
package app.camerameasure

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.google.ar.core.Camera
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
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
    CAMERA_BUSY(R.string.hint_camera_busy),
}

/** A measurement to show just above a line. */
data class LineLabel(val line: ScreenLine, val metres: Float, val strong: Boolean)

/**
 * Shows the camera image and runs once per camera frame on the GL thread.
 * Subclasses decide what is measured and draw it.
 */
abstract class ArRenderer(protected val density: Float, private val onLabels: (List<LineLabel>) -> Unit) :
    GLSurfaceView.Renderer {

    @Volatile var session: Session? = null
    @Volatile var displayRotation = 0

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
        if (camera.trackingState != TrackingState.TRACKING) {
            lose(camera.problem())
            return
        }
        shapes.begin(width, height)
        val labels = onTracking(frame, camera.view())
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
        val GREEN = floatArrayOf(0.29f, 0.87f, 0.5f, 1f)
        val AMBER = floatArrayOf(0.98f, 0.75f, 0.14f, 1f)
        val WHITE = floatArrayOf(1f, 1f, 1f, 1f)
        val FAINT = floatArrayOf(0.6f, 0.6f, 0.65f, 1f)
        val DARK = floatArrayOf(0.05f, 0.05f, 0.09f, 1f)

        fun Pose.position() = Vec3(tx(), ty(), tz())
    }
}
```

### `android/app/src/main/java/app/camerameasure/TapeRenderer.kt`

```kotlin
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
```

### `android/app/src/main/java/app/camerameasure/RoomRenderer.kt`

```kotlin
package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState

data class RoomState(
    val step: RoomCapture.Step = RoomCapture.Step.CORNERS,
    val corners: Int = 0,
    val openings: Int = 0,
    val kind: OpeningKind = OpeningKind.DOOR,
    val openingStarted: Boolean = false,
    val aiming: Boolean = false,
    val closes: Boolean = false,
    val metres: Float? = null,
    val problem: Problem = Problem.STARTING,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            step == RoomCapture.Step.CORNERS -> when {
                corners == 0 -> if (aiming) R.string.room_first_corner else R.string.room_find_floor
                closes -> R.string.room_close
                !aiming -> R.string.room_aim_floor
                corners < 3 -> R.string.room_next_corner
                else -> R.string.room_next_or_close
            }
            step == RoomCapture.Step.HEIGHT -> R.string.room_height
            openingStarted -> R.string.room_opening_end
            kind == OpeningKind.DOOR -> R.string.room_door
            else -> R.string.room_window
        }
}

/**
 * Outlines a room. The first corner is anchored to the real floor, and all else
 * is kept relative to it, so the plan stays rigid as ARCore refines its map.
 */
class RoomRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (RoomState) -> Unit,
    private val onRejected: (RoomCapture.Placed) -> Unit,
) : ArRenderer(density, onLabels) {

    private val capture = RoomCapture()
    private var anchor: Anchor? = null
    private var floorHit: FloorHit? = null
    private var aim: RoomCapture.Aim? = null
    private var lastState: RoomState? = null

    fun place() = onNextFrame {
        if (anchor == null) {
            anchor = floorHit?.createAnchor() ?: return@onNextFrame
            capture.place(RoomCapture.Aim.Floor(Vec3(0f, 0f, 0f), closes = false))
        } else {
            report(capture.place(aim))
        }
        aim = null
    }

    fun close() = onNextFrame { report(capture.close()) }

    fun enterHeight(metres: Float) = onNextFrame { report(capture.setHeight(metres)) }

    fun choose(kind: OpeningKind) = onNextFrame { capture.choose(kind) }

    fun undo() = onNextFrame {
        capture.undo()
        if (capture.corners.isEmpty()) release()
    }

    /** Hands over the finished room. [onRoom] runs on the GL thread. */
    fun finish(id: String, name: String, createdAt: Long, onRoom: (Room) -> Unit) =
        onNextFrame { capture.toRoom(id, name, createdAt)?.let(onRoom) }

    private fun report(result: RoomCapture.Placed) {
        if (result != RoomCapture.Placed.YES && result != RoomCapture.Placed.NOT_AIMED) onRejected(result)
    }

    private fun release() {
        anchor?.detach()
        anchor = null
    }

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (anchor?.trackingState == TrackingState.STOPPED) {
            capture.reset()
            release()
        }
        updateAim(view)
        runActions()
        if (aim == null) updateAim(view)

        val base = anchor?.pose
        val labels = if (base == null) emptyList() else draw(base, view.projector)
        val aiming = if (base == null) floorHit != null else aim != null
        drawAim(aiming)
        publish(aiming, Problem.NONE)
        return labels
    }

    override fun onNotTracking(problem: Problem) = publish(false, problem)

    private fun updateAim(view: View) {
        val base = anchor?.pose
        if (base == null) {
            aim = null
            floorHit = findFloor(view.center)
        } else {
            val inverse = base.inverse()
            val direction = inverse.rotateVector(view.center.direction.toArray())
            aim = capture.aim(Ray(inverse.apply(view.center.origin), Vec3(direction[0], direction[1], direction[2])))
        }
    }

    /**
     * Where the centre meets the floor. ARCore's floor outline usually stops short
     * of the walls, so the floor is treated as reaching all the way to a corner.
     * The lowest surface is the floor; tables and beds are above it.
     */
    private fun findFloor(center: Ray): FloorHit? {
        val floor = session?.getAllTrackables(Plane::class.java)?.filter {
            it.trackingState == TrackingState.TRACKING && it.subsumedBy == null &&
                it.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                it.extentX >= MIN_FLOOR && it.extentZ >= MIN_FLOOR
        }?.minByOrNull { it.centerPose.ty() } ?: return null
        val level = floor.centerPose.ty()
        val aboveFloor = Ray(center.origin.copy(y = center.origin.y - level), center.direction)
        val hit = RoomCapture().aim(aboveFloor)?.position ?: return null
        return FloorHit(floor, Pose.makeTranslation(hit.x, level, hit.z))
    }

    private class FloorHit(private val floor: Plane, private val pose: Pose) {
        fun createAnchor(): Anchor = floor.createAnchor(pose)
    }

    private fun draw(base: Pose, projector: Projector): List<LineLabel> {
        val labels = mutableListOf<LineLabel>()
        fun line(a: Vec3, b: Vec3, color: FloatArray, label: Boolean, strong: Boolean = false) {
            val line = projector.line(base.apply(a), base.apply(b)) ?: return
            drawLine(line, color)
            if (label) labels += LineLabel(line, a.distanceTo(b), strong)
        }

        val corners = capture.corners
        val step = capture.step
        val closed = step != RoomCapture.Step.CORNERS
        val aim = aim
        for (i in 0 until if (closed) corners.size else corners.size - 1) {
            line(corners[i].up(0f), corners[(i + 1) % corners.size].up(0f), GREEN, label = step != RoomCapture.Step.HEIGHT)
        }
        when (step) {
            RoomCapture.Step.CORNERS ->
                if (aim != null) line(corners.last().up(0f), aim.position, GREEN, label = true, strong = true)
            RoomCapture.Step.HEIGHT ->
                if (aim != null) line(aim.position.copy(y = 0f), aim.position, AMBER, label = true, strong = true)
            RoomCapture.Step.OPENINGS -> {
                for (i in corners.indices) {
                    line(corners[i].up(capture.height), corners[(i + 1) % corners.size].up(capture.height), GREEN, false)
                    line(corners[i].up(0f), corners[i].up(capture.height), GREEN, false)
                }
                capture.openings.forEach { outline(it, corners, ::line, strong = false) }
                capture.preview(aim)?.let { outline(it, corners, ::line, strong = true) }
            }
        }
        corners.forEach { drawPoint(projector, base.apply(it.up(0f))) }
        return labels
    }

    private fun outline(
        opening: Opening,
        corners: List<Corner>,
        line: (Vec3, Vec3, FloatArray, Boolean, Boolean) -> Unit,
        strong: Boolean,
    ) {
        val room = Room("", "", 0, corners, capture.height)
        val left = room.along(opening.wall, opening.start)
        val right = room.along(opening.wall, opening.start + opening.width)
        val top = opening.bottom + opening.height
        line(left.up(top), right.up(top), AMBER, strong, strong)
        line(left.up(opening.bottom), left.up(top), AMBER, strong, strong)
        line(right.up(opening.bottom), right.up(top), AMBER, false, false)
        line(left.up(opening.bottom), right.up(opening.bottom), AMBER, false, false)
    }

    private fun publish(aiming: Boolean, problem: Problem) {
        val aim = aim
        val state = RoomState(
            step = capture.step,
            corners = capture.corners.size,
            openings = capture.openings.size,
            kind = capture.kind,
            openingStarted = capture.openingStart != null,
            aiming = aiming,
            closes = (aim as? RoomCapture.Aim.Floor)?.closes == true,
            metres = when {
                problem != Problem.NONE || aim == null -> null
                capture.step == RoomCapture.Step.CORNERS ->
                    capture.corners.lastOrNull()?.up(0f)?.distanceTo(aim.position)
                capture.step == RoomCapture.Step.HEIGHT -> aim.position.y
                else -> capture.preview(aim)?.width
            },
            problem = problem,
        )
        if (state == lastState) return
        lastState = state
        onState(state)
    }

    private fun Corner.up(y: Float) = Vec3(x, y, this.y)
    private fun Vec3.toArray() = floatArrayOf(x, y, z)
    private fun Pose.apply(p: Vec3) = transformPoint(p.toArray()).let { Vec3(it[0], it[1], it[2]) }

    private companion object {
        /** Ignores small stray surfaces, such as reflections below the floor. */
        const val MIN_FLOOR = 0.3f
    }
}
```

### `android/app/src/main/java/app/camerameasure/ArActivity.kt`

```kotlin
package app.camerameasure

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import app.camerameasure.databinding.ActivityArBinding
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException

/** The length unit chosen last, shared by every screen. */
object UnitSetting {
    private const val KEY = "unit"
    private fun preferences(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun get(context: Context) = LengthUnit.named(preferences(context).getString(KEY, null), LengthUnit.CM)
    fun next(context: Context): LengthUnit =
        get(context).next().also { unit -> preferences(context).edit { putString(KEY, unit.name) } }
}

fun ComponentActivity.fillScreen(padded: View) {
    enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
    ViewCompat.setOnApplyWindowInsetsListener(padded) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
        )
        view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
}

/** Camera permission, the ARCore session and the labels that follow lines. */
abstract class ArActivity : ComponentActivity() {

    protected lateinit var binding: ActivityArBinding
        private set
    protected abstract val renderer: ArRenderer
    protected var unit = LengthUnit.CM
        private set

    private var session: Session? = null
    private var installRequested = false
    private var permissionAsked = false
    private var labels: List<LineLabel> = emptyList()
    private val labelViews = mutableListOf<TextView>()

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* onResume follows */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityArBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.controls)
        unit = UnitSetting.get(this)

        binding.surface.apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnClickListener { onAimTapped() }
        }
        binding.back.setOnClickListener { finish() }
        binding.units.setOnClickListener {
            unit = UnitSetting.next(this)
            showState()
            layoutLabels()
        }
    }

    protected abstract fun onAimTapped()
    abstract fun showState()

    protected fun showReading(metres: Float?) {
        binding.reading.text = metres?.let(unit::value) ?: getString(R.string.no_reading)
        binding.readingUnit.text = unit.label
    }

    protected fun tick() {
        binding.root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (!permissionAsked) {
                permissionAsked = true
                permission.launch(Manifest.permission.CAMERA)
            } else {
                showMessage(R.string.error_permission, R.string.open_settings) {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                    )
                }
            }
            return
        }
        val session = session ?: createSession() ?: return
        try {
            session.resume()
        } catch (_: CameraNotAvailableException) {
            showMessage(R.string.hint_camera_busy, R.string.try_again) { recreate() }
            return
        }
        binding.message.isVisible = false
        @Suppress("DEPRECATION")
        renderer.displayRotation = windowManager.defaultDisplay.rotation
        renderer.session = session
        binding.surface.onResume()
    }

    override fun onPause() {
        super.onPause()
        // The drawing thread must stop before the session does.
        binding.surface.onPause()
        session?.pause()
    }

    override fun onDestroy() {
        renderer.session = null
        session?.close()
        session = null
        super.onDestroy()
    }

    private fun createSession(): Session? {
        try {
            if (ArCoreApk.getInstance().requestInstall(this, !installRequested) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                // Google Play opens, and onResume runs again afterwards.
                installRequested = true
                return null
            }
            val created = Session(this)
            created.configure(
                Config(created).apply {
                    // ARCore keeps focus fixed unless told otherwise, which blurs anything close.
                    focusMode = Config.FocusMode.AUTO
                    updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    lightEstimationMode = Config.LightEstimationMode.DISABLED
                    if (created.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                        depthMode = Config.DepthMode.AUTOMATIC
                    }
                },
            )
            session = created
            return created
        } catch (_: UnavailableDeviceNotCompatibleException) {
            showMessage(R.string.error_unsupported, null) {}
        } catch (_: UnavailableUserDeclinedInstallationException) {
            showMessage(R.string.error_declined, R.string.try_again) {
                installRequested = false
                recreate()
            }
        } catch (_: UnavailableException) {
            showMessage(R.string.error_start, R.string.try_again) { recreate() }
        }
        return null
    }

    fun showLabels(labels: List<LineLabel>) {
        this.labels = labels
        layoutLabels()
    }

    /** Keeps each measurement just above its line. */
    private fun layoutLabels() {
        while (labelViews.size < labels.size) {
            val view = layoutInflater.inflate(R.layout.line_label, binding.labels, false) as TextView
            binding.labels.addView(view)
            labelViews += view
        }
        val density = resources.displayMetrics.density
        val margin = 8 * density
        val area = LabelArea(
            margin,
            binding.top.bottom + margin,
            binding.root.width - margin,
            binding.panel.top - margin,
        )
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        labelViews.forEachIndexed { i, view ->
            val label = labels.getOrNull(i)
            if (label == null) {
                view.visibility = View.INVISIBLE
                return@forEachIndexed
            }
            view.text = unit.format(label.metres)
            view.textSize = if (label.strong) 24f else 15f
            view.measure(unspecified, unspecified)
            val w = view.measuredWidth.toFloat()
            val h = view.measuredHeight.toFloat()
            val center = LabelPlacement.above(label.line, w, h, 12 * density, area)
            if (center == null) {
                view.visibility = View.INVISIBLE
                return@forEachIndexed
            }
            view.visibility = View.VISIBLE
            view.translationX = center.x - w / 2f
            view.translationY = center.y - h / 2f
        }
    }

    private fun showMessage(text: Int, action: Int?, onAction: () -> Unit) {
        binding.message.isVisible = true
        binding.messageText.setText(text)
        binding.messageAction.isVisible = action != null
        if (action != null) binding.messageAction.setText(action)
        binding.messageAction.setOnClickListener { onAction() }
    }
}
```

### `android/app/src/main/java/app/camerameasure/TapeActivity.kt`

```kotlin
package app.camerameasure

import android.os.Bundle
import androidx.core.view.isVisible

/** Measures the length between two points. */
class TapeActivity : ArActivity() {
    override val renderer by lazy {
        TapeRenderer(
            resources.displayMetrics.density,
            onLabels = { runOnUiThread { showLabels(it) } },
            onState = {
                runOnUiThread {
                    state = it
                    showState()
                }
            },
        )
    }
    internal var state = TapeState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener { if (state.done) renderer.clear() else onAimTapped() }
        binding.secondary.setText(R.string.redo)
        binding.secondary.setOnClickListener { renderer.clear() }
        showState()
    }

    override fun onAimTapped() {
        if (!state.aiming || state.done) return
        tick()
        renderer.placePoint()
    }

    override fun showState() {
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.secondary.isVisible = state.placed == 1
        binding.primary.isEnabled = state.done || state.aiming
        binding.primary.setText(
            when (state.placed) {
                0 -> R.string.set_point_1
                1 -> R.string.set_point_2
                else -> R.string.new_measurement
            },
        )
    }
}
```

### `android/app/src/main/java/app/camerameasure/RoomActivity.kt`

```kotlin
package app.camerameasure

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import java.io.IOException
import java.util.UUID

/** Walks through marking a room's corners, height, doors and windows. */
class RoomActivity : ArActivity() {
    override val renderer by lazy {
        RoomRenderer(
            resources.displayMetrics.density,
            onLabels = { runOnUiThread { showLabels(it) } },
            onState = {
                runOnUiThread {
                    state = it
                    showState()
                }
            },
            onRejected = { runOnUiThread { explain(it) } },
        )
    }
    internal var state = RoomState()

    private val confirmExit = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = askToLeave()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, confirmExit)
        binding.back.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.primary.setOnClickListener { onAimTapped() }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        binding.extra.setOnClickListener {
            when (state.step) {
                RoomCapture.Step.CORNERS -> renderer.close()
                RoomCapture.Step.HEIGHT -> askForHeight()
                RoomCapture.Step.OPENINGS -> save()
            }
        }
        binding.door.setOnClickListener { renderer.choose(OpeningKind.DOOR) }
        binding.window.setOnClickListener { renderer.choose(OpeningKind.WINDOW) }
        showState()
    }

    override fun onAimTapped() {
        if (!state.aiming) return
        tick()
        renderer.place()
    }

    override fun showState() {
        val step = state.step
        val openings = step == RoomCapture.Step.OPENINGS
        confirmExit.isEnabled = state.corners > 0
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.secondary.isVisible = state.corners > 0
        binding.primary.isEnabled = state.aiming
        binding.primary.setText(
            when {
                step == RoomCapture.Step.CORNERS -> if (state.closes) R.string.close_room else R.string.add_corner
                step == RoomCapture.Step.HEIGHT -> R.string.set_height
                state.openingStarted -> R.string.set_second_corner
                else -> R.string.set_first_corner
            },
        )
        binding.extra.isVisible = when (step) {
            RoomCapture.Step.CORNERS -> state.corners >= 3 && !state.closes
            else -> !state.openingStarted
        }
        binding.extra.setText(
            when (step) {
                RoomCapture.Step.CORNERS -> R.string.close_room
                RoomCapture.Step.HEIGHT -> R.string.type_height
                RoomCapture.Step.OPENINGS -> R.string.save_room
            },
        )
        binding.kinds.isVisible = openings
        binding.door.isSelected = state.kind == OpeningKind.DOOR
        binding.window.isSelected = state.kind == OpeningKind.WINDOW
    }

    private fun explain(result: RoomCapture.Placed) {
        val text = when (result) {
            RoomCapture.Placed.TOO_CLOSE -> R.string.reject_too_close
            RoomCapture.Placed.WALLS_CROSS -> R.string.reject_walls_cross
            else -> R.string.reject_too_small
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun askForHeight() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = getString(R.string.height_in, unit.label)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.type_height)
            .setView(input)
            .setPositiveButton(R.string.set_height) { _, _ ->
                val value = input.text.toString().replace(',', '.').toFloatOrNull()
                if (value == null) explain(RoomCapture.Placed.TOO_SMALL) else renderer.enterHeight(unit.toMetres(value))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun askToLeave() {
        AlertDialog.Builder(this)
            .setTitle(R.string.leave_title)
            .setMessage(R.string.leave_message)
            .setPositiveButton(R.string.leave) { _, _ -> finish() }
            .setNegativeButton(R.string.keep_measuring, null)
            .show()
    }

    private fun save() {
        val store = RoomStore(this)
        val name = getString(R.string.room_number, store.all().size + 1)
        renderer.finish(UUID.randomUUID().toString(), name, System.currentTimeMillis()) { room ->
            runOnUiThread {
                try {
                    store.save(room)
                    startActivity(Intent(this, PlanActivity::class.java).putExtra(PlanActivity.EXTRA_ROOM, room.id))
                    finish()
                } catch (_: IOException) {
                    Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
```

### `android/app/src/main/java/app/camerameasure/Room.kt`

```kotlin
package app.camerameasure

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** A position on the floor plan, in metres, seen from above. */
data class Corner(val x: Float, val y: Float) {
    fun distanceTo(other: Corner) = hypot(other.x - x, other.y - y)
}

enum class OpeningKind { DOOR, WINDOW }

/** A door or window. [start] is measured along its wall and [bottom] up from the floor. */
data class Opening(
    val kind: OpeningKind,
    val wall: Int,
    val start: Float,
    val width: Float,
    val bottom: Float,
    val height: Float,
)

data class Room(
    val id: String,
    val name: String,
    val createdAt: Long,
    val corners: List<Corner>,
    val height: Float,
    val openings: List<Opening> = emptyList(),
) {
    fun wall(index: Int): Pair<Corner, Corner> = corners[index] to corners[(index + 1) % corners.size]
    fun wallLength(index: Int): Float = wall(index).let { (a, b) -> a.distanceTo(b) }

    /** A position along a wall, [distance] metres from its first corner. */
    fun along(wall: Int, distance: Float): Corner {
        val (a, b) = wall(wall)
        val t = distance / a.distanceTo(b)
        return Corner(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }

    val perimeter: Float get() = corners.indices.sumOf { wallLength(it).toDouble() }.toFloat()
    val floorArea: Float get() = abs(Polygon.signedArea(corners))
    val wallArea: Float
        get() = (perimeter * height - openings.sumOf { (it.width * it.height).toDouble() }.toFloat()).coerceAtLeast(0f)
    val volume: Float get() = floorArea * height

    fun toJson(): String = JSONObject()
        .put("version", 1)
        .put("id", id)
        .put("name", name)
        .put("createdAt", createdAt)
        .put("height", height.toDouble())
        .put("corners", JSONArray(corners.map { JSONArray(listOf(it.x.toDouble(), it.y.toDouble())) }))
        .put(
            "openings",
            JSONArray(
                openings.map {
                    JSONObject()
                        .put("kind", it.kind.name)
                        .put("wall", it.wall)
                        .put("start", it.start.toDouble())
                        .put("width", it.width.toDouble())
                        .put("bottom", it.bottom.toDouble())
                        .put("height", it.height.toDouble())
                },
            ),
        )
        .toString()

    companion object {
        fun fromJson(text: String): Room {
            val json = JSONObject(text)
            val corners = json.getJSONArray("corners")
            val openings = json.getJSONArray("openings")
            return Room(
                id = json.getString("id"),
                name = json.getString("name"),
                createdAt = json.getLong("createdAt"),
                corners = List(corners.length()) { i ->
                    corners.getJSONArray(i).let { Corner(it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) }
                },
                height = json.getDouble("height").toFloat(),
                openings = List(openings.length()) { i ->
                    openings.getJSONObject(i).let {
                        Opening(
                            OpeningKind.valueOf(it.getString("kind")),
                            it.getInt("wall"),
                            it.getDouble("start").toFloat(),
                            it.getDouble("width").toFloat(),
                            it.getDouble("bottom").toFloat(),
                            it.getDouble("height").toFloat(),
                        )
                    }
                },
            )
        }
    }
}

object Polygon {
    /** Positive when the corners run clockwise as drawn on the plan. */
    fun signedArea(corners: List<Corner>): Float {
        var sum = 0.0
        for (i in corners.indices) {
            val a = corners[i]
            val b = corners[(i + 1) % corners.size]
            sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
        }
        return (sum / 2).toFloat()
    }

    /** True when any two walls that are not neighbours cross. */
    fun crossesItself(corners: List<Corner>): Boolean {
        val n = corners.size
        for (i in 0 until n) for (j in i + 1 until n) {
            if (j == i + 1 || (i == 0 && j == n - 1)) continue
            if (cross(corners[i], corners[(i + 1) % n], corners[j], corners[(j + 1) % n])) return true
        }
        return false
    }

    private fun side(a: Corner, b: Corner, p: Corner) = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)

    private fun cross(a: Corner, b: Corner, c: Corner, d: Corner) =
        side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0
}

/** A line of sight in room coordinates: y is up and the floor is y = 0. */
data class Ray(val origin: Vec3, val direction: Vec3) {
    fun at(t: Float) = Vec3(origin.x + direction.x * t, origin.y + direction.y * t, origin.z + direction.z * t)
}

/**
 * Builds a room from where the user aims. Corners are marked on the floor, then
 * the ceiling height on any wall, then doors and windows. It has no Android or
 * AR code, so all of it can be tested.
 */
class RoomCapture {
    enum class Step { CORNERS, HEIGHT, OPENINGS }

    sealed interface Aim {
        val position: Vec3

        data class Floor(override val position: Vec3, val closes: Boolean) : Aim
        data class Wall(override val position: Vec3, val wall: Int, val along: Float) : Aim
    }

    enum class Placed { YES, NOT_AIMED, TOO_CLOSE, WALLS_CROSS, TOO_SMALL }

    var step = Step.CORNERS
        private set
    var kind = OpeningKind.DOOR
        private set
    var height = 0f
        private set
    val corners: List<Corner> get() = mutableCorners
    val openings: List<Opening> get() = mutableOpenings
    var openingStart: Aim.Wall? = null
        private set

    private val mutableCorners = mutableListOf<Corner>()
    private val mutableOpenings = mutableListOf<Opening>()

    fun aim(ray: Ray): Aim? = when (step) {
        Step.CORNERS -> aimAtFloor(ray)
        Step.HEIGHT, Step.OPENINGS -> aimAtWall(ray)
    }

    private fun aimAtFloor(ray: Ray): Aim.Floor? {
        // Nearly level aim would land far away and swing wildly.
        if (ray.direction.y > -0.05f || ray.origin.y <= 0f) return null
        val hit = ray.at(-ray.origin.y / ray.direction.y)
        if (hypot(hit.x - ray.origin.x, hit.z - ray.origin.z) > MAX_REACH) return null
        val first = mutableCorners.firstOrNull()
        val closes = mutableCorners.size >= 3 && first != null && first.distanceTo(hit.onPlan()) < CLOSE_DISTANCE
        return Aim.Floor(if (closes) Vec3(first!!.x, 0f, first.y) else hit.copy(y = 0f), closes)
    }

    private fun aimAtWall(ray: Ray): Aim.Wall? {
        val locked = openingStart?.wall
        var best: Aim.Wall? = null
        var bestT = Float.MAX_VALUE
        for (i in mutableCorners.indices) {
            if (locked != null && locked != i) continue
            val a = mutableCorners[i]
            val b = mutableCorners[(i + 1) % mutableCorners.size]
            val length = a.distanceTo(b)
            val ux = (b.x - a.x) / length
            val uz = (b.y - a.y) / length
            val facing = -uz * ray.direction.x + ux * ray.direction.z
            if (abs(facing) < 0.05f) continue
            val t = (-uz * (a.x - ray.origin.x) + ux * (a.y - ray.origin.z)) / facing
            if (t <= 0.05f || t >= bestT) continue
            val hit = ray.at(t)
            val along = (hit.x - a.x) * ux + (hit.z - a.y) * uz
            // Once an opening is started, aim past the end of its wall stops at the end.
            if (locked == null && (along < 0f || along > length)) continue
            val held = along.coerceIn(0f, length)
            val top = if (step == Step.OPENINGS) height else MAX_HEIGHT
            bestT = t
            best = Aim.Wall(Vec3(a.x + ux * held, hit.y.coerceIn(0f, top), a.y + uz * held), i, held)
        }
        return best
    }

    fun place(aim: Aim?): Placed = when (aim) {
        null -> Placed.NOT_AIMED
        is Aim.Floor -> if (step == Step.CORNERS) placeCorner(aim) else Placed.NOT_AIMED
        is Aim.Wall -> when (step) {
            Step.CORNERS -> Placed.NOT_AIMED
            Step.HEIGHT -> setHeight(aim.position.y)
            Step.OPENINGS -> placeOpening(aim)
        }
    }

    private fun placeCorner(aim: Aim.Floor): Placed {
        if (aim.closes) return close()
        val corner = aim.position.onPlan()
        if (mutableCorners.any { it.distanceTo(corner) < MIN_WALL }) return Placed.TOO_CLOSE
        mutableCorners += corner
        return Placed.YES
    }

    fun close(): Placed {
        if (step != Step.CORNERS || mutableCorners.size < 3) return Placed.TOO_SMALL
        if (Polygon.crossesItself(mutableCorners)) return Placed.WALLS_CROSS
        if (abs(Polygon.signedArea(mutableCorners)) < MIN_AREA) return Placed.TOO_SMALL
        step = Step.HEIGHT
        return Placed.YES
    }

    fun setHeight(metres: Float): Placed {
        if (step != Step.HEIGHT || metres < MIN_HEIGHT || metres > MAX_HEIGHT) return Placed.TOO_SMALL
        height = metres
        step = Step.OPENINGS
        return Placed.YES
    }

    fun choose(kind: OpeningKind) {
        this.kind = kind
        openingStart = null
    }

    /** The door or window being drawn, from its first corner to where the user aims. */
    fun preview(aim: Aim?): Opening? {
        val start = openingStart ?: return null
        val end = aim as? Aim.Wall ?: return null
        val low = min(start.position.y, end.position.y)
        val high = maxOf(start.position.y, end.position.y)
        val bottom = if (kind == OpeningKind.DOOR) 0f else low
        return Opening(kind, start.wall, min(start.along, end.along), abs(end.along - start.along), bottom, high - bottom)
    }

    private fun placeOpening(aim: Aim.Wall): Placed {
        if (openingStart == null) {
            openingStart = aim
            return Placed.YES
        }
        val opening = preview(aim) ?: return Placed.NOT_AIMED
        if (opening.width < MIN_OPENING || opening.height < MIN_OPENING) return Placed.TOO_SMALL
        mutableOpenings += opening
        openingStart = null
        return Placed.YES
    }

    /** Takes back the last thing placed. False when there is nothing left. */
    fun undo(): Boolean {
        when {
            openingStart != null -> openingStart = null
            mutableOpenings.isNotEmpty() -> mutableOpenings.removeAt(mutableOpenings.lastIndex)
            step == Step.OPENINGS -> {
                step = Step.HEIGHT
                height = 0f
            }
            step == Step.HEIGHT -> step = Step.CORNERS
            mutableCorners.isNotEmpty() -> mutableCorners.removeAt(mutableCorners.lastIndex)
            else -> return false
        }
        return true
    }

    fun reset() {
        while (undo()) Unit
    }

    fun toRoom(id: String, name: String, createdAt: Long): Room? =
        if (step == Step.OPENINGS) Room(id, name, createdAt, corners.toList(), height, openings.toList()) else null

    private fun Vec3.onPlan() = Corner(x, z)

    companion object {
        const val CLOSE_DISTANCE = 0.2f
        const val MIN_WALL = 0.05f
        const val MAX_REACH = 15f
        const val MIN_AREA = 0.05f
        const val MIN_HEIGHT = 0.3f
        const val MAX_HEIGHT = 12f
        const val MIN_OPENING = 0.1f
    }
}
```

### `android/app/src/main/java/app/camerameasure/Geometry.kt`

```kotlin
package app.camerameasure

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A position in the room, in metres. */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    fun distanceTo(other: Vec3): Float {
        val dx = other.x - x
        val dy = other.y - y
        val dz = other.z - z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

/** A position on the screen, in pixels from the top left. */
data class ScreenPoint(val x: Float, val y: Float)

data class ScreenLine(val start: ScreenPoint, val end: ScreenPoint)

/** Turns room positions into screen positions for one camera frame. */
class Projector(private val viewProjection: FloatArray, private val width: Int, private val height: Int) {

    private class Clip(val x: Float, val y: Float, val w: Float)

    private fun clip(p: Vec3): Clip {
        val m = viewProjection
        return Clip(
            m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
            m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
            m[3] * p.x + m[7] * p.y + m[11] * p.z + m[15],
        )
    }

    private fun toScreen(c: Clip) =
        ScreenPoint((c.x / c.w + 1f) / 2f * width, (1f - c.y / c.w) / 2f * height)

    /** Null when the point is behind the camera. */
    fun point(p: Vec3): ScreenPoint? = clip(p).takeIf { it.w >= NEAR }?.let(::toScreen)

    /** Cuts off any part behind the camera. Null when all of it is. */
    fun line(a: Vec3, b: Vec3): ScreenLine? {
        val from = clip(a)
        val to = clip(b)
        if (from.w < NEAR && to.w < NEAR) return null
        fun cut(inside: Clip, outside: Clip): Clip {
            val t = (inside.w - NEAR) / (inside.w - outside.w)
            return Clip(inside.x + (outside.x - inside.x) * t, inside.y + (outside.y - inside.y) * t, NEAR)
        }
        return ScreenLine(
            toScreen(if (from.w < NEAR) cut(to, from) else from),
            toScreen(if (to.w < NEAR) cut(from, to) else to),
        )
    }

    private companion object {
        const val NEAR = 0.01f
    }
}

/** The area of the screen the label may use, clear of the other controls. */
data class LabelArea(val left: Float, val top: Float, val right: Float, val bottom: Float)

object LabelPlacement {
    /**
     * The centre of a label sitting just above the visible part of the line.
     * Null when no part of the line is inside the area.
     */
    fun above(line: ScreenLine, labelWidth: Float, labelHeight: Float, gap: Float, area: LabelArea): ScreenPoint? {
        val visible = clipToArea(line, area) ?: return null
        val midX = (visible.start.x + visible.end.x) / 2f
        val midY = (visible.start.y + visible.end.y) / 2f

        val dx = line.end.x - line.start.x
        val dy = line.end.y - line.start.y
        val length = hypot(dx, dy)
        // The direction at right angles to the line that points up the screen.
        var nx = if (length < 1f) 0f else dy / length
        var ny = if (length < 1f) -1f else -dx / length
        if (ny > 0f) {
            nx = -nx
            ny = -ny
        }
        // Far enough that no corner of the label touches the line.
        val offset = gap + abs(nx) * labelWidth / 2f + abs(ny) * labelHeight / 2f
        return ScreenPoint(
            (midX + nx * offset).within(area.left + labelWidth / 2f, area.right - labelWidth / 2f),
            (midY + ny * offset).within(area.top + labelHeight / 2f, area.bottom - labelHeight / 2f),
        )
    }

    private fun Float.within(low: Float, high: Float) = if (low > high) (low + high) / 2f else coerceIn(low, high)

    private fun clipToArea(line: ScreenLine, area: LabelArea): ScreenLine? {
        val (a, b) = line
        val dx = b.x - a.x
        val dy = b.y - a.y
        var from = 0f
        var to = 1f
        val edges = arrayOf(
            -dx to a.x - area.left,
            dx to area.right - a.x,
            -dy to a.y - area.top,
            dy to area.bottom - a.y,
        )
        for ((p, q) in edges) {
            if (p == 0f) {
                if (q < 0f) return null
            } else {
                val t = q / p
                if (p < 0f) from = max(from, t) else to = min(to, t)
            }
        }
        if (from > to) return null
        return ScreenLine(
            ScreenPoint(a.x + dx * from, a.y + dy * from),
            ScreenPoint(a.x + dx * to, a.y + dy * to),
        )
    }
}
```

### `android/app/src/main/java/app/camerameasure/PlanDrawing.kt`

```kotlin
package app.camerameasure

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class PlanColors(val wall: Int, val fill: Int, val opening: Int, val text: Int) {
    companion object {
        val SCREEN = PlanColors(0xFFE6E6F0.toInt(), 0x224ADE80, 0xFFFBBF24.toInt(), 0xFF4ADE80.toInt())
        val PAPER = PlanColors(0xFF1B1B26.toInt(), 0xFFF0F5F1.toInt(), 0xFFB45309.toInt(), 0xFF14532D.toInt())
    }
}

/** Draws a room from above, with the length of each wall outside it. */
class PlanDrawing(private val colors: PlanColors, private val scale: Float) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.fill }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.text
        textAlign = Paint.Align.CENTER
        textSize = 13 * scale
        isFakeBoldText = true
    }

    /** Leaves out the lengths when [unit] is null, for thumbnails. */
    fun draw(canvas: Canvas, room: Room, area: RectF, unit: LengthUnit?) {
        val margin = if (unit == null) 4 * scale else 36 * scale
        val left = room.corners.minOf { it.x }
        val top = room.corners.minOf { it.y }
        val roomWidth = max(room.corners.maxOf { it.x } - left, 0.01f)
        val roomHeight = max(room.corners.maxOf { it.y } - top, 0.01f)
        val zoom = min((area.width() - 2 * margin) / roomWidth, (area.height() - 2 * margin) / roomHeight)
        val x0 = area.centerX() - roomWidth * zoom / 2
        val y0 = area.centerY() - roomHeight * zoom / 2
        fun Corner.screen() = ScreenPoint(x0 + (x - left) * zoom, y0 + (y - top) * zoom)

        val outline = Path()
        room.corners.forEachIndexed { i, corner ->
            corner.screen().let { if (i == 0) outline.moveTo(it.x, it.y) else outline.lineTo(it.x, it.y) }
        }
        outline.close()
        canvas.drawPath(outline, fill)
        stroke.color = colors.wall
        stroke.strokeWidth = (if (unit == null) 2 else 5) * scale
        canvas.drawPath(outline, stroke)

        stroke.color = colors.opening
        for (opening in room.openings) {
            val a = room.along(opening.wall, opening.start).screen()
            val b = room.along(opening.wall, opening.start + opening.width).screen()
            canvas.drawLine(a.x, a.y, b.x, b.y, stroke)
            if (opening.kind == OpeningKind.DOOR && unit != null) drawSwing(canvas, a, b, room)
        }
        if (unit == null) return

        // Walls run clockwise or not depending on how the user walked, so find which side is outside.
        val outward = if (Polygon.signedArea(room.corners) > 0) 1 else -1
        for (i in room.corners.indices) {
            val (a, b) = room.wall(i).let { it.first.screen() to it.second.screen() }
            val length = hypot(b.x - a.x, b.y - a.y)
            if (length < 1f) continue
            var angle = Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat()
            if (angle > 90f) angle -= 180f
            if (angle <= -90f) angle += 180f
            val distance = 16 * scale
            canvas.save()
            canvas.translate(
                (a.x + b.x) / 2 + outward * (b.y - a.y) / length * distance,
                (a.y + b.y) / 2 - outward * (b.x - a.x) / length * distance,
            )
            canvas.rotate(angle)
            canvas.drawText(unit.format(room.wallLength(i)), 0f, -(text.ascent() + text.descent()) / 2, text)
            canvas.restore()
        }
    }

    /** The quarter circle that marks a door on a floor plan, opening into the room. */
    private fun drawSwing(canvas: Canvas, hinge: ScreenPoint, edge: ScreenPoint, room: Room) {
        val radius = hypot(edge.x - hinge.x, edge.y - hinge.y)
        val start = Math.toDegrees(atan2(edge.y - hinge.y, edge.x - hinge.x).toDouble()).toFloat()
        val sweep = if (Polygon.signedArea(room.corners) > 0) 90f else -90f
        val thin = Paint(stroke).apply { strokeWidth = 1.5f * scale }
        canvas.drawArc(
            RectF(hinge.x - radius, hinge.y - radius, hinge.x + radius, hinge.y + radius), start, sweep, false, thin,
        )
        val end = Math.toRadians((start + sweep).toDouble())
        canvas.drawLine(
            hinge.x, hinge.y, hinge.x + radius * cos(end).toFloat(), hinge.y + radius * sin(end).toFloat(), thin,
        )
    }
}

/** Draws a room as a solid seen from outside. Walls facing the viewer are left open. */
class SolidDrawing(private val colors: PlanColors, private val scale: Float) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val face = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, room: Room, area: RectF, turn: Float, tilt: Float) {
        val cx = (room.corners.minOf { it.x } + room.corners.maxOf { it.x }) / 2
        val cy = (room.corners.minOf { it.y } + room.corners.maxOf { it.y }) / 2
        val reach = room.corners.maxOf { hypot(it.x - cx, it.y - cy) }
        // Sized for any angle, so the room does not grow and shrink as it turns.
        val zoom = min(area.width() / (2 * reach), area.height() / (2 * reach + room.height)) * 0.9f
        fun screen(corner: Corner, up: Float): ScreenPoint {
            val x = corner.x - cx
            val y = corner.y - cy
            val rx = x * cos(turn) - y * sin(turn)
            val ry = x * sin(turn) + y * cos(turn)
            return ScreenPoint(
                area.centerX() + rx * zoom,
                area.centerY() + (ry * sin(tilt) - (up - room.height / 2) * cos(tilt)) * zoom,
            )
        }
        fun path(vararg points: ScreenPoint) = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }

        val outline = room.corners.map { screen(it, 0f) }.toTypedArray()
        face.color = colors.fill
        canvas.drawPath(path(*outline), face)
        line.color = colors.wall
        line.strokeWidth = 2 * scale
        canvas.drawPath(path(*outline), line)

        val clockwise = Polygon.signedArea(room.corners) > 0
        for (i in room.corners.indices) {
            val (a, b) = room.wall(i)
            // On screen, x across the wall tells which side of it we see.
            val runsRight = screen(b, 0f).x > screen(a, 0f).x
            val seenFromInside = runsRight == clockwise
            line.alpha = if (seenFromInside) 255 else 90
            val wall = path(screen(a, 0f), screen(b, 0f), screen(b, room.height), screen(a, room.height))
            if (seenFromInside) canvas.drawPath(wall, face)
            canvas.drawPath(wall, line)
        }
        line.color = colors.opening
        for (opening in room.openings) {
            val a = room.along(opening.wall, opening.start)
            val b = room.along(opening.wall, opening.start + opening.width)
            val top = opening.bottom + opening.height
            canvas.drawPath(path(screen(a, opening.bottom), screen(b, opening.bottom), screen(b, top), screen(a, top)), line)
        }
    }
}
```

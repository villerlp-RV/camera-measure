# Camera Measure: brief for Grok

Camera Measure is a **native Android phone app** (Kotlin, ARCore, OpenGL ES 2). All development is for Android. The older website code at the root of this repository is no longer being developed.

## What it does

- **Measure a length.** Point 1 locks to the real spot. A green line follows from it to the centre of the camera view, with the live distance just above the line. A second tap sets point 2.
- **Measure an object.** Four taps give the width, height and depth of a box, cooler or piece of furniture: two bottom front corners, the top front edge, then the top back edge. All of them can be seen from the front.
- **Measure a pit.** Mark two corners along one edge of a pit, trench or hole, then the opposite edge, then a spot at the bottom. The app gives length, width, depth and volume. **Depth only** skips the length and width. Volume assumes a rectangle with straight sides and a flat bottom, and is shown in cubic metres, or in cubic feet and cubic yards.
- **Measure a room.** Mark each corner on the floor, close the outline, aim at the top of a wall for the height (or type it), then add doors and windows. The app makes a floor plan, a 3D view that turns when dragged, floor area, perimeter, wall area and volume.
- Rooms are saved on the phone. A plan can be shared as a PDF or a picture.
- Units: cm, mm, m, in, ft.

## Design direction

The user wants the kinds of features that room-measuring apps such as AR Plan 3D offer, **without copying them**. Use original code, wording, layout, icons and artwork. Do not take text, images or screen designs from another app.

## How it works

- `ArActivity` handles camera permission, installing ARCore, the session and the labels. `TapeActivity`, `BoxActivity`, `PitActivity` and `RoomActivity` build on it.
- `ArRenderer` draws the camera image and runs once per frame on the GL thread. `TapeRenderer`, `BoxRenderer`, `PitRenderer` and `RoomRenderer` build on it.
- `RoomCapture` (in `Room.kt`), `BoxCapture` and `PitCapture` (in `Pit.kt`) hold the room, object and pit logic with no Android or AR code, so they can be tested.
- `PlanDrawing.kt` draws the plan and 3D view for both the screen and the shared sheet.

## Rules

1. Keep `focusMode = AUTO`. ARCore's default is fixed focus, which blurs anything close. This was the user's main complaint.
2. Points are ARCore anchors or are relative to one. Never store a point as a screen position.
3. ARCore objects may only be used on the GL thread. Queue taps with `onNextFrame`.
4. Show no reading and place no point while tracking is lost.
5. Room corners always land on the floor, so room mode cannot measure an object. Objects use the nearest level surface, which may be a table or truck bed. Room corners use the lowest floor surface extended to the walls, because ARCore's floor outline usually stops short of them.
6. ARCore often stretches the ground surface across a hole. `Pit.bottom` skips that false ground, and trusts measured depth when the phone has it. The rim corners use ground level itself, as the far side of a hole often has no surface to hit.
7. A room's shape uses metres: x to the right and y down on the plan, seen from above.
8. Text the user sees goes in `strings.xml`.
9. Give complete files, not fragments.

## Build and test

In `android/`: `./gradlew testDebugUnitTest lintDebug assembleDebug`. The app file is `app/build/outputs/apk/debug/app-debug.apk`. It needs Android 8 or later and a phone that supports ARCore.

## Not checked yet

The room maths, saving, drawing and screen layouts are covered by tests. On a real phone, a user's screenshot of version 1.0 showed a sharp camera image, points in place and a live label. Accuracy has **not** been checked against a tape measure, and object mode (version 1.1) and pit mode (versions 1.2 and 1.3) have not been confirmed on a phone.

## Not built yet

Saving objects and pits, pits with sloped sides or odd shapes, automatic room scanning, several rooms in one home plan, moving a corner after saving, side views of walls, material costs, and DWG export.

## Main files

### `android/app/src/main/java/app/camerameasure/ArRenderer.kt`

```kotlin
package app.camerameasure

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.google.ar.core.Camera
import com.google.ar.core.Coordinates2d
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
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

    /** Every real surface under the centre, nearest first. */
    protected fun surfaces(frame: Frame): List<HitResult> = try {
        frame.hitTest(width / 2f, height / 2f).filter { it.isOnSurface() }
    } catch (_: NotYetAvailableException) {
        emptyList()
    }

    /**
     * The nearest real surface under the centre. A flat surface wins over raw
     * depth at about the same distance because it is steadier.
     */
    protected fun findSurface(frame: Frame): HitResult? {
        val hits = surfaces(frame)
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
```

### `android/app/src/main/java/app/camerameasure/TapeRenderer.kt`

```kotlin
package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.TrackingState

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
```

### `android/app/src/main/java/app/camerameasure/BoxRenderer.kt`

```kotlin
package app.camerameasure

import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState

data class BoxState(
    val step: BoxCapture.Step = BoxCapture.Step.FIRST,
    val aiming: Boolean = false,
    val metres: Float? = null,
    val size: BoxSize? = null,
    val problem: Problem = Problem.STARTING,
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            step == BoxCapture.Step.FIRST -> if (aiming) R.string.box_first else R.string.box_find_surface
            step == BoxCapture.Step.WIDTH -> R.string.box_width
            step == BoxCapture.Step.HEIGHT -> R.string.box_height
            step == BoxCapture.Step.DEPTH -> if (aiming) R.string.box_depth else R.string.box_depth_higher
            else -> R.string.box_done
        }
}

/** Measures the width, height and depth of an object standing on a flat surface. */
class BoxRenderer(
    density: Float,
    onLabels: (List<LineLabel>) -> Unit,
    private val onState: (BoxState) -> Unit,
    private val onTooSmall: () -> Unit,
) : ArRenderer(density, onLabels) {

    private val capture = BoxCapture()
    private var anchor: Anchor? = null
    private var hit: HitResult? = null
    private var aim: Vec3? = null
    private var lastState: BoxState? = null

    fun place() = onNextFrame {
        if (anchor == null) {
            val found = hit ?: return@onNextFrame
            // Level with the room, whichever way the surface was detected.
            val at = found.hitPose
            anchor = found.trackable.createAnchor(Pose.makeTranslation(at.tx(), at.ty(), at.tz()))
            capture.start()
        } else if (capture.place(aim) == BoxCapture.Placed.TOO_SMALL) {
            onTooSmall()
        }
        aim = null
    }

    fun undo() = onNextFrame {
        capture.undo()
        if (capture.step == BoxCapture.Step.FIRST) release()
        aim = null
    }

    fun clear() = onNextFrame(::release)

    private fun release() {
        capture.reset()
        anchor?.detach()
        anchor = null
        aim = null
    }

    override fun onTracking(frame: Frame, view: View): List<LineLabel> {
        if (anchor?.trackingState == TrackingState.STOPPED) release()
        updateAim(frame, view)
        runActions()
        if (aim == null) updateAim(frame, view)

        val base = anchor?.pose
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
        val aiming = if (base == null) hit != null else aim != null
        if (capture.step != BoxCapture.Step.DONE) drawAim(aiming)

        val live = edges.firstOrNull { it.live }
        publish(BoxState(capture.step, aiming, live?.let { it.from.distanceTo(it.to) }, capture.size, Problem.NONE))
        return labels
    }

    override fun onNotTracking(problem: Problem) =
        publish(BoxState(step = capture.step, size = capture.size, problem = problem))

    private fun updateAim(frame: Frame, view: View) {
        val base = anchor?.pose
        aim = if (base == null) null else capture.aim(view.center.from(base))
        hit = if (base == null) findLevelSurface(frame) else null
    }

    /**
     * The nearest level surface under the centre: the one the object stands on,
     * which may be a table or a truck bed rather than the lowest surface around.
     */
    private fun findLevelSurface(frame: Frame): HitResult? {
        val level = frame.hitTest(width / 2f, height / 2f).filter {
            (it.trackable as? Plane)?.type == Plane.Type.HORIZONTAL_UPWARD_FACING
        }
        return level.firstOrNull { (it.trackable as Plane).isPoseInPolygon(it.hitPose) }
            ?: level.firstOrNull { (it.trackable as Plane).isPoseInExtents(it.hitPose) }
    }

    private fun publish(state: BoxState) {
        if (state == lastState) return
        lastState = state
        onState(state)
    }
}
```

### `android/app/src/main/java/app/camerameasure/PitRenderer.kt`

```kotlin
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
) {
    val hint: Int
        get() = when {
            problem != Problem.NONE -> problem.hint
            step == PitCapture.Step.DONE -> if (size?.volume != null) R.string.pit_size_done else R.string.pit_done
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
    private var lastState: PitState? = null

    fun place() = onNextFrame {
        if (ground == null) {
            val found = groundHit ?: return@onNextFrame
            // Level with the world, whichever way the surface was detected.
            val at = found.hitPose
            ground = session?.createAnchor(Pose.makeTranslation(at.tx(), at.ty(), at.tz())) ?: return@onNextFrame
            capture.start()
        } else if (capture.place(aim) == PitCapture.Placed.TOO_SMALL) {
            onTooSmall()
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
        publish(PitState(capture.step, aiming, metres, size, Problem.NONE))
        return labels
    }

    override fun onNotTracking(problem: Problem) =
        publish(PitState(step = capture.step, metres = capture.size?.depth, size = capture.size, problem = problem))

    private fun updateAim(frame: Frame, view: View) {
        val base = ground?.pose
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
        ) ?: return null
        return base.inverse().apply(hits[index].hitPose.position())
    }

    private fun publish(state: PitState) {
        if (state == lastState) return
        lastState = state
        onState(state)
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
            aim = capture.aim(view.center.from(base))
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

### `android/app/src/main/java/app/camerameasure/BoxActivity.kt`

```kotlin
package app.camerameasure

import android.os.Bundle
import android.widget.Toast
import androidx.core.view.isVisible

/** Measures the width, height and depth of an object. */
class BoxActivity : ArActivity() {
    override val renderer by lazy {
        BoxRenderer(
            resources.displayMetrics.density,
            onLabels = { runOnUiThread { showLabels(it) } },
            onState = {
                runOnUiThread {
                    state = it
                    showState()
                }
            },
            onTooSmall = { runOnUiThread { Toast.makeText(this, R.string.reject_too_small, Toast.LENGTH_LONG).show() } },
        )
    }
    internal var state = BoxState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener {
            if (state.step == BoxCapture.Step.DONE) renderer.clear() else onAimTapped()
        }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        showState()
    }

    override fun onAimTapped() {
        if (!state.aiming || state.step == BoxCapture.Step.DONE) return
        tick()
        renderer.place()
    }

    override fun showState() {
        val size = state.size
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.readingRow.isVisible = size == null
        binding.details.isVisible = size != null
        if (size != null) {
            binding.details.text = getString(
                R.string.box_size,
                unit.format(size.width),
                unit.format(size.depth),
                unit.format(size.height),
                unit.formatCapacity(size.volume),
            )
        }
        binding.secondary.isVisible = state.step != BoxCapture.Step.FIRST
        binding.primary.isEnabled = state.aiming || state.step == BoxCapture.Step.DONE
        binding.primary.setText(
            when (state.step) {
                BoxCapture.Step.FIRST -> R.string.set_corner
                BoxCapture.Step.WIDTH -> R.string.set_width
                BoxCapture.Step.HEIGHT -> R.string.set_height
                BoxCapture.Step.DEPTH -> R.string.set_depth
                BoxCapture.Step.DONE -> R.string.new_measurement
            },
        )
    }
}
```

### `android/app/src/main/java/app/camerameasure/PitActivity.kt`

```kotlin
package app.camerameasure

import android.os.Bundle
import android.widget.Toast
import androidx.core.view.isVisible

/** Measures the length, width, depth and volume of a pit, trench or hole. */
class PitActivity : ArActivity() {
    override val renderer by lazy {
        PitRenderer(
            resources.displayMetrics.density,
            onLabels = { runOnUiThread { showLabels(it) } },
            onState = {
                runOnUiThread {
                    state = it
                    showState()
                }
            },
            onTooSmall = { runOnUiThread { Toast.makeText(this, R.string.reject_too_small, Toast.LENGTH_LONG).show() } },
        )
    }
    internal var state = PitState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener {
            if (state.step == PitCapture.Step.DONE) renderer.clear() else onAimTapped()
        }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        binding.extra.setText(R.string.depth_only)
        binding.extra.setOnClickListener { renderer.depthOnly() }
        showState()
    }

    override fun onAimTapped() {
        if (!state.aiming || state.step == PitCapture.Step.DONE) return
        tick()
        renderer.place()
    }

    override fun showState() {
        val length = state.size?.length
        val width = state.size?.width
        val volume = state.size?.volume
        val full = length != null && width != null && volume != null
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.readingRow.isVisible = !full
        binding.details.isVisible = full
        if (length != null && width != null && volume != null) {
            binding.details.text = getString(
                R.string.pit_size,
                unit.format(length),
                unit.format(width),
                unit.format(state.size?.depth ?: 0f),
                unit.formatDigVolume(volume),
            )
        }
        binding.secondary.isVisible = state.step != PitCapture.Step.CORNER
        binding.extra.isVisible = state.step == PitCapture.Step.LENGTH
        binding.primary.isEnabled = state.aiming || state.step == PitCapture.Step.DONE
        binding.primary.setText(
            when (state.step) {
                PitCapture.Step.CORNER -> R.string.set_corner
                PitCapture.Step.LENGTH -> R.string.set_length
                PitCapture.Step.WIDTH -> R.string.set_width
                PitCapture.Step.BOTTOM -> R.string.set_depth
                PitCapture.Step.DONE -> R.string.new_measurement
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

### `android/app/src/main/java/app/camerameasure/BoxCapture.kt`

```kotlin
package app.camerameasure

import kotlin.math.abs

/** The size of an object, in metres. */
data class BoxSize(val width: Float, val depth: Float, val height: Float) {
    val volume get() = width * depth * height
}

/**
 * Measures an object from corners that can all be seen from the front: two at
 * the foot of the front, then the top front edge, then the top back edge. The
 * hidden back corner on the ground is never needed.
 *
 * The first corner is the origin, y is up and the object stands on y = 0.
 */
class BoxCapture {
    enum class Step { FIRST, WIDTH, HEIGHT, DEPTH, DONE }
    enum class Placed { YES, NOT_AIMED, TOO_SMALL }

    var step = Step.FIRST
        private set
    private var front = Baseline(Vec3(1f, 0f, 0f))
    private var height = 0f

    /** Signed, so the object can lie on either side of its front edge. */
    private var depth = 0f

    val width: Float get() = front.length
    val size: BoxSize? get() = if (step == Step.DONE) BoxSize(width, abs(depth), height) else null

    fun start() {
        if (step == Step.FIRST) step = Step.WIDTH
    }

    /** What the current step would measure if the user tapped now. */
    fun aim(ray: Ray): Vec3? = when (step) {
        Step.WIDTH -> ray.onLevel(0f, MAX_REACH)
        Step.HEIGHT -> onFront(ray)
        Step.DEPTH -> ray.onLevel(height, MAX_REACH)?.let { front.moved(topCentre, front.offsetOf(it)) }
        Step.FIRST, Step.DONE -> null
    }

    fun place(aim: Vec3?): Placed {
        if (aim == null) return Placed.NOT_AIMED
        when (step) {
            Step.WIDTH -> {
                if (aim.distanceTo(ORIGIN) < MIN_SIZE) return Placed.TOO_SMALL
                front = Baseline(aim)
                step = Step.HEIGHT
            }
            Step.HEIGHT -> {
                if (aim.y < MIN_SIZE) return Placed.TOO_SMALL
                height = aim.y
                step = Step.DEPTH
            }
            Step.DEPTH -> {
                val value = front.offsetOf(aim)
                if (abs(value) < MIN_SIZE) return Placed.TOO_SMALL
                depth = value
                step = Step.DONE
            }
            Step.FIRST, Step.DONE -> return Placed.NOT_AIMED
        }
        return Placed.YES
    }

    /** Takes back the last corner. */
    fun undo() {
        step = when (step) {
            Step.FIRST, Step.WIDTH -> Step.FIRST
            Step.HEIGHT -> Step.WIDTH
            Step.DEPTH -> Step.HEIGHT
            Step.DONE -> Step.DEPTH
        }
    }

    fun reset() {
        step = Step.FIRST
    }

    fun edges(aim: Vec3?): List<Edge> {
        val a = ORIGIN
        val b = front.end
        fun Vec3.up(by: Float) = copy(y = y + by)
        fun fixed(from: Vec3, to: Vec3, labelled: Boolean = false) = Edge(from, to, false, labelled)
        return when (step) {
            Step.FIRST -> emptyList()
            Step.WIDTH -> listOfNotNull(aim?.let { Edge(a, it, true, true) })
            Step.HEIGHT -> listOf(fixed(a, b, true)) + if (aim == null) emptyList() else listOf(
                Edge(aim.copy(y = 0f), aim, true, true),
                fixed(a, a.up(aim.y)),
                fixed(b, b.up(aim.y)),
                fixed(a.up(aim.y), b.up(aim.y)),
            )
            Step.DEPTH, Step.DONE -> {
                val top = height
                val deep = if (step == Step.DONE) depth else aim?.let(front::offsetOf)
                val face = listOf(
                    fixed(a, b, true), fixed(a, a.up(top), true), fixed(b, b.up(top)), fixed(a.up(top), b.up(top)),
                )
                if (deep == null) return face
                val c = front.moved(b, deep)
                val d = front.moved(a, deep)
                face + listOf(
                    Edge(b.up(top), c.up(top), step == Step.DEPTH, true),
                    fixed(a.up(top), d.up(top)), fixed(d.up(top), c.up(top)),
                    fixed(a, d), fixed(b, c), fixed(d, c), fixed(c, c.up(top)), fixed(d, d.up(top)),
                )
            }
        }
    }

    private val topCentre get() = Vec3(front.end.x / 2, height, front.end.z / 2)

    private fun onFront(ray: Ray): Vec3? {
        val facing = front.offsetOf(ray.direction)
        if (abs(facing) < 0.05f) return null
        val t = -front.offsetOf(ray.origin) / facing
        if (t <= 0f || t > MAX_REACH) return null
        val hit = ray.at(t)
        val end = front.end
        val along = ((hit.x * end.x + hit.z * end.z) / width / width).coerceIn(0f, 1f)
        return Vec3(end.x * along, hit.y.coerceAtLeast(0f), end.z * along)
    }

    companion object {
        const val MIN_SIZE = 0.01f
        const val MAX_REACH = 10f
    }
}
```

### `android/app/src/main/java/app/camerameasure/Pit.kt`

```kotlin
package app.camerameasure

/** Chooses which surface is the bottom of a pit. */
object Pit {
    enum class Source { DEPTH, PLANE, POINT }

    /** A surface under the centre of the view. [level] is its height in the room. */
    data class Candidate(val source: Source, val level: Float, val distance: Float)

    /** Anything closer to ground level than this is the ground, not the pit. */
    const val MIN_DEPTH = 0.03f
    private const val PLANE_MARGIN = 0.05f

    /**
     * The index of the bottom in [candidates], or null when the view is on the ground.
     *
     * ARCore often stretches the ground surface across the hole, so the nearest
     * hit can be ground that is not there. Measured depth shows what the camera
     * really sees, so it decides whenever the phone has it.
     */
    fun bottom(groundLevel: Float, candidates: List<Candidate>): Int? {
        fun Candidate.isBelow() = groundLevel - level >= MIN_DEPTH
        val seen = candidates.indexOfFirst { it.source == Source.DEPTH }
        if (seen >= 0) {
            val depth = candidates[seen]
            if (!depth.isBelow()) return null
            // A flat surface at the same place is steadier than one depth reading.
            val flat = candidates.indexOfFirst {
                it.source == Source.PLANE && it.isBelow() && kotlin.math.abs(it.distance - depth.distance) < PLANE_MARGIN
            }
            return if (flat >= 0) flat else seen
        }
        return candidates.indices.filter { candidates[it].isBelow() }.minByOrNull { candidates[it].distance }
    }
}

/** A pit's size in metres. [length] and [width] are null when only the depth was measured. */
data class PitSize(val length: Float?, val width: Float?, val depth: Float) {
    /** Assumes straight sides and a flat bottom. */
    val volume: Float? get() = if (length != null && width != null) length * width * depth else null
}

/**
 * Measures a pit from its rim: two corners along one edge, the opposite edge,
 * then a spot at the bottom. The rim steps use ground level, not a surface the
 * phone has found, as the far side of a hole often has none.
 *
 * The first corner is the origin, y is up and the ground is y = 0.
 */
class PitCapture {
    enum class Step { CORNER, LENGTH, WIDTH, BOTTOM, DONE }
    enum class Placed { YES, NOT_AIMED, TOO_SMALL }

    var step = Step.CORNER
        private set
    private var edge: Baseline? = null
    private var across = 0f
    private var bottom = ORIGIN

    val size: PitSize?
        get() {
            if (step != Step.DONE) return null
            val sides = edge?.let { listOf(it.length, kotlin.math.abs(across)) }
            // Whichever edge came first, the longer side is the length.
            return PitSize(sides?.max(), sides?.min(), -bottom.y)
        }

    fun start() {
        if (step == Step.CORNER) step = Step.LENGTH
    }

    /** Skips the length and width. */
    fun depthOnly() {
        if (step == Step.LENGTH) {
            edge = null
            step = Step.BOTTOM
        }
    }

    /** What the current step would measure. [seen] is the bottom surface under the centre, if any. */
    fun aim(ray: Ray, seen: Vec3?): Vec3? = when (step) {
        Step.LENGTH -> ray.onLevel(0f, MAX_REACH)
        Step.WIDTH -> edge?.let { edge ->
            val middle = Vec3(edge.end.x / 2, 0f, edge.end.z / 2)
            ray.onLevel(0f, MAX_REACH)?.let { edge.moved(middle, edge.offsetOf(it)) }
        }
        Step.BOTTOM -> seen
        Step.CORNER, Step.DONE -> null
    }

    fun place(aim: Vec3?): Placed {
        if (aim == null) return Placed.NOT_AIMED
        when (step) {
            Step.LENGTH -> {
                if (aim.distanceTo(ORIGIN) < MIN_SIDE) return Placed.TOO_SMALL
                edge = Baseline(aim)
                step = Step.WIDTH
            }
            Step.WIDTH -> {
                val value = edge?.offsetOf(aim) ?: return Placed.NOT_AIMED
                if (kotlin.math.abs(value) < MIN_SIDE) return Placed.TOO_SMALL
                across = value
                step = Step.BOTTOM
            }
            Step.BOTTOM -> {
                if (-aim.y < Pit.MIN_DEPTH) return Placed.TOO_SMALL
                bottom = aim
                step = Step.DONE
            }
            Step.CORNER, Step.DONE -> return Placed.NOT_AIMED
        }
        return Placed.YES
    }

    /** Takes back the last tap. */
    fun undo() {
        step = when (step) {
            Step.CORNER, Step.LENGTH -> Step.CORNER
            Step.WIDTH -> Step.LENGTH
            Step.BOTTOM -> if (edge == null) Step.LENGTH else Step.WIDTH
            Step.DONE -> Step.BOTTOM
        }
    }

    fun reset() {
        step = Step.CORNER
        edge = null
    }

    fun edges(aim: Vec3?): List<Edge> = when (step) {
        Step.CORNER -> emptyList()
        Step.LENGTH -> listOfNotNull(aim?.let { Edge(ORIGIN, it, live = true, labelled = true) })
        Step.WIDTH -> edge?.let { edge ->
            val side = Edge(ORIGIN, edge.end, labelled = true)
            if (aim == null) listOf(side) else rim(edge, edge.offsetOf(aim), live = true)
        }.orEmpty()
        Step.BOTTOM -> rim() + aim?.let { down(it, live = true) }.orEmpty()
        Step.DONE -> rim() + down(bottom, live = false) + sides()
    }

    private fun rim() = edge?.let { rim(it, across, live = false) }.orEmpty()

    private fun rim(edge: Baseline, by: Float, live: Boolean): List<Edge> {
        val c = edge.moved(edge.end, by)
        val d = edge.moved(ORIGIN, by)
        return listOf(
            Edge(ORIGIN, edge.end, labelled = true),
            Edge(edge.end, c, live, labelled = true),
            Edge(c, d),
            Edge(d, ORIGIN),
        )
    }

    /** Straight down to [low], however far across the pit it is. */
    private fun down(low: Vec3, live: Boolean): List<Edge> {
        val above = low.copy(y = 0f)
        val drop = Edge(above, low, live, labelled = true)
        return if (edge == null) listOf(Edge(ORIGIN, above), drop) else listOf(drop)
    }

    private fun sides(): List<Edge> {
        val edge = edge ?: return emptyList()
        val top = listOf(ORIGIN, edge.end, edge.moved(edge.end, across), edge.moved(ORIGIN, across))
        val floor = top.map { it.copy(y = bottom.y) }
        return top.indices.flatMap { listOf(Edge(top[it], floor[it]), Edge(floor[it], floor[(it + 1) % 4])) }
    }

    companion object {
        const val MIN_SIDE = 0.03f
        const val MAX_REACH = 15f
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

/** A line of sight in room coordinates: y is up and the floor is y = 0. */
data class Ray(val origin: Vec3, val direction: Vec3) {
    fun at(t: Float) = Vec3(origin.x + direction.x * t, origin.y + direction.y * t, origin.z + direction.z * t)

    /** Where it comes down onto a level surface, or null when that is out of [reach]. */
    fun onLevel(level: Float, reach: Float): Vec3? {
        // Nearly level aim would land far away and swing wildly.
        if (direction.y > -0.05f || origin.y <= level) return null
        val t = (level - origin.y) / direction.y
        return if (t > reach) null else at(t).copy(y = level)
    }
}

/** A measured edge from the origin to [end], both at the same height. */
class Baseline(val end: Vec3) {
    val length = ORIGIN.distanceTo(end)

    /** At right angles to the edge, along the ground. */
    val inward = Vec3(-end.z / length, 0f, end.x / length)

    /** How far [p] is from the edge's line. Signed, as it can be on either side. */
    fun offsetOf(p: Vec3) = p.x * inward.x + p.z * inward.z

    fun moved(p: Vec3, by: Float) = Vec3(p.x + inward.x * by, p.y, p.z + inward.z * by)
}

val ORIGIN = Vec3(0f, 0f, 0f)

/** An edge to draw. The live edge is the one being measured now. */
data class Edge(val from: Vec3, val to: Vec3, val live: Boolean = false, val labelled: Boolean = false)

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

### `android/app/src/main/java/app/camerameasure/LengthUnit.kt`

```kotlin
package app.camerameasure

import java.util.Locale

/** AR is good to roughly a centimetre, so readings show few decimals. */
enum class LengthUnit(val label: String, private val perMetre: Double, private val decimals: Int, private val metric: Boolean) {
    CM("cm", 100.0, 1, true),
    MM("mm", 1000.0, 0, true),
    M("m", 1.0, 2, true),
    IN("in", 1 / 0.0254, 1, false),
    FT("ft", 1 / 0.3048, 2, false);

    fun next(): LengthUnit = entries[(ordinal + 1) % entries.size]

    fun value(metres: Float): String = String.format(Locale.US, "%,.${decimals}f", metres * perMetre)

    fun format(metres: Float): String = "${value(metres)} $label"

    fun toMetres(value: Float): Float = (value / perMetre).toFloat()

    /** Areas and volumes use whole metres or feet, whatever the length unit. */
    fun formatArea(squareMetres: Float): String =
        if (metric) String.format(Locale.US, "%,.2f m²", squareMetres)
        else String.format(Locale.US, "%,.1f ft²", squareMetres / FOOT / FOOT)

    fun formatVolume(cubicMetres: Float): String =
        if (metric) String.format(Locale.US, "%,.2f m³", cubicMetres)
        else String.format(Locale.US, "%,.0f ft³", cubicMetres / FOOT / FOOT / FOOT)

    /** For digging: cubic metres, or cubic feet with the cubic yards that soil is ordered in. */
    fun formatDigVolume(cubicMetres: Float): String =
        if (metric) String.format(Locale.US, "%,.2f m³", cubicMetres)
        else (cubicMetres / FOOT / FOOT / FOOT).let { String.format(Locale.US, "%,.1f ft³ (%,.2f yd³)", it, it / 27) }

    /** For objects, which are too small for whole feet or metres. */
    fun formatCapacity(cubicMetres: Float): String =
        if (metric) String.format(Locale.US, "%,.1f L", cubicMetres * 1000)
        else String.format(Locale.US, "%,.2f ft³", cubicMetres / FOOT / FOOT / FOOT)

    companion object {
        private const val FOOT = 0.3048f

        fun named(name: String?, fallback: LengthUnit): LengthUnit = entries.find { it.name == name } ?: fallback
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

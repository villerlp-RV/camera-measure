package app.camerameasure

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.PixelCopy
import android.view.View
import android.view.WindowManager
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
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
import java.io.IOException
import java.util.Locale
import kotlin.concurrent.thread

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

/** Shown on screen, so a screenshot tells which build it came from. */
fun Context.versionName(): String = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

/** What can be measured. The measuring screens switch between these. */
enum class Mode(val screen: Class<out ArActivity>, val title: Int) {
    LENGTH(TapeActivity::class.java, R.string.mode_length),
    HEIGHT(HeightActivity::class.java, R.string.mode_height),
    OBJECT(BoxActivity::class.java, R.string.mode_object),
    PIT(PitActivity::class.java, R.string.mode_pit),
    DEPTH(DepthActivity::class.java, R.string.mode_depth),
    ROOM(RoomActivity::class.java, R.string.mode_room),
}

/** Camera permission, the ARCore session and the labels that follow lines. */
abstract class ArActivity : ComponentActivity() {

    protected lateinit var binding: ActivityArBinding
        private set
    protected abstract val renderer: ArRenderer
    protected var unit = LengthUnit.CM
        private set

    /** What AR lengths are multiplied by before they are shown or saved. */
    protected var scale = 1f
        private set

    private val gravityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            renderer.gravity = event.values.copyOf(3)
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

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
        scale = Calibration.get(this)

        binding.surface.apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnClickListener { onAimTapped() }
        }
        binding.controls.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            // The hint above the dial can take one line or several.
            binding.dial.y = binding.top.bottom + 8 * resources.displayMetrics.density
            binding.plan.y = binding.dial.y
        }
        binding.back.setOnClickListener { finish() }
        binding.capture.setOnClickListener { capture() }
        binding.modes.setText(mode.title)
        binding.modes.contentDescription = getString(R.string.mode_choose, getString(mode.title))
        binding.modes.setOnClickListener { chooseMode() }
        binding.hint.setOnLongClickListener {
            diagnosing = !diagnosing
            showDiagnostics()
            true
        }
        showDiagnostics()
        binding.units.setOnClickListener {
            unit = UnitSetting.next(this)
            showState()
            layoutLabels()
        }
    }

    private val mode get() = Mode.entries.first { it.screen == javaClass }

    private fun chooseMode() {
        val list = PopupMenu(this, binding.modes)
        for (choice in Mode.entries) list.menu.add(CHOICES, choice.ordinal, choice.ordinal, choice.title)
        list.menu.setGroupCheckable(CHOICES, true, true)
        list.menu.findItem(mode.ordinal).isChecked = true
        list.setOnMenuItemClickListener { item ->
            val choice = Mode.entries[item.itemId]
            // Something may have been placed while the list was open.
            if (choice != mode && binding.modes.isVisible) {
                startActivity(Intent(this, choice.screen))
                finish()
            }
            true
        }
        list.show()
    }

    protected abstract fun onAimTapped()
    abstract fun showState()

    /** Offers the other modes only before anything is placed, so a tap cannot lose a measurement. */
    protected fun showModes(show: Boolean) {
        binding.modes.isVisible = show
    }

    private fun showDiagnostics() {
        binding.diagnostics.isVisible = diagnosing
        renderer.onDiagnostics = if (diagnosing) { report -> runOnUiThread { showDiagnostics(report) } } else null
    }

    internal fun showDiagnostics(report: Diagnostics) {
        binding.diagnostics.text = getString(
            R.string.diagnostics,
            versionName(),
            report.tracking,
            report.surfaces,
            report.hit,
            report.metres?.let(LengthUnit.M::format) ?: getString(R.string.no_reading),
            report.focusMetres?.let(LengthUnit.M::format)
                ?: report.focusShare?.let { String.format(Locale.US, "near %.0f%%", it * 100) }
                ?: getString(R.string.no_reading),
            report.tilt?.let { String.format(Locale.US, "%.1f°", it) } ?: getString(R.string.no_reading),
            LengthUnit.M.format(report.moved),
            getString(if (report.autofocus) R.string.on else R.string.off),
            getString(if (report.depth) R.string.on else R.string.off),
        )
    }

    private var reading: Float? = null

    protected fun calibrate(scale: Float) {
        this.scale = scale
        Calibration.set(this, scale)
        showState()
        layoutLabels()
    }

    /** [metres] is as AR gave it, before calibration. */
    protected fun showReading(metres: Float?) {
        reading = metres?.times(scale)
        binding.reading.text = reading?.let(unit::value) ?: getString(R.string.no_reading)
        binding.readingUnit.text = unit.label
    }

    /** Said next to the figures in a saved picture, where a mode has something to add. */
    protected open val captureNote: String? = null

    /** The sizes of a finished object, as shown, to be drawn in 3D. */
    internal open val captureBox: BoxSize? = null

    internal fun caption(time: Long): Snapshot.Caption {
        val name = getString(mode.title)
        // A finished object or pit lists its sizes instead of one reading.
        val metres = reading.takeIf { binding.readingRow.isVisible }
        val title = if (metres == null) name else "$name  ${unit.format(metres)}"
        val details = listOfNotNull(
            binding.details.text.toString().takeIf { binding.details.isVisible },
            binding.area.text.toString().takeIf { binding.area.isVisible },
            captureNote,
        )
        val small = listOfNotNull(
            getString(R.string.capture_footer, dateTime(time), versionName()),
            Calibration.describe(scale)?.let { getString(R.string.calibrated, it) },
            binding.diagnostics.text.toString().takeIf { binding.diagnostics.isVisible && it.isNotBlank() },
        )
        return Snapshot.Caption(title, details.joinToString("\n"), small.joinToString("\n"))
    }

    /** Saves the camera view, the lines and the figures, without the buttons. */
    private fun capture() {
        val surface = binding.surface
        if (session == null || surface.width == 0 || !surface.holder.surface.isValid) return
        tick()
        binding.capture.isEnabled = false
        val time = System.currentTimeMillis()
        val caption = caption(time)
        val box = captureBox
        val unit = unit
        // The labels are ordinary views, so the camera surface does not hold them.
        val labels = createBitmap(surface.width, surface.height).also { drawOverlay(Canvas(it)) }
        val camera = createBitmap(surface.width, surface.height)
        PixelCopy.request(surface, camera, { result ->
            if (result == PixelCopy.SUCCESS) {
                // Taken first and described after, so that the phone need not be held still.
                Canvas(camera).drawBitmap(labels, 0f, 0f, null)
                if (isFinishing) return@request
                askForDescription(R.string.describe, "", onCancel = { captured(null) }) { text ->
                    thread { save(camera, caption.copy(description = text), time, box, unit) }
                }
            } else {
                captured(R.string.capture_failed)
            }
        }, Handler(Looper.getMainLooper()))
    }

    /** What lies over the camera view and belongs in a saved picture. */
    internal fun drawOverlay(canvas: Canvas) {
        binding.labels.draw(canvas)
        val dial = binding.dial
        if (dial.isVisible) canvas.withTranslation(dial.x, dial.y) { dial.drawSettled(this) }
    }

    private fun save(scene: Bitmap, caption: Snapshot.Caption, time: Long, box: BoxSize?, unit: LengthUnit) {
        val snapshot = Snapshot(applicationContext)
        try {
            val picture = snapshot.compose(scene, null, caption)
            MeasurementStore(applicationContext).save(
                caption.run { Measurement(time.toString(), time, description, title, details, small, box, unit) }, scene,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                snapshot.saveToGallery(picture, time)
                runOnUiThread { captured(R.string.capture_saved) }
            } else {
                val file = snapshot.saveToShare(picture)
                runOnUiThread {
                    captured(null)
                    if (!isFinishing) PlanExport(this).share(file, Snapshot.TYPE)
                }
            }
        } catch (_: IOException) {
            runOnUiThread { captured(R.string.capture_failed) }
        }
    }

    private fun captured(message: Int?) {
        binding.capture.isEnabled = true
        if (message != null) Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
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
        val sensors = getSystemService(SensorManager::class.java)
        sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
            sensors.registerListener(gravityListener, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        super.onPause()
        getSystemService(SensorManager::class.java).unregisterListener(gravityListener)
        renderer.gravity = null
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
            readLens(created.cameraConfig.cameraId)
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

    /** Finds out what the lens can tell about how close things are. */
    private fun readLens(cameraId: String) {
        try {
            val lens = getSystemService(CameraManager::class.java).getCameraCharacteristics(cameraId)
            val quality = lens.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)
            renderer.focusIsDistance = quality != null &&
                quality != CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED
            renderer.nearestFocus = lens.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
        } catch (_: CameraAccessException) {
            renderer.focusIsDistance = false
            renderer.nearestFocus = null
        }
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
        val dial = binding.dial.takeIf { it.isVisible }
            ?.let { LabelArea(it.x, it.y, it.x + it.width, it.y + it.height) }
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        labelViews.forEachIndexed { i, view ->
            val label = labels.getOrNull(i)
            if (label == null) {
                view.visibility = View.INVISIBLE
                return@forEachIndexed
            }
            val length = unit.format(label.metres * scale)
            view.text = if (label.unsure) getString(R.string.unsure_length, length) else length
            view.textSize = if (label.strong) 24f else 15f
            view.measure(unspecified, unspecified)
            val w = view.measuredWidth.toFloat()
            val h = view.measuredHeight.toFloat()
            val above = LabelPlacement.above(label.line, w, h, 12 * density, area)
            val center = if (above == null || dial == null) above else LabelPlacement.clearOf(above, w, h, dial, margin)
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

    private companion object {
        const val CHOICES = 1

        /** Kept while the app is open, so it stays on when changing modes. */
        var diagnosing = false
    }
}

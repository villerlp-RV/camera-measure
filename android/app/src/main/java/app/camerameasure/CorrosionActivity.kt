package app.camerameasure

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.content.FileProvider
import androidx.core.graphics.scale
import androidx.core.view.isVisible
import app.camerameasure.databinding.ActivityCorrosionBinding
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.max

/** The words for what was found in a photo. */
object Corrosion {
    const val LISTED = 6

    /** A patch this many times longer than the card or paper beside it is measured less surely. */
    private const val FAR = 3f
    private const val SLANTED = 1.25f

    fun title(name: String, patches: List<Patch>, unit: LengthUnit): String =
        patches.firstOrNull()?.let { "$name  ${unit.value(it.length)} × ${unit.format(it.width)}" } ?: name

    fun notes(reference: SizeReference, scale: FlatScale, corners: List<ScreenPoint>, metres: Float, largest: Patch): List<Int> {
        val middle = ScreenPoint(corners.map { it.x }.average().toFloat(), corners.map { it.y }.average().toFloat())
        return listOfNotNull(
            R.string.corrosion_slanted.takeIf { reference != SizeReference.RULER && scale.stretchAt(middle) > SLANTED },
            R.string.corrosion_straight.takeIf { reference == SizeReference.RULER },
            R.string.corrosion_far.takeIf { largest.length > FAR * metres },
        )
    }
}

/**
 * Measures corroded areas from a photo that also shows something of known size, lying flat
 * beside them. AR is not used, as it is too rough for things this small.
 */
class CorrosionActivity : ComponentActivity() {
    internal enum class Step { START, SCALE, OUTLINE }

    private lateinit var binding: ActivityCorrosionBinding
    internal var step = Step.START
        private set
    private var reference = SizeReference.CARD
    private var unit = LengthUnit.IN
    private var photo: Bitmap? = null
    private var finder: PatchFinder? = null
    private var scale: FlatScale? = null
    private var metres = 0f
    private val edits = mutableListOf<PatchEdit>()
    private var adding = true
    internal var patches: List<Patch> = emptyList()
        private set

    private val shared by lazy { File(cacheDir, "shared").apply { mkdirs() } }
    private val taken by lazy { File(shared, "corrosion.jpg") }

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { if (it) use(taken) }
    private val gallery = registerForActivityResult(PickVisualMedia()) { if (it != null) copy(it) }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) openCamera() else say(R.string.photo_permission)
    }
    private val backwards = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = goBack()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCorrosionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.root)
        onBackPressedDispatcher.addCallback(this, backwards)
        // Feet and metres are too coarse here.
        unit = when (val kept = UnitSetting.get(this)) {
            LengthUnit.M -> LengthUnit.CM
            LengthUnit.FT -> LengthUnit.IN
            else -> kept
        }
        savedInstanceState?.getString(KEY_REFERENCE)?.let { name ->
            reference = SizeReference.entries.find { it.name == name } ?: reference
        }
        binding.back.setOnClickListener { if (step == Step.START) finish() else goBack() }
        binding.reference.setOnClickListener { chooseReference() }
        binding.camera.setOnClickListener { takePhoto() }
        binding.gallery.setOnClickListener { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
        binding.next.setOnClickListener { next() }
        binding.view.onEdit = { edit(it) }
        binding.add.setOnClickListener { choose(true) }
        binding.erase.setOnClickListener { choose(false) }
        binding.undo.setOnClickListener {
            edits.removeLastOrNull()
            find()
        }
        binding.units.setOnClickListener {
            unit = UNITS[(UNITS.indexOf(unit) + 1) % UNITS.size]
            showPatches()
        }
        binding.spread.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, byUser: Boolean) = Unit
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = find()
        })
        binding.save.setOnClickListener {
            askForDescription(R.string.describe, "") { save(it) }
        }
        showStep()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_REFERENCE, reference.name)
    }

    private fun goBack() {
        step = if (step == Step.OUTLINE) Step.SCALE else Step.START
        photo?.takeIf { step == Step.SCALE }?.let { binding.view.showHandles(it, zoom(it), binding.view.handles) }
        showStep()
    }

    private fun showStep() {
        backwards.isEnabled = step != Step.START
        binding.view.isVisible = step != Step.START
        binding.start.isVisible = step == Step.START
        binding.next.isVisible = step == Step.SCALE
        binding.outline.isVisible = step == Step.OUTLINE
        binding.reference.text = getString(R.string.reference, getString(reference.label))
        binding.hint.text = when (step) {
            Step.START -> getString(R.string.corrosion_title)
            Step.SCALE -> getString(if (reference == SizeReference.RULER) R.string.corrosion_ends else R.string.corrosion_corners)
            Step.OUTLINE -> getString(
                when {
                    patches.isEmpty() -> R.string.corrosion_none
                    adding -> R.string.corrosion_add
                    else -> R.string.corrosion_erase
                },
            )
        }
    }

    private fun chooseReference() {
        val popup = PopupMenu(this, binding.reference)
        SizeReference.entries.forEach { popup.menu.add(0, it.ordinal, it.ordinal, it.label) }
        popup.setOnMenuItemClickListener {
            use(SizeReference.entries[it.itemId])
            true
        }
        popup.show()
    }

    internal fun use(reference: SizeReference) {
        this.reference = reference
        showStep()
    }

    private fun takePhoto() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera()
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun openCamera() = try {
        taken.delete()
        camera.launch(FileProvider.getUriForFile(this, "$packageName.files", taken))
    } catch (_: ActivityNotFoundException) {
        say(R.string.no_camera_app)
    }

    private fun copy(from: Uri) = try {
        contentResolver.openInputStream(from)?.use { input -> taken.outputStream().use(input::copyTo) }
        use(taken)
    } catch (_: IOException) {
        say(R.string.corrosion_no_photo)
    } catch (_: SecurityException) {
        say(R.string.corrosion_no_photo)
    }

    private fun use(file: File) = try {
        use(uprightPhoto(file, PHOTO_SIDE))
        file.delete()
    } catch (_: IOException) {
        say(R.string.corrosion_no_photo)
    }

    private fun zoom(photo: Bitmap) = PatchFinder.SIDE.toFloat() / max(photo.width, photo.height)

    internal fun use(photo: Bitmap) {
        this.photo = photo
        finder = null
        edits.clear()
        patches = emptyList()
        binding.spread.progress = binding.spread.max / 2
        adding = true
        step = Step.SCALE
        val zoom = zoom(photo)
        val w = photo.width * zoom
        val h = photo.height * zoom
        val handles = if (reference == SizeReference.RULER) {
            listOf(ScreenPoint(w * 0.25f, h * 0.5f), ScreenPoint(w * 0.75f, h * 0.5f))
        } else {
            listOf(0.3f to 0.4f, 0.7f to 0.4f, 0.7f to 0.6f, 0.3f to 0.6f).map { ScreenPoint(w * it.first, h * it.second) }
        }
        binding.view.showHandles(photo, zoom, handles)
        showStep()
    }

    private fun next() {
        if (reference != SizeReference.RULER) return setScale(binding.view.handles, reference.long)
        val box = LengthBox(this, unit, R.string.ruler_length)
        AlertDialog.Builder(this)
            .setTitle(R.string.ruler_ask)
            .setView(box.view)
            .setPositiveButton(R.string.next) { _, _ -> setScale(binding.view.handles, box.metres ?: 0f) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** [metres] is the long side of the card or paper, or the length between the two marks. */
    internal fun setScale(handles: List<ScreenPoint>, metres: Float) {
        val photo = photo ?: return
        val zoom = zoom(photo)
        val whole = ScreenPoint(photo.width * zoom, photo.height * zoom)
        val scale = if (reference == SizeReference.RULER) {
            FlatScale.line(handles[0], handles[1], metres) ?: return say(R.string.ruler_wrong)
        } else {
            FlatScale.rectangle(handles, reference.long, reference.short, whole) ?: return say(R.string.corrosion_crossed)
        }
        this.scale = scale
        this.metres = metres
        binding.view.showHandles(photo, zoom, handles)
        if (finder == null) {
            val small = photo.scale((photo.width * zoom).toInt().coerceAtLeast(1), (photo.height * zoom).toInt().coerceAtLeast(1))
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            finder = PatchFinder(pixels, small.width, small.height)
        }
        step = Step.OUTLINE
        find()
    }

    internal fun edit(points: List<ScreenPoint>) {
        edits += PatchEdit(adding, points)
        find()
    }

    internal fun choose(adding: Boolean) {
        this.adding = adding
        showPatches()
    }

    private fun find() {
        val finder = finder ?: return
        val scale = scale ?: return
        val middle = binding.spread.max / 2f
        val mask = finder.find(binding.view.handles, edits, (binding.spread.progress - middle) / middle)
        patches = finder.patches(mask, scale)
        showPatches()
    }

    private fun showPatches() {
        val finder = finder ?: return
        binding.view.showPatches(patches, unit, adding, finder.brush)
        binding.add.isSelected = adding
        binding.erase.isSelected = !adding
        binding.undo.isEnabled = edits.isNotEmpty()
        binding.units.text = unit.label
        binding.units.contentDescription = getString(R.string.change_unit, unit.label)
        binding.save.isEnabled = patches.isNotEmpty()
        binding.result.isVisible = patches.isNotEmpty()
        binding.result.text = Corrosion.title("", patches, unit).trim()
        binding.area.isVisible = patches.isNotEmpty()
        binding.area.text = listOf(areaText(), noteText()).filter { it.isNotEmpty() }.joinToString("\n")
        showStep()
    }

    private fun areaText(): String {
        val total = unit.formatSmallArea(patches.sumOf { it.area.toDouble() }.toFloat())
        return if (patches.size < 2) getString(R.string.corrosion_area, total)
        else getString(R.string.corrosion_areas, patches.size, total)
    }

    private fun noteText(): String {
        val largest = patches.firstOrNull() ?: return ""
        val scale = scale ?: return ""
        return Corrosion.notes(reference, scale, binding.view.handles, metres, largest).joinToString("\n") { getString(it) }
    }

    /** Every patch has a line of its own, up to a limit, when there is more than one. */
    private fun details(): String {
        val lines = if (patches.size < 2) emptyList() else patches.take(Corrosion.LISTED).mapIndexed { i, it ->
            "${i + 1}.  ${unit.value(it.length)} × ${unit.format(it.width)},  ${unit.formatSmallArea(it.area)}"
        }
        val known = getString(R.string.corrosion_scaled, getString(reference.label))
        return (listOf(areaText()) + lines + known + noteText()).filter { it.isNotEmpty() }.joinToString("\n")
    }

    internal fun measurement(description: String, time: Long): Pair<Measurement, Bitmap>? {
        val photo = photo ?: return null
        val picture = photo.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        PatchDrawing(picture.width / 390f).draw(Canvas(picture), patches, 1 / zoom(photo), unit)
        val title = Corrosion.title(getString(R.string.corrosion_name), patches, unit)
        val small = getString(R.string.capture_footer, dateTime(time), versionName())
        return Measurement(time.toString(), time, description, title, details(), small, unit = unit) to picture
    }

    private fun save(description: String) {
        val (measurement, picture) = measurement(description, System.currentTimeMillis()) ?: return
        binding.save.isEnabled = false
        thread {
            val saved = try {
                MeasurementStore(applicationContext).save(measurement, picture)
                true
            } catch (_: IOException) {
                false
            }
            runOnUiThread {
                binding.save.isEnabled = true
                if (!saved) return@runOnUiThread say(R.string.save_failed_measurement)
                if (isFinishing) return@runOnUiThread
                startActivity(
                    Intent(this, MeasurementActivity::class.java)
                        .putExtra(MeasurementActivity.EXTRA_MEASUREMENT, measurement.id),
                )
                finish()
            }
        }
    }

    private fun say(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private companion object {
        const val KEY_REFERENCE = "reference"
        const val PHOTO_SIDE = 1200
        val UNITS = listOf(LengthUnit.IN, LengthUnit.CM, LengthUnit.MM)
    }
}

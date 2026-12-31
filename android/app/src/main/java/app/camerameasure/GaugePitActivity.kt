package app.camerameasure

import android.Manifest
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import app.camerameasure.databinding.ActivityGaugePitBinding
import java.io.File
import java.io.IOException
import java.util.UUID

/** Adds a pit read off a gauge, or changes one. The dial shows what was typed, to compare with the gauge. */
class GaugePitActivity : ComponentActivity() {
    private lateinit var binding: ActivityGaugePitBinding
    private lateinit var store: GaugeStore
    private lateinit var inspection: Inspection
    private var pit: GaugePit? = null
    private lateinit var depthBox: GaugeBox
    private val unit get() = depthBox.unit

    /** A new photo waits in the cache until the pit is saved. */
    private var hasNewPhoto = false
    private val shared by lazy { File(cacheDir, "shared").apply { mkdirs() } }
    private val taken by lazy { File(shared, "pit-taken.jpg") }
    private val newPhoto by lazy { File(shared, "pit-photo.jpg") }

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { if (it) useTaken() }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) openCamera() else say(R.string.photo_permission)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = GaugeStore(this)
        inspection = intent.getStringExtra(InspectionActivity.EXTRA_INSPECTION)?.let(store::find) ?: return finish()
        val pitId = intent.getStringExtra(EXTRA_PIT)
        pit = inspection.pits.find { it.id == pitId }
        if (pitId != null && pit == null) return finish()
        binding = ActivityGaugePitBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.root)
        val pit = pit
        binding.name.text =
            if (pit == null) getString(R.string.add_pit) else getString(R.string.pit_number, inspection.number(pit))
        depthBox = GaugeBox(binding.depth, GaugeUnit.get(this))
        showUnit()
        // After a rotation, Android puts back what was typed over these.
        if (pit != null) {
            depthBox.set(pit.depth)
            binding.position.setText(pit.position)
            binding.note.setText(pit.note)
        }
        hasNewPhoto = savedInstanceState?.getBoolean(KEY_PHOTO) == true && newPhoto.exists()
        binding.delete.isVisible = pit != null
        binding.back.setOnClickListener { finish() }
        binding.depth.doAfterTextChanged { showDepth() }
        binding.unit.setOnClickListener {
            depthBox.change(unit.other())
            GaugeUnit.set(this, unit)
            showUnit()
            showDepth()
        }
        binding.photo.setOnClickListener { takePhoto() }
        binding.save.setOnClickListener { save() }
        binding.delete.setOnClickListener { askToDelete() }
        showDepth()
        showPhoto()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PHOTO, hasNewPhoto)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (::binding.isInitialized) showDepth()
    }

    private fun showUnit() {
        val label = depthBox.unit.label
        binding.depthLabel.text = getString(R.string.pit_depth_in, label)
        binding.unit.text = label
        binding.unit.contentDescription = getString(R.string.change_unit, label)
    }

    private fun showDepth() {
        val depth = depthBox.depth
        val ok = GaugeCheck.depth(depth, inspection.wall) == GaugeCheck.Result.OK
        binding.dial.show(depth?.takeIf { ok }?.let(GaugeUnit::metres), unit.dial, live = true)
        val text = depth?.let(unit::format) ?: getString(R.string.no_reading)
        binding.dial.contentDescription = getString(R.string.depth_dial, text)
        val left = depth?.takeIf { ok }?.let { inspection.remaining(GaugePit("", 0, it)) }
        binding.left.isVisible = left != null
        if (left != null) binding.left.text = getString(R.string.wall_left, unit.format(left))
    }

    private fun showPhoto() {
        val old = pit?.takeIf { it.hasPhoto }?.let { store.photo(inspection.id, it.id) }
        val file = if (hasNewPhoto) newPhoto else old
        binding.picture.isVisible = file != null
        if (file != null) binding.picture.setImageBitmap(GaugeStore.decode(file, 600))
        binding.photo.setText(if (file == null) R.string.take_photo else R.string.retake_photo)
    }

    private fun takePhoto() {
        // The camera app may be used only when this app has the camera permission too, as it asks for it elsewhere.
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

    private fun useTaken() = try {
        useTaken(taken)
    } catch (_: IOException) {
        say(R.string.photo_failed)
    }

    /** Turns the photo upright and makes it smaller, then keeps it until the pit is saved. */
    @Throws(IOException::class)
    internal fun useTaken(file: File) {
        val full = GaugeStore.decode(file, PHOTO_SIDE) ?: throw IOException("No photo was taken")
        val degrees = when (
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val zoom = minOf(1f, PHOTO_SIDE.toFloat() / minOf(full.width, full.height))
        val turn = Matrix().apply {
            postScale(zoom, zoom)
            postRotate(degrees)
        }
        val upright = Bitmap.createBitmap(full, 0, 0, full.width, full.height, turn, true)
        newPhoto.outputStream().use {
            if (!upright.compress(Bitmap.CompressFormat.JPEG, 88, it)) throw IOException("Could not write the photo")
        }
        file.delete()
        hasNewPhoto = true
        showPhoto()
    }

    private fun save() {
        val depth = depthBox.depth
        when (GaugeCheck.depth(depth, inspection.wall)) {
            GaugeCheck.Result.NOT_A_NUMBER -> return say(R.string.type_depth)
            GaugeCheck.Result.TOO_DEEP -> return say(R.string.depth_too_deep)
            GaugeCheck.Result.THROUGH_THE_WALL -> return say(R.string.depth_through_wall)
            GaugeCheck.Result.OK -> Unit
        }
        val old = pit ?: GaugePit(UUID.randomUUID().toString(), System.currentTimeMillis(), 0)
        val changed = old.copy(
            depth = depth ?: return,
            position = binding.position.text.toString().trim(),
            note = binding.note.text.toString().trim(),
            hasPhoto = old.hasPhoto || hasNewPhoto,
        )
        try {
            if (hasNewPhoto) newPhoto.copyTo(store.photo(inspection.id, changed.id), overwrite = true)
            store.save(inspection.with(changed))
            newPhoto.delete()
            finish()
        } catch (_: IOException) {
            say(R.string.gauge_save_failed)
        }
    }

    private fun askToDelete() {
        val pit = pit ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_pit)
            .setMessage(R.string.delete_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                try {
                    store.save(inspection.without(pit.id))
                    store.photo(inspection.id, pit.id).delete()
                    finish()
                } catch (_: IOException) {
                    say(R.string.gauge_save_failed)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun say(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    companion object {
        const val EXTRA_PIT = "pit"
        private const val KEY_PHOTO = "photo"
        private const val PHOTO_SIDE = 1200
    }
}

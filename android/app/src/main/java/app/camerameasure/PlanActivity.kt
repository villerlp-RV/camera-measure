package app.camerameasure

import android.app.AlertDialog
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import app.camerameasure.databinding.ActivityPlanBinding
import app.camerameasure.databinding.FigureRowBinding
import java.io.File
import java.io.IOException

/** A saved room: its plan, 3D view and figures, with sharing. */
class PlanActivity : ComponentActivity() {
    private lateinit var binding: ActivityPlanBinding
    private lateinit var store: RoomStore
    private lateinit var room: Room
    private var unit = LengthUnit.CM
    private val export = PlanExport(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = RoomStore(this)
        room = intent.getStringExtra(EXTRA_ROOM)?.let(store::find) ?: return finish()
        unit = UnitSetting.get(this)
        binding = ActivityPlanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.root)

        binding.back.setOnClickListener { finish() }
        binding.flat.setOnClickListener { show3d(false) }
        binding.solid.setOnClickListener { show3d(true) }
        binding.units.setOnClickListener {
            unit = UnitSetting.next(this)
            showRoom()
        }
        binding.rename.setOnClickListener { askForName() }
        binding.delete.setOnClickListener { askToDelete() }
        binding.sharePdf.setOnClickListener { share("application/pdf") { export.pdf(room, unit) } }
        binding.sharePicture.setOnClickListener { share("image/png") { export.picture(room, unit) } }
        show3d(savedInstanceState?.getBoolean(KEY_SOLID) == true)
        showRoom()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::binding.isInitialized) outState.putBoolean(KEY_SOLID, binding.drawing.solid)
    }

    private fun show3d(solid: Boolean) {
        binding.drawing.solid = solid
        binding.flat.isSelected = !solid
        binding.solid.isSelected = solid
    }

    private fun showRoom() {
        binding.name.text = room.name
        binding.time.text = dateTime(room.createdAt)
        binding.description.text = room.description
        binding.description.isVisible = room.description.isNotBlank()
        binding.guessed.isVisible = room.guessed.isNotEmpty()
        binding.drawing.room = room
        binding.drawing.unit = unit
        binding.figures.removeAllViews()
        for ((name, value) in export.figures(room, unit)) {
            val row = FigureRowBinding.inflate(layoutInflater, binding.figures, true)
            row.name.text = name
            row.value.text = value
        }
    }

    private fun share(type: String, make: () -> File) = try {
        export.share(make(), type)
    } catch (_: IOException) {
        Toast.makeText(this, R.string.share_failed, Toast.LENGTH_LONG).show()
    }

    private fun askForName() {
        val input = EditText(this).apply {
            setText(room.name)
            setSingleLine()
            setSelectAllOnFocus(true)
        }
        val description = descriptionBox(room.description)
        val margin = (20 * resources.displayMetrics.density).toInt()
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margin, margin / 2, margin, 0)
            addView(input)
            addView(description)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.edit_room)
            .setView(fields)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim().ifEmpty { room.name }
                change(name, description.text.toString().trim())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    internal fun change(name: String, description: String) {
        val renamed = room.copy(name = name, description = description)
        try {
            store.save(renamed)
            room = renamed
            showRoom()
        } catch (_: IOException) {
            Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun askToDelete() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, room.name))
            .setMessage(R.string.delete_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                store.delete(room.id)
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_ROOM = "room"
        private const val KEY_SOLID = "solid"
    }
}

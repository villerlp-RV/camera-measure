package app.camerameasure

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import app.camerameasure.databinding.ActivityGaugeLogBinding
import app.camerameasure.databinding.DialogInspectionBinding
import app.camerameasure.databinding.InspectionRowBinding
import java.io.IOException
import java.util.UUID

/** Every pit inspection, and a way to start one. */
class GaugeLogActivity : ComponentActivity() {
    private lateinit var binding: ActivityGaugeLogBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGaugeLogBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.root)
        binding.back.setOnClickListener { finish() }
        binding.add.setOnClickListener { askForInspection(null, ::start) }
    }

    override fun onResume() {
        super.onResume()
        val unit = GaugeUnit.get(this)
        val inspections = GaugeStore(this).all()
        binding.empty.isVisible = inspections.isEmpty()
        binding.inspections.removeAllViews()
        for (inspection in inspections) {
            val row = InspectionRowBinding.inflate(layoutInflater, binding.inspections, true)
            row.name.text = inspection.name
            val deepest = inspection.deepest?.let { getString(R.string.deepest_is, unit.format(it.depth)) }
            val pits = resources.getQuantityString(R.plurals.pits, inspection.pits.size, inspection.pits.size)
            row.details.text = listOfNotNull(pits, deepest).joinToString(", ") + "\n" + dateTime(inspection.createdAt)
            row.root.setOnClickListener { open(inspection.id) }
        }
    }

    internal fun start(inspection: Inspection) {
        try {
            GaugeStore(this).save(inspection)
            open(inspection.id)
        } catch (_: IOException) {
            Toast.makeText(this, R.string.gauge_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun open(id: String) =
        startActivity(Intent(this, InspectionActivity::class.java).putExtra(InspectionActivity.EXTRA_INSPECTION, id))
}

/** Asks for what is known about the part. [old] is null for a new inspection. */
fun Activity.askForInspection(old: Inspection?, onSave: (Inspection) -> Unit) {
    val form = DialogInspectionBinding.inflate(layoutInflater)
    val wallBox = GaugeBox(form.wall, GaugeUnit.get(this))
    val minimumBox = GaugeBox(form.minimum, GaugeUnit.get(this))
    fun label() {
        val unit = wallBox.unit.label
        form.wallLabel.text = getString(R.string.with_unit, getString(R.string.wall_thickness), unit)
        form.minimumLabel.text = getString(R.string.with_unit, getString(R.string.minimum_wall), unit)
        form.unit.text = unit
        form.unit.contentDescription = getString(R.string.change_unit, unit)
    }
    label()
    form.unit.setOnClickListener {
        for (box in listOf(wallBox, minimumBox)) box.change(box.unit.other())
        label()
    }
    if (old != null) {
        form.name.setText(old.name)
        form.about.setText(old.description)
        form.gauge.setText(old.gauge)
        wallBox.set(old.wall)
        minimumBox.set(old.minimum)
    }
    val dialog = AlertDialog.Builder(this)
        .setTitle(if (old == null) R.string.new_inspection else R.string.edit_inspection)
        .setView(form.root)
        .setPositiveButton(R.string.save, null)
        .setNegativeButton(R.string.cancel, null)
        .show()
    // Set here so that a mistake can be put right without typing it all again.
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val wall = wallBox.depth
        val minimum = minimumBox.depth
        val deepest = old?.deepest?.depth ?: 0
        val problem = when {
            wallBox.text.isNotEmpty() && wall == null || minimumBox.text.isNotEmpty() && minimum == null -> R.string.not_a_number
            wall != null && wall > MAX_WALL -> R.string.wall_too_thick
            wall != null && wall < deepest -> R.string.wall_under_pit
            wall != null && minimum != null && minimum > wall -> R.string.minimum_over_wall
            else -> null
        }
        if (problem != null) {
            Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
            return@setOnClickListener
        }
        GaugeUnit.set(this, wallBox.unit)
        val now = System.currentTimeMillis()
        val base = old ?: Inspection(UUID.randomUUID().toString(), now, "")
        onSave(
            base.copy(
                name = form.name.text.toString().trim().ifEmpty { getString(R.string.inspection_unnamed) },
                description = form.about.text.toString().trim(),
                gauge = form.gauge.text.toString().trim(),
                wall = wall,
                minimum = minimum,
            ),
        )
        dialog.dismiss()
    }
}

/** 12 in. */
private const val MAX_WALL = 3_048_000L

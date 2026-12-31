package app.camerameasure

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import app.camerameasure.databinding.ActivityInspectionBinding
import app.camerameasure.databinding.FigureRowBinding
import app.camerameasure.databinding.MeasurementRowBinding
import java.io.IOException

/** One part: its deepest pit on a dial, the figures, and every pit. */
class InspectionActivity : ComponentActivity() {
    private lateinit var binding: ActivityInspectionBinding
    private lateinit var store: GaugeStore
    private lateinit var inspection: Inspection
    private var unit = GaugeUnit.INCH

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = GaugeStore(this)
        inspection = intent.getStringExtra(EXTRA_INSPECTION)?.let(store::find) ?: return finish()
        binding = ActivityInspectionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.root)
        binding.back.setOnClickListener { finish() }
        binding.units.setOnClickListener {
            GaugeUnit.set(this, unit.other())
            show()
        }
        binding.add.setOnClickListener { openPit(null) }
        binding.edit.setOnClickListener { askForInspection(inspection, ::change) }
        binding.delete.setOnClickListener { askToDelete() }
        binding.share.setOnClickListener { share() }
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        inspection = store.find(inspection.id) ?: return finish()
        show()
    }

    private fun show() {
        unit = GaugeUnit.get(this)
        binding.name.text = inspection.name
        binding.time.text = dateTime(inspection.createdAt)
        binding.description.text = inspection.description
        binding.description.isVisible = inspection.description.isNotBlank()
        val deepest = inspection.deepest
        val none = getString(R.string.no_reading)
        binding.dial.show(deepest?.depth?.let(GaugeUnit::metres), unit.dial, live = false)
        binding.dial.contentDescription = getString(R.string.depth_dial, deepest?.let { unit.format(it.depth) } ?: none)
        binding.deepest.text = deepest?.let { unit.format(it.depth) } ?: none
        binding.warning.isVisible = deepest != null && inspection.isBelowMinimum(deepest)
        binding.figures.removeAllViews()
        val figures = listOfNotNull(
            R.string.pits_measured to inspection.pits.size.toString(),
            inspection.average?.let { R.string.average_depth to unit.format(it) },
            R.string.wall_thickness to (inspection.wall?.let(unit::format) ?: none),
            deepest?.let(inspection::remaining)?.let { R.string.least_remaining to unit.format(it) },
            inspection.minimum?.let { R.string.minimum_wall to unit.format(it) },
            inspection.gauge.ifBlank { null }?.let { R.string.gauge_number to it },
        )
        for ((name, value) in figures) {
            val row = FigureRowBinding.inflate(layoutInflater, binding.figures, true)
            row.name.setText(name)
            row.value.text = value
        }
        binding.share.isEnabled = inspection.pits.isNotEmpty()
        binding.pits.removeAllViews()
        for (pit in inspection.pits.asReversed()) {
            val row = MeasurementRowBinding.inflate(layoutInflater, binding.pits, true)
            row.name.text = getString(R.string.pit_title, inspection.number(pit), unit.format(pit.depth))
            row.details.text = listOfNotNull(
                pit.position.ifBlank { null },
                inspection.remaining(pit)?.let { getString(R.string.wall_left, unit.format(it)) },
                getString(R.string.below_minimum).takeIf { inspection.isBelowMinimum(pit) },
                dateTime(pit.createdAt),
            ).joinToString("\n")
            row.thumbnail.isVisible = pit.hasPhoto
            if (pit.hasPhoto) row.thumbnail.setImageBitmap(store.picture(inspection.id, pit.id, 160))
            row.root.setOnClickListener { openPit(pit.id) }
        }
    }

    private fun openPit(id: String?) = startActivity(
        Intent(this, GaugePitActivity::class.java)
            .putExtra(EXTRA_INSPECTION, inspection.id)
            .putExtra(GaugePitActivity.EXTRA_PIT, id),
    )

    internal fun change(changed: Inspection) {
        try {
            store.save(changed)
            inspection = changed
            show()
        } catch (_: IOException) {
            Toast.makeText(this, R.string.gauge_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun share() = try {
        PlanExport(this).share(GaugeReport(this, inspection, unit).pdf(), "application/pdf")
    } catch (_: IOException) {
        Toast.makeText(this, R.string.share_failed, Toast.LENGTH_LONG).show()
    }

    private fun askToDelete() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_title, inspection.name))
            .setMessage(R.string.delete_inspection_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                store.delete(inspection)
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_INSPECTION = "inspection"
    }
}

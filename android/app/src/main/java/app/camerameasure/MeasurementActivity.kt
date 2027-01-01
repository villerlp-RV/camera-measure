package app.camerameasure

import android.app.AlertDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import app.camerameasure.databinding.ActivityMeasurementBinding
import java.io.IOException

/** A saved measurement: its picture, figures, description and time. */
class MeasurementActivity : ComponentActivity() {
    private lateinit var binding: ActivityMeasurementBinding
    private lateinit var store: MeasurementStore
    private lateinit var measurement: Measurement

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = MeasurementStore(this)
        measurement = intent.getStringExtra(EXTRA_MEASUREMENT)?.let(store::find) ?: return finish()
        binding = ActivityMeasurementBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.root)
        binding.back.setOnClickListener { finish() }
        binding.picture.setImageBitmap(store.picture(measurement.id))
        val box = measurement.box
        binding.solid.isVisible = box != null
        if (box != null) binding.solid.show(box, measurement.unit)
        binding.edit.setOnClickListener {
            askForDescription(R.string.edit_description, measurement.description) { describe(it) }
        }
        binding.share.setOnClickListener { share() }
        binding.report.setOnClickListener { shareReport() }
        binding.delete.setOnClickListener { askToDelete() }
        show()
    }

    private fun show() {
        binding.name.text = measurement.title
        binding.description.text = measurement.description.ifBlank { getString(R.string.no_description) }
        binding.time.text = dateTime(measurement.createdAt)
        binding.details.text = measurement.details
        binding.details.isVisible = measurement.details.isNotBlank()
    }

    internal fun describe(text: String) {
        val changed = measurement.copy(description = text)
        try {
            store.update(changed)
            measurement = changed
            show()
        } catch (_: IOException) {
            Toast.makeText(this, R.string.save_failed_measurement, Toast.LENGTH_LONG).show()
        }
    }

    private fun share() {
        val picture = store.picture(measurement.id)
        try {
            if (picture == null) throw IOException("The picture is missing")
            val snapshot = Snapshot(this)
            val caption = measurement.run { Snapshot.Caption(title, details, small, description) }
            PlanExport(this).share(snapshot.saveToShare(snapshot.compose(picture, null, caption)), Snapshot.TYPE)
        } catch (_: IOException) {
            Toast.makeText(this, R.string.share_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun shareReport() = try {
        val report = MeasurementReport(this, measurement, store.picture(measurement.id))
        PlanExport(this).share(report.pdf(), "application/pdf")
    } catch (_: IOException) {
        Toast.makeText(this, R.string.share_failed, Toast.LENGTH_LONG).show()
    }

    private fun askToDelete() {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_measurement)
            .setMessage(R.string.delete_measurement_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                store.delete(measurement.id)
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_MEASUREMENT = "measurement"
    }
}

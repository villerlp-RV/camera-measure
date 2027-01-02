package app.camerameasure

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import app.camerameasure.databinding.ActivityMainBinding
import app.camerameasure.databinding.MeasurementRowBinding
import app.camerameasure.databinding.RoomRowBinding

/** The start screen: choose what to measure, or open a saved room. */
class MainActivity : ComponentActivity() {
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        fillScreen(binding.root)
        binding.tape.setOnClickListener { startActivity(Intent(this, TapeActivity::class.java)) }
        binding.gauge.setOnClickListener { startActivity(Intent(this, GaugeLogActivity::class.java)) }
        binding.corrosion.setOnClickListener { startActivity(Intent(this, CorrosionActivity::class.java)) }
        binding.height.setOnClickListener { startActivity(Intent(this, HeightActivity::class.java)) }
        binding.object3d.setOnClickListener { startActivity(Intent(this, BoxActivity::class.java)) }
        binding.pit.setOnClickListener { startActivity(Intent(this, PitActivity::class.java)) }
        binding.depth.setOnClickListener { startActivity(Intent(this, DepthActivity::class.java)) }
        binding.room.setOnClickListener { startActivity(Intent(this, RoomActivity::class.java)) }
    }

    override fun onResume() {
        super.onResume()
        val version = getString(R.string.version, versionName())
        val calibrated = Calibration.describe(Calibration.get(this))?.let { getString(R.string.calibrated, it) }
        binding.version.text = listOfNotNull(version, calibrated).joinToString("\n")
        showMeasurements()
        val unit = UnitSetting.get(this)
        val rooms = RoomStore(this).all()
        binding.empty.isVisible = rooms.isEmpty()
        binding.rooms.removeAllViews()
        for (room in rooms) {
            val row = RoomRowBinding.inflate(layoutInflater, binding.rooms, true)
            row.name.text = room.name
            row.details.text = getString(
                R.string.room_details,
                unit.formatArea(room.floorArea),
                dateTime(room.createdAt),
            )
            row.thumbnail.room = room
            row.root.setOnClickListener {
                startActivity(Intent(this, PlanActivity::class.java).putExtra(PlanActivity.EXTRA_ROOM, room.id))
            }
        }
    }

    private fun showMeasurements() {
        val store = MeasurementStore(this)
        val measurements = store.all()
        binding.noMeasurements.isVisible = measurements.isEmpty()
        binding.measurements.removeAllViews()
        for (measurement in measurements) {
            val row = MeasurementRowBinding.inflate(layoutInflater, binding.measurements, true)
            val time = dateTime(measurement.createdAt)
            // The description leads when there is one, as that is what people look for.
            val described = measurement.description.isNotBlank()
            row.name.text = if (described) measurement.description else measurement.title
            row.details.text = if (described) "${measurement.title}\n$time" else time
            row.thumbnail.setImageBitmap(store.thumbnail(measurement.id))
            row.root.setOnClickListener {
                startActivity(
                    Intent(this, MeasurementActivity::class.java)
                        .putExtra(MeasurementActivity.EXTRA_MEASUREMENT, measurement.id),
                )
            }
        }
    }
}

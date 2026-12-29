package app.camerameasure

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.core.view.isVisible
import app.camerameasure.databinding.ActivityMainBinding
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
                DateUtils.formatDateTime(this, room.createdAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH),
            )
            row.thumbnail.room = room
            row.root.setOnClickListener {
                startActivity(Intent(this, PlanActivity::class.java).putExtra(PlanActivity.EXTRA_ROOM, room.id))
            }
        }
    }
}

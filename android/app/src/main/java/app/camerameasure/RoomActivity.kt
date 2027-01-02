package app.camerameasure

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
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

    /** Whether the walls were found by scanning, which is said in the room's description. */
    private var scanned = false

    private val confirmExit = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = askToLeave()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, confirmExit)
        binding.back.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.primary.setOnClickListener { if (state.scanning) finishScan() else onAimTapped() }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { if (state.scanning) renderer.stopScan() else renderer.undo() }
        binding.extra.setOnClickListener {
            when (state.step) {
                RoomCapture.Step.CORNERS -> if (state.corners == 0) startScan() else renderer.close()
                RoomCapture.Step.HEIGHT -> askForHeight()
                RoomCapture.Step.OPENINGS -> save()
            }
        }
        binding.door.setOnClickListener { renderer.choose(OpeningKind.DOOR) }
        binding.window.setOnClickListener { renderer.choose(OpeningKind.WINDOW) }
        showState()
    }

    override fun onAimTapped() {
        if (!state.aiming || state.scanning) return
        tick()
        renderer.place()
    }

    override fun showState() {
        val step = state.step
        val openings = step == RoomCapture.Step.OPENINGS
        confirmExit.isEnabled = state.corners > 0 || state.scanning
        showModes(state.corners == 0 && !state.scanning)
        // Marking every corner by hand again makes it an ordinary room.
        if (state.corners == 0 && !state.scanning && state.problem == Problem.NONE) scanned = false
        showPlan()
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.reading.isVisible = !state.scanning
        binding.readingUnit.isVisible = !state.scanning
        val area = state.floorArea?.let { unit.formatArea(it * scale * scale) }
        binding.area.isVisible = area != null
        if (area != null) {
            binding.area.text =
                getString(
                    when {
                        state.guessed -> R.string.area_guessed
                        step == RoomCapture.Step.CORNERS -> R.string.area_so_far
                        else -> R.string.area_is
                    },
                    area,
                )
        }
        binding.secondary.isVisible = state.corners > 0 || state.scanning
        binding.secondary.setText(if (state.scanning) R.string.scan_stop else R.string.undo)
        binding.primary.isEnabled = if (state.scanning) state.aiming && state.scan != null else state.aiming
        binding.primary.setText(
            when {
                state.scanning -> R.string.scan_finish
                step == RoomCapture.Step.CORNERS -> when {
                    state.closes -> R.string.close_room
                    state.rising -> R.string.set_height
                    else -> R.string.add_corner
                }
                step == RoomCapture.Step.HEIGHT -> R.string.set_height
                state.openingStarted -> R.string.set_second_corner
                else -> R.string.set_first_corner
            },
        )
        binding.extra.isVisible = when (step) {
            RoomCapture.Step.CORNERS -> !state.scanning && (state.corners == 0 || state.corners >= 3 && !state.closes)
            else -> !state.openingStarted
        }
        binding.extra.setText(
            when (step) {
                RoomCapture.Step.CORNERS -> if (state.corners == 0) R.string.scan_room else R.string.close_room
                RoomCapture.Step.HEIGHT -> R.string.type_height
                RoomCapture.Step.OPENINGS -> R.string.save_room
            },
        )
        binding.kinds.isVisible = openings
        binding.door.isSelected = state.kind == OpeningKind.DOOR
        binding.window.isSelected = state.kind == OpeningKind.WINDOW
    }

    /** A small plan of what the scan has found, as the phone only sees part of the room at once. */
    private fun showPlan() {
        val scan = state.scan?.takeIf { state.scanning }
        binding.plan.isVisible = scan != null
        if (scan != null) binding.plan.room = Room("", "", 0, scan.corners, scan.height ?: 0f, guessed = scan.guessed)
    }

    private fun startScan() {
        tick()
        renderer.startScan()
    }

    private fun finishScan() {
        val scan = state.scan ?: return
        if (scan.seen.all { it }) return keepScan()
        AlertDialog.Builder(this)
            .setTitle(R.string.scan_partly)
            .setMessage(R.string.scan_partly_message)
            .setPositiveButton(R.string.scan_more, null)
            .setNegativeButton(R.string.scan_anyway) { _, _ -> keepScan() }
            .show()
    }

    private fun keepScan() {
        tick()
        scanned = true
        renderer.finishScan()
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
        val input = LengthBox(this, unit, R.string.mode_height)
        AlertDialog.Builder(this)
            .setTitle(R.string.type_height)
            .setView(input.view)
            .setPositiveButton(R.string.set_height) { _, _ ->
                val value = input.metres
                if (value == null) explain(RoomCapture.Placed.TOO_SMALL) else renderer.enterHeight(value / scale)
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
                    val note = if (scanned) getString(R.string.scan_note) else ""
                    store.save(room.scaled(scale).copy(description = note))
                    startActivity(Intent(this, PlanActivity::class.java).putExtra(PlanActivity.EXTRA_ROOM, room.id))
                    finish()
                } catch (_: IOException) {
                    Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

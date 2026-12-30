package app.camerameasure

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.core.view.isVisible

/** Measures the length between two points. */
class TapeActivity : ArActivity() {
    override val renderer by lazy {
        TapeRenderer(
            resources.displayMetrics.density,
            onLabels = { runOnUiThread { showLabels(it) } },
            onState = {
                runOnUiThread {
                    state = it
                    showState()
                }
            },
        )
    }
    internal var state = TapeState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener { if (state.done) renderer.clear() else onAimTapped() }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        binding.extra.setText(R.string.calibrate)
        binding.extra.setOnClickListener { askToCalibrate() }
        showState()
    }

    override val captureNote get() = R.string.hint_doubtful.takeIf { state.done && state.doubtful }

    override fun onAimTapped() {
        if (!state.aiming || state.done) return
        tick()
        renderer.placePoint()
    }

    override fun showState() {
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.secondary.isVisible = state.placed > 0
        showModes(state.placed == 0)
        binding.extra.isVisible = state.placed != 1
        binding.primary.isEnabled = state.done || state.aiming
        binding.primary.setText(
            when (state.placed) {
                0 -> R.string.set_point_1
                1 -> R.string.set_point_2
                else -> R.string.new_measurement
            },
        )
    }

    /** Asks for the real length of what was just measured, or says how to begin. */
    private fun askToCalibrate() {
        val measured = state.metres.takeIf { state.done }
        val shown = AlertDialog.Builder(this).setTitle(R.string.calibrate).setNegativeButton(R.string.cancel, null)
        Calibration.describe(scale)?.let { now ->
            shown.setNeutralButton(getString(R.string.calibrate_reset, now)) { _, _ -> calibrate(1f) }
        }
        if (measured == null || measured < Calibration.MIN_LENGTH) {
            shown.setMessage(if (measured == null) R.string.calibrate_how else R.string.calibrate_too_short).show()
            return
        }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = getString(R.string.calibrate_real, unit.label)
        }
        shown.setMessage(getString(R.string.calibrate_ask, unit.format(measured * scale)))
            .setView(input)
            .setPositiveButton(R.string.calibrate) { _, _ -> finishCalibrating(measured, input.text.toString()) }
            .show()
    }

    internal fun finishCalibrating(measured: Float, typed: String) {
        val actual = typed.replace(',', '.').toFloatOrNull() ?: 0f
        val message = when (val result = Calibration.work(measured, unit.toMetres(actual))) {
            is Calibration.Result.Good -> {
                calibrate(result.scale)
                R.string.calibrate_done
            }
            Calibration.Result.TooShort -> R.string.calibrate_too_short
            Calibration.Result.TooFarOff -> R.string.calibrate_too_far
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}

package app.camerameasure

import android.app.AlertDialog
import android.os.Bundle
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

    override val captureNote get() = doubt()

    private fun doubt(): String? = state.changedTo?.takeIf { state.done }
        ?.let { getString(R.string.hint_doubtful, unit.format(it * scale)) }

    override fun onAimTapped() {
        if (!state.aiming || state.done) return
        tick()
        renderer.placePoint()
    }

    override fun showState() {
        binding.hint.text = doubt()?.takeIf { state.problem == Problem.NONE } ?: getString(state.hint)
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
        val refusal = when {
            measured == null -> R.string.calibrate_how
            state.doubtful -> R.string.calibrate_doubtful
            measured < Calibration.MIN_LENGTH -> R.string.calibrate_too_short
            else -> null
        }
        if (measured == null || refusal != null) {
            shown.setMessage(refusal ?: R.string.calibrate_how).show()
            return
        }
        val input = LengthBox(this, unit, R.string.calibrate_real)
        shown.setMessage(getString(R.string.calibrate_ask, unit.format(measured * scale)))
            .setView(input.view)
            .setPositiveButton(R.string.calibrate) { _, _ -> finishCalibrating(measured, input.metres) }
            .show()
    }

    internal fun finishCalibrating(measured: Float, actual: Float?) {
        // AR can change its mind while the length is being typed.
        val message = if (state.doubtful) R.string.calibrate_doubtful else when (val result = Calibration.work(measured, actual ?: 0f)) {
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

package app.camerameasure

import android.os.Bundle
import androidx.core.view.isVisible

/** Measures how high something is, straight up from its base. */
class HeightActivity : ArActivity() {
    override val renderer by lazy {
        HeightRenderer(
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
    internal var state = HeightState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener {
            if (state.step == HeightCapture.Step.DONE) renderer.clear() else onAimTapped()
        }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        showState()
    }

    override val captureNote get() =
        if (state.step == HeightCapture.Step.DONE && state.doubtful) getString(R.string.height_doubtful) else null

    override fun onAimTapped() {
        if (!state.aiming || state.step == HeightCapture.Step.DONE) return
        tick()
        renderer.place()
    }

    override fun showState() {
        binding.hint.setText(state.hint)
        showReading(state.metres)
        showModes(state.step == HeightCapture.Step.BASE)
        binding.secondary.isVisible = state.step != HeightCapture.Step.BASE
        binding.primary.isEnabled = state.aiming || state.step == HeightCapture.Step.DONE
        binding.primary.setText(
            when (state.step) {
                HeightCapture.Step.BASE -> R.string.set_base
                HeightCapture.Step.TOP -> R.string.set_height
                HeightCapture.Step.DONE -> R.string.new_measurement
            },
        )
    }
}

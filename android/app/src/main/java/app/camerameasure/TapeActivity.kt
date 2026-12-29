package app.camerameasure

import android.os.Bundle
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
        showState()
    }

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
        binding.primary.isEnabled = state.done || state.aiming
        binding.primary.setText(
            when (state.placed) {
                0 -> R.string.set_point_1
                1 -> R.string.set_point_2
                else -> R.string.new_measurement
            },
        )
    }
}

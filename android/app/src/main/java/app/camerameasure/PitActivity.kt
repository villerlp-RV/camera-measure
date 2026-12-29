package app.camerameasure

import android.os.Bundle
import androidx.core.view.isVisible

/** Measures how deep a pit, trench or hole is. */
class PitActivity : ArActivity() {
    override val renderer by lazy {
        PitRenderer(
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
    internal var state = PitState()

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
        renderer.place()
    }

    override fun showState() {
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.secondary.isVisible = state.placed > 0
        binding.primary.isEnabled = state.done || state.aiming
        binding.primary.setText(
            when (state.placed) {
                0 -> R.string.set_ground
                1 -> R.string.set_depth
                else -> R.string.new_measurement
            },
        )
    }
}

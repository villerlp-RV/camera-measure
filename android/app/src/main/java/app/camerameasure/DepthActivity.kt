package app.camerameasure

import android.os.Bundle
import androidx.core.view.isVisible
import kotlin.math.abs

/** Measures how far something is in or out from a flat surface. */
class DepthActivity : ArActivity() {
    override val renderer by lazy {
        DepthRenderer(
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
    internal var state = DepthState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener {
            if (state.step == DepthCapture.Step.DONE) renderer.clear() else onAimTapped()
        }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        showState()
    }

    override val captureNote get() = state.hint.takeIf { state.step == DepthCapture.Step.DONE }?.let(::getString)

    override fun onAimTapped() {
        if (!state.aiming || state.step == DepthCapture.Step.DONE) return
        tick()
        renderer.place()
    }

    override fun showState() {
        binding.hint.setText(state.hint)
        showReading(state.offset?.let(::abs))
        showModes(state.step == DepthCapture.Step.SURFACE)
        binding.secondary.isVisible = state.step != DepthCapture.Step.SURFACE
        binding.primary.isEnabled = state.aiming || state.step == DepthCapture.Step.DONE
        binding.primary.setText(
            when (state.step) {
                DepthCapture.Step.SURFACE -> R.string.set_surface
                DepthCapture.Step.SPOT -> R.string.set_depth
                DepthCapture.Step.DONE -> R.string.new_measurement
            },
        )
    }
}

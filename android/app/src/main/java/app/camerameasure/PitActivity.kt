package app.camerameasure

import android.os.Bundle
import android.widget.Toast
import androidx.core.view.isVisible

/** Measures the length, width, depth and volume of a pit, trench or hole. */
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
            onTooSmall = { runOnUiThread { Toast.makeText(this, R.string.reject_too_small, Toast.LENGTH_LONG).show() } },
        )
    }
    internal var state = PitState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener {
            if (state.step == PitCapture.Step.DONE) renderer.clear() else onAimTapped()
        }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        binding.extra.setOnClickListener {
            if (state.step == PitCapture.Step.LENGTH) renderer.depthOnly() else renderer.clear()
        }
        showState()
    }

    override fun onAimTapped() {
        if (!state.aiming || state.step == PitCapture.Step.DONE) return
        tick()
        renderer.place()
    }

    override fun showState() {
        val size = state.size?.scaled(scale)
        val length = size?.length
        val width = size?.width
        val volume = size?.volume
        val full = length != null && width != null && volume != null
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.readingRow.isVisible = !full
        binding.details.isVisible = full
        if (length != null && width != null && volume != null) {
            binding.details.text = getString(
                R.string.pit_size,
                unit.format(length),
                unit.format(width),
                unit.format(size.depth),
                unit.formatDigVolume(volume),
            )
        }
        binding.secondary.isVisible = state.step != PitCapture.Step.CORNER
        binding.extra.isVisible = state.step != PitCapture.Step.CORNER && state.step != PitCapture.Step.DONE
        binding.extra.setText(if (state.step == PitCapture.Step.LENGTH) R.string.depth_only else R.string.start_over)
        showModes(state.step == PitCapture.Step.CORNER)
        binding.primary.isEnabled = state.aiming || state.step == PitCapture.Step.DONE
        binding.primary.setText(
            when (state.step) {
                PitCapture.Step.CORNER -> R.string.set_corner
                PitCapture.Step.LENGTH -> R.string.set_length
                PitCapture.Step.WIDTH -> R.string.set_width
                PitCapture.Step.BOTTOM -> R.string.set_depth
                PitCapture.Step.DONE -> R.string.new_measurement
            },
        )
    }
}

package app.camerameasure

import android.os.Bundle
import android.widget.Toast
import androidx.core.view.isVisible

/** Measures the width, height and depth of an object. */
class BoxActivity : ArActivity() {
    override val renderer by lazy {
        BoxRenderer(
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
    internal var state = BoxState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.primary.setOnClickListener {
            if (state.step == BoxCapture.Step.DONE) renderer.clear() else onAimTapped()
        }
        binding.secondary.setText(R.string.undo)
        binding.secondary.setOnClickListener { renderer.undo() }
        binding.extra.setText(R.string.start_over)
        binding.extra.setOnClickListener { renderer.clear() }
        showState()
    }

    override val captureBox get() = state.size?.scaled(scale)

    override fun onAimTapped() {
        if (!state.aiming || state.step == BoxCapture.Step.DONE) return
        tick()
        renderer.place()
    }

    override fun showState() {
        val size = state.size?.scaled(scale)
        binding.hint.setText(state.hint)
        showReading(state.metres)
        binding.readingRow.isVisible = size == null
        binding.details.isVisible = size != null
        if (size != null) {
            binding.details.text = getString(
                R.string.box_size,
                unit.format(size.width),
                unit.format(size.depth),
                unit.format(size.height),
                unit.formatCapacity(size.volume),
                unit.formatArea(size.topArea),
                unit.formatArea(size.frontArea),
            )
        }
        binding.secondary.isVisible = state.step != BoxCapture.Step.FIRST
        binding.extra.isVisible = state.step == BoxCapture.Step.HEIGHT || state.step == BoxCapture.Step.DEPTH
        showModes(state.step == BoxCapture.Step.FIRST)
        binding.primary.isEnabled = state.aiming || state.step == BoxCapture.Step.DONE
        binding.primary.setText(
            when (state.step) {
                BoxCapture.Step.FIRST -> R.string.set_corner
                BoxCapture.Step.WIDTH -> R.string.set_width
                BoxCapture.Step.HEIGHT -> R.string.set_height
                BoxCapture.Step.DEPTH -> R.string.set_depth
                BoxCapture.Step.DONE -> R.string.new_measurement
            },
        )
    }
}

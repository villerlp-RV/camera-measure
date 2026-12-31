package app.camerameasure

import android.app.Activity
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu

/**
 * A typed gauge reading whose unit can be changed. The exact value is kept beside its
 * text, so that switching back and forth, or saving untouched, never rounds it.
 */
class GaugeBox(private val box: EditText, unit: GaugeUnit) {
    var unit = unit
        private set
    private var kept: Pair<String, Long>? = null

    val text: String get() = box.text.toString().trim()

    /** Null when nothing usable is typed. */
    val depth: Long? get() = kept?.takeIf { it.first == text }?.second ?: unit.parse(text)

    fun set(depth: Long?) {
        val text = depth?.let(unit::value).orEmpty()
        kept = depth?.let { text to it }
        box.setText(text)
        box.setSelection(box.text.length)
    }

    fun change(to: GaugeUnit) {
        val depth = depth
        unit = to
        // Something that is not a number stays, to be put right.
        if (depth != null) set(depth)
    }
}

/** A box for a length with a button to pick its unit. What is typed is converted when the unit changes. */
class LengthBox(activity: Activity, private var unit: LengthUnit, hint: Int) {
    private var kept: Pair<String, Float>? = null

    private val box = EditText(activity).apply {
        id = R.id.length
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setHint(hint)
    }
    private val button: Button = Button(activity, null, 0, R.style.Button).apply {
        id = R.id.unit
        setOnClickListener { choose() }
    }
    val view = LinearLayout(activity).apply {
        val margin = (20 * resources.displayMetrics.density).toInt()
        setPadding(margin, margin / 2, margin, 0)
        gravity = Gravity.CENTER_VERTICAL
        addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(button)
    }

    init {
        label()
    }

    val metres: Float?
        get() {
            val text = box.text.toString().trim()
            return kept?.takeIf { it.first == text }?.second ?: text.replace(',', '.').toFloatOrNull()?.let(unit::toMetres)
        }

    fun change(to: LengthUnit) {
        val metres = metres
        unit = to
        label()
        if (metres != null) {
            // Without the commas between thousands, which would be read as decimal points.
            val text = to.value(metres).replace(",", "")
            kept = text to metres
            box.setText(text)
            box.setSelection(box.text.length)
        }
    }

    private fun label() {
        button.text = unit.label
        button.contentDescription = button.context.getString(R.string.change_unit, unit.label)
    }

    private fun choose() {
        val popup = PopupMenu(button.context, button)
        LengthUnit.entries.forEach { popup.menu.add(0, it.ordinal, it.ordinal, it.label) }
        popup.setOnMenuItemClickListener {
            change(LengthUnit.entries[it.itemId])
            true
        }
        popup.show()
    }
}

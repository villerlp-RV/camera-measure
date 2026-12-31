package app.camerameasure

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.text.format.DateUtils
import android.widget.EditText
import android.widget.FrameLayout

private const val MAX_DESCRIPTION = 300

/** Such as "December 31, 2026, 2:05 PM", in the phone's own style. */
fun Context.dateTime(time: Long): String = DateUtils.formatDateTime(
    this, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
)

/** A box for a few words, or a few lines of them. */
fun Activity.descriptionBox(text: String): EditText = EditText(this).apply {
    id = R.id.description
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    filters = arrayOf(InputFilter.LengthFilter(MAX_DESCRIPTION))
    maxLines = 4
    setHint(R.string.description_hint)
    setText(text)
    setSelection(text.length)
}

/** Asks for a description, which may be left empty. */
fun Activity.askForDescription(title: Int, text: String, onCancel: () -> Unit = {}, onSave: (String) -> Unit) {
    val box = descriptionBox(text)
    val margin = (20 * resources.displayMetrics.density).toInt()
    val frame = FrameLayout(this).apply {
        setPadding(margin, margin / 2, margin, 0)
        addView(box)
    }
    AlertDialog.Builder(this)
        .setTitle(title)
        .setView(frame)
        .setPositiveButton(R.string.save) { _, _ -> onSave(box.text.toString().trim()) }
        .setNegativeButton(R.string.cancel) { _, _ -> onCancel() }
        .setOnCancelListener { onCancel() }
        .show()
}

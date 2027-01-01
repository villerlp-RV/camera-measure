package app.camerameasure

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.withTranslation
import java.io.File

/** A saved measurement on one page: its figures, description, time and picture. */
class MeasurementReport(private val context: Context, private val measurement: Measurement, private val picture: Bitmap?) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    fun pdf(): File {
        val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, "measurement-report.pdf")
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, 1).create())
            draw(page.canvas)
            document.finishPage(page)
            file.outputStream().use(document::writeTo)
        } finally {
            document.close()
        }
        return file
    }

    fun draw(canvas: Canvas) {
        canvas.drawColor(Color.WHITE)
        var y = MARGIN
        y += canvas.write(context.getString(R.string.measurement_report), y, 11f, 1, color = SOFT) + 2
        y += canvas.write(measurement.title, y, 20f, 2, bold = true) + 4
        y += canvas.write(measurement.description, y, 12f, 6) + 4
        y += canvas.write(context.dateTime(measurement.createdAt), y, 10f, 1, color = SOFT) + 10
        y += canvas.write(measurement.details, y, 12f, 9) + 14

        val note = listOf(measurement.small, context.getString(R.string.measurement_note)).joinToString("\n")
        val foot = layout(note, 8f, 12, false, SOFT)
        val bottom = HEIGHT - MARGIN - foot.height
        canvas.withTranslation(MARGIN, bottom) { foot.draw(this) }

        val room = bottom - 14 - y
        if (room <= 0f) return
        val box = measurement.box
        if (box != null) {
            val left = if (picture == null) MARGIN else MARGIN + PHOTO_WIDTH + 14
            val area = RectF(left, y, WIDTH - MARGIN, y + minOf(room, 300f))
            BoxDrawing(PlanColors.PAPER, 0.85f).draw(canvas, box, measurement.unit, area, BoxView.TURN, BoxView.TILT)
        }
        if (picture == null) return
        val zoom = minOf((if (box == null) TEXT_WIDTH else PHOTO_WIDTH) / picture.width, room / picture.height)
        val place = RectF(MARGIN, y, MARGIN + picture.width * zoom, y + picture.height * zoom)
        canvas.drawBitmap(picture, null, place, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    /** Writes from [top] down and gives the height used, which is 0 for no text. */
    private fun Canvas.write(
        text: String, top: Float, size: Float, lines: Int, bold: Boolean = false, color: Int = INK,
    ): Float {
        if (text.isBlank()) return 0f
        val layout = layout(text, size, lines, bold, color)
        withTranslation(MARGIN, top) { layout.draw(this) }
        return layout.height.toFloat()
    }

    private fun layout(text: String, size: Float, lines: Int, bold: Boolean, color: Int): StaticLayout {
        // Its own paint, as the layout keeps it.
        val own = TextPaint(paint).apply {
            textSize = size
            isFakeBoldText = bold
            this.color = color
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, own, TEXT_WIDTH.toInt())
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
    }

    companion object {
        /** US Letter in points. */
        const val WIDTH = 612
        const val HEIGHT = 792
        private const val MARGIN = 40f
        private const val PHOTO_WIDTH = 215f
        private const val TEXT_WIDTH = WIDTH - 2 * MARGIN
        private const val INK = 0xFF1B1B26.toInt()
        private const val SOFT = 0xFF62626F.toInt()
    }
}

package app.camerameasure

import android.content.Context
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
import java.util.Locale

/** The inspection as a PDF: a summary, a table of every pit, then the photos. */
class GaugeReport(private val context: Context, private val inspection: Inspection, private val unit: GaugeUnit) {
    private val store = GaugeStore(context)
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RULE }
    private val withPhoto = inspection.pits.filter { it.hasPhoto }

    /** Each draws one page. */
    fun pages(): List<(Canvas) -> Unit> {
        val pits = inspection.pits
        val first = pits.take(FIRST_ROWS)
        val more = pits.drop(FIRST_ROWS).chunked(MORE_ROWS)
        val pictures = withPhoto.chunked(PHOTOS)
        val count = 1 + more.size + pictures.size
        val pages = mutableListOf<(Canvas) -> Unit>({ it.page(1, count) { summary(this); table(this, first, TABLE_TOP) } })
        more.forEach { rows -> pages.size.let { n -> pages += { it.page(n + 1, count) { table(this, rows, MARGIN + 20) } } } }
        pictures.forEach { some -> pages.size.let { n -> pages += { it.page(n + 1, count) { photos(this, some) } } } }
        return pages
    }

    fun pdf(): File {
        val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, "pit-report.pdf")
        val document = PdfDocument()
        try {
            pages().forEachIndexed { i, draw ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, i + 1).create())
                draw(page.canvas)
                document.finishPage(page)
            }
            file.outputStream().use(document::writeTo)
        } finally {
            document.close()
        }
        return file
    }

    private fun Canvas.page(number: Int, count: Int, content: Canvas.() -> Unit) {
        drawColor(Color.WHITE)
        content()
        wrap(string(R.string.report_note), MARGIN, HEIGHT - 58f, WIDTH - 2 * MARGIN, 8f, lines = 3, color = SOFT)
        write(string(R.string.report_page, number, count), MARGIN, HEIGHT - 20f, 8f, color = SOFT)
    }

    private fun summary(canvas: Canvas) = canvas.run {
        write(string(R.string.report_title), MARGIN, 52f, 11f, color = SOFT)
        wrap(inspection.name, MARGIN, 58f, WIDTH - 2 * MARGIN, 20f, lines = 1, bold = true)
        wrap(inspection.description, MARGIN, 86f, WIDTH - 2 * MARGIN, 10f, lines = 3)
        val none = string(R.string.no_reading)
        val deepest = inspection.deepest
        val left = listOf(
            R.string.report_date to context.dateTime(inspection.createdAt),
            R.string.gauge_number to inspection.gauge.ifBlank { none },
            R.string.wall_thickness to (inspection.wall?.let(unit::format) ?: none),
            R.string.minimum_wall to (inspection.minimum?.let(unit::format) ?: none),
        )
        val right = listOf(
            R.string.pits_measured to inspection.pits.size.toString(),
            R.string.deepest_pit to
                (deepest?.let { string(R.string.depth_and_number, unit.format(it.depth), inspection.number(it)) } ?: none),
            R.string.average_depth to (inspection.average?.let(unit::format) ?: none),
            R.string.least_remaining to (deepest?.let(inspection::remaining)?.let(unit::format) ?: none),
        )
        for ((x, facts) in listOf(MARGIN to left, WIDTH / 2f + 6 to right)) {
            facts.forEachIndexed { i, (name, value) ->
                val y = 146f + i * 18
                write(string(name), x, y, 9f, color = SOFT)
                wrap(value, x + 98, y - 10, WIDTH / 2f - MARGIN - 104, 10f, lines = 1, bold = true)
            }
        }
    }

    private fun table(canvas: Canvas, rows: List<GaugePit>, top: Float) = canvas.run {
        val heads = listOf(
            "#", string(R.string.pit_depth_in, unit.label), string(R.string.wall_left_in, unit.label),
            string(R.string.wall_loss), string(R.string.position_and_note), string(R.string.report_time),
        )
        heads.forEachIndexed { i, head -> write(head, COLUMNS[i], top, 8.5f, bold = true) }
        drawLine(MARGIN, top + 6, WIDTH - MARGIN, top + 6, line)
        rows.forEachIndexed { i, pit ->
            val y = top + 20 + i * ROW
            val low = inspection.isBelowMinimum(pit)
            val none = string(R.string.no_reading)
            write(inspection.number(pit).toString(), COLUMNS[0], y, 9.5f)
            write(unit.value(pit.depth), COLUMNS[1], y, 9.5f, bold = pit.id == inspection.deepest?.id)
            write(inspection.remaining(pit)?.let(unit::value) ?: none, COLUMNS[2], y, 9.5f, bold = low, color = if (low) RED else INK)
            write(inspection.loss(pit)?.let { String.format(Locale.US, "%.0f%%", it) } ?: none, COLUMNS[3], y, 9.5f)
            val about = listOfNotNull(
                pit.position.ifBlank { null }, pit.note.ifBlank { null },
                string(R.string.below_minimum).takeIf { low },
            ).joinToString(". ")
            wrap(about, COLUMNS[4], y - 9, COLUMNS[5] - COLUMNS[4] - 8, 8.5f, lines = 2)
            wrap(context.dateTime(pit.createdAt), COLUMNS[5], y - 9, WIDTH - MARGIN - COLUMNS[5], 8f, lines = 2)
            drawLine(MARGIN, y + 13, WIDTH - MARGIN, y + 13, line)
        }
    }

    private fun photos(canvas: Canvas, pits: List<GaugePit>) = canvas.run {
        val width = (WIDTH - 2 * MARGIN - 16) / 2
        pits.forEachIndexed { i, pit ->
            val x = MARGIN + (i % 2) * (width + 16)
            val y = MARGIN + (i / 2) * PHOTO_STEP
            store.picture(inspection.id, pit.id, 700)?.let {
                val zoom = minOf(width / it.width, PHOTO_HEIGHT / it.height)
                drawBitmap(it, null, RectF(x, y, x + it.width * zoom, y + it.height * zoom), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            val title = string(R.string.pit_title, inspection.number(pit), unit.format(pit.depth))
            write(title, x, y + PHOTO_HEIGHT + 14, 10f, bold = true)
            wrap(pit.position, x, y + PHOTO_HEIGHT + 17, width, 8.5f, lines = 2)
        }
    }

    private fun string(id: Int, vararg values: Any) = context.getString(id, *values)

    private fun Canvas.write(text: String, x: Float, y: Float, size: Float, bold: Boolean = false, color: Int = INK) {
        paint.textSize = size
        paint.isFakeBoldText = bold
        paint.color = color
        drawText(text, x, y, paint)
    }

    /** Text from [top] down, cut off with dots after [lines]. */
    private fun Canvas.wrap(
        text: String, x: Float, top: Float, width: Float, size: Float,
        lines: Int, bold: Boolean = false, color: Int = INK,
    ) {
        paint.textSize = size
        paint.isFakeBoldText = bold
        paint.color = color
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        withTranslation(x, top) { layout.draw(this) }
    }

    companion object {
        /** US Letter in points. */
        const val WIDTH = 612
        const val HEIGHT = 792
        private const val MARGIN = 40f
        private const val TABLE_TOP = 240f
        private const val ROW = 28f
        const val FIRST_ROWS = 16
        const val MORE_ROWS = 22
        const val PHOTOS = 4
        private const val PHOTO_HEIGHT = 280f
        private const val PHOTO_STEP = 330f
        private val COLUMNS = floatArrayOf(40f, 62f, 128f, 206f, 262f, 480f)
        private const val INK = 0xFF1B1B26.toInt()
        private const val SOFT = 0xFF62626F.toInt()
        private const val RULE = 0xFFD5D5DD.toInt()
        private const val RED = 0xFFB91C1C.toInt()
    }
}

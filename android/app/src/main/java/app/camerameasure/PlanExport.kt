package app.camerameasure

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import java.io.File

/** Makes a one-page sheet with the plan, 3D view and figures, as a PDF or a picture. */
class PlanExport(private val context: Context) {

    /** The names and values shown beside a plan. */
    fun figures(room: Room, unit: LengthUnit): List<Pair<String, String>> = listOf(
        context.getString(R.string.floor_area) to unit.formatArea(room.floorArea),
        context.getString(R.string.perimeter) to unit.format(room.perimeter),
        context.getString(R.string.height) to unit.format(room.height),
        context.getString(R.string.wall_area) to unit.formatArea(room.wallArea),
        context.getString(R.string.volume) to unit.formatVolume(room.volume),
        context.getString(R.string.openings) to context.getString(
            R.string.openings_count,
            room.openings.count { it.kind == OpeningKind.DOOR },
            room.openings.count { it.kind == OpeningKind.WINDOW },
        ),
    )

    fun drawSheet(canvas: Canvas, room: Room, unit: LengthUnit) {
        canvas.drawColor(Color.WHITE)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PlanColors.PAPER.wall }
        text.textSize = 22f
        text.isFakeBoldText = true
        canvas.drawText(room.name, MARGIN, 58f, text)

        val about = listOf(
            context.dateTime(room.createdAt),
            if (room.guessed.isEmpty()) "" else context.getString(R.string.plan_guessed),
            room.description,
        ).filter { it.isNotBlank() }.joinToString("\n")
        val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PlanColors.PAPER.wall
            textSize = 11f
        }
        val lines = StaticLayout.Builder.obtain(about, 0, about.length, small, (WIDTH - 2 * MARGIN).toInt())
            .setMaxLines(6)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        canvas.withTranslation(MARGIN, 66f) { lines.draw(this) }

        PlanDrawing(PlanColors.PAPER, 1f).draw(canvas, room, RectF(MARGIN, 72f + lines.height, WIDTH - MARGIN, 470f), unit)
        SolidDrawing(PlanColors.PAPER, 0.8f)
            .draw(canvas, room, RectF(WIDTH / 2f + 10, 500f, WIDTH - MARGIN, 760f), 0.6f, 0.7f)

        text.textSize = 12f
        var y = 530f
        for ((name, value) in figures(room, unit)) {
            text.isFakeBoldText = false
            canvas.drawText(name, MARGIN, y, text)
            text.isFakeBoldText = true
            canvas.drawText(value, MARGIN + 110, y, text)
            y += 24f
        }
        text.isFakeBoldText = false
        text.textSize = 9f
        canvas.drawText(context.getString(R.string.sheet_note), MARGIN, HEIGHT - 30f, text)
    }

    fun pdf(room: Room, unit: LengthUnit): File = output("pdf").also { file ->
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, 1).create())
            drawSheet(page.canvas, room, unit)
            document.finishPage(page)
            file.outputStream().use(document::writeTo)
        } finally {
            document.close()
        }
    }

    fun picture(room: Room, unit: LengthUnit): File = output("png").also { file ->
        val bitmap = createBitmap(WIDTH * 3, HEIGHT * 3)
        val canvas = Canvas(bitmap)
        canvas.scale(3f, 3f)
        drawSheet(canvas, room, unit)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    fun share(file: File, type: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(type)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }

    private fun output(extension: String) =
        File(File(context.cacheDir, "shared").apply { mkdirs() }, "floor-plan.$extension")

    companion object {
        /** A4 in points. */
        const val WIDTH = 595
        const val HEIGHT = 842
        private const val MARGIN = 40f
    }
}

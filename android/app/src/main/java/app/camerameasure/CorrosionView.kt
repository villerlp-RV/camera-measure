package app.camerameasure

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import kotlin.math.hypot
import kotlin.math.min

/** Draws the outlines of corroded patches over a photo, with the sizes of the largest. */
class PatchDrawing(private val scale: Float) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 14 * scale
        isFakeBoldText = true
    }

    /** [zoom] turns places in the searched photo into places on [canvas]. */
    fun draw(canvas: Canvas, patches: List<Patch>, zoom: Float, unit: LengthUnit) {
        fun shape(points: List<ScreenPoint>) = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x * zoom, p.y * zoom) else lineTo(p.x * zoom, p.y * zoom) }
            close()
        }
        for (patch in patches) {
            val path = shape(patch.outline)
            fill.color = 0x334ADE80
            canvas.drawPath(path, fill)
            line.color = 0xFF0F0F1A.toInt()
            line.strokeWidth = 4 * scale
            canvas.drawPath(path, line)
            line.color = GREEN
            line.strokeWidth = 2 * scale
            canvas.drawPath(path, line)
        }
        val largest = patches.firstOrNull() ?: return
        line.color = AMBER
        line.strokeWidth = 1.5f * scale
        line.pathEffect = DashPathEffect(floatArrayOf(6 * scale, 4 * scale), 0f)
        canvas.drawPath(shape(largest.box), line)
        line.pathEffect = null
        if (patches.size > 1) patches.take(Corrosion.LISTED).forEachIndexed { i, patch ->
            val x = (patch.outline.minOf { it.x } + patch.outline.maxOf { it.x }) / 2 * zoom
            val y = (patch.outline.minOf { it.y } + patch.outline.maxOf { it.y }) / 2 * zoom
            label(canvas, "${i + 1}", x, y, GREEN)
        }
        val (a, b, c) = largest.box
        val middle = ScreenPoint((a.x + c.x) / 2, (a.y + c.y) / 2)
        beside(canvas, unit.format(largest.length), a, b, middle, zoom)
        beside(canvas, unit.format(largest.width), b, c, middle, zoom)
    }

    /** Writes [words] beside the line from [a] to [b], away from [middle], and inside the picture. */
    private fun beside(canvas: Canvas, words: String, a: ScreenPoint, b: ScreenPoint, middle: ScreenPoint, zoom: Float) {
        val x = (a.x + b.x) / 2
        val y = (a.y + b.y) / 2
        val away = hypot(x - middle.x, y - middle.y).coerceAtLeast(0.01f)
        val nx = (x - middle.x) / away
        val ny = (y - middle.y) / away
        val half = text.measureText(words) / 2 + 6 * scale
        val gap = 6 * scale + kotlin.math.abs(nx) * half + kotlin.math.abs(ny) * text.textSize * 0.8f
        label(canvas, words, x * zoom + nx * gap, y * zoom + ny * gap, AMBER)
    }

    private fun label(canvas: Canvas, words: String, x: Float, y: Float, color: Int) {
        val half = text.measureText(words) / 2 + 6 * scale
        val tall = text.textSize * 0.8f
        val cx = x.coerceIn(half, (canvas.width - half).coerceAtLeast(half))
        val cy = y.coerceIn(tall, (canvas.height - tall).coerceAtLeast(tall))
        fill.color = 0xCC0F0F1A.toInt()
        canvas.drawRoundRect(RectF(cx - half, cy - tall, cx + half, cy + tall), tall, tall, fill)
        text.color = color
        canvas.drawText(words, cx, cy - (text.ascent() + text.descent()) / 2, text)
    }

    companion object {
        const val GREEN = 0xFF4ADE80.toInt()
        const val AMBER = 0xFFFABF24.toInt()
    }
}

/**
 * The photo, with handles to drag onto the card or ruler, or the outlines to correct by finger.
 * Places are kept in pixels of the searched photo, not of the screen.
 */
class CorrosionView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var photo: Bitmap? = null
    private var photoZoom = 1f
    var handles: List<ScreenPoint> = emptyList()
        private set
    private var patches: List<Patch>? = null
    private var unit = LengthUnit.IN
    private var adding = true
    var onEdit: (List<ScreenPoint>) -> Unit = {}

    private val density = resources.displayMetrics.density
    private val drawing = PatchDrawing(density)
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var held = -1
    private var holdX = 0f
    private var holdY = 0f
    private val stroke = mutableListOf<ScreenPoint>()
    private var brush = 1f

    /** [zoom] is the size of the searched photo over that of [photo]. */
    fun showHandles(photo: Bitmap, zoom: Float, handles: List<ScreenPoint>) {
        this.photo = photo
        photoZoom = zoom
        this.handles = handles
        patches = null
        invalidate()
    }

    fun showPatches(patches: List<Patch>, unit: LengthUnit, adding: Boolean, brush: Float) {
        this.patches = patches
        this.unit = unit
        this.adding = adding
        this.brush = brush
        invalidate()
    }

    /** Screen pixels for each pixel of the searched photo. */
    private val zoom get() = photo?.let { min(width.toFloat() / it.width, height.toFloat() / it.height) / photoZoom } ?: 1f
    private val left get() = photo?.let { (width - it.width * photoZoom * zoom) / 2 } ?: 0f
    private val top get() = photo?.let { (height - it.height * photoZoom * zoom) / 2 } ?: 0f

    private fun place(event: MotionEvent): ScreenPoint {
        val photo = photo ?: return ScreenPoint(0f, 0f)
        return ScreenPoint(
            ((event.x - left) / zoom).coerceIn(0f, photo.width * photoZoom),
            ((event.y - top) / zoom).coerceIn(0f, photo.height * photoZoom),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val photo = photo ?: return
        canvas.withTranslation(left, top) { drawAll(this, photo) }
        val handle = handles.getOrNull(held) ?: return
        // A close-up of the corner being dragged, as the finger hides it.
        val radius = 64 * density
        val cx = if (left + handle.x * zoom < width / 2f) width - radius - 12 * density else radius + 12 * density
        val cy = radius + 12 * density
        val circle = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        canvas.withClip(circle) {
            drawColor(0xFF0F0F1A.toInt())
            translate(cx, cy)
            scale(3f, 3f)
            translate(-handle.x * zoom, -handle.y * zoom)
            drawBitmap(photo, null, RectF(0f, 0f, photo.width * photoZoom * zoom, photo.height * photoZoom * zoom), picture)
        }
        line.color = PatchDrawing.AMBER
        line.strokeWidth = 2 * density
        canvas.drawCircle(cx, cy, radius, line)
        line.strokeWidth = density
        canvas.drawLine(cx - 14 * density, cy, cx + 14 * density, cy, line)
        canvas.drawLine(cx, cy - 14 * density, cx, cy + 14 * density, line)
    }

    private fun drawAll(canvas: Canvas, photo: Bitmap) {
        canvas.drawBitmap(
            photo, null, RectF(0f, 0f, photo.width * photoZoom * zoom, photo.height * photoZoom * zoom), picture,
        )
        line.color = PatchDrawing.AMBER
        line.strokeWidth = (if (patches == null) 2f else 1f) * density
        for (i in 0 until if (handles.size == 4) 4 else 1) {
            val a = handles.getOrNull(i) ?: break
            val b = handles[(i + 1) % handles.size]
            canvas.drawLine(a.x * zoom, a.y * zoom, b.x * zoom, b.y * zoom, line)
        }
        val patches = patches
        if (patches == null) {
            // Open in the middle, so that the corner can be seen.
            for (p in handles) canvas.drawCircle(p.x * zoom, p.y * zoom, 14 * density, line)
            return
        }
        drawing.draw(canvas, patches, zoom, unit)
        if (stroke.size > 1) {
            line.color = if (adding) 0x994ADE80.toInt() else 0x99FFFFFF.toInt()
            line.strokeWidth = 2 * brush * zoom
            val path = Path()
            stroke.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x * zoom, p.y * zoom) else path.lineTo(p.x * zoom, p.y * zoom) }
            canvas.drawPath(path, line)
        }
    }

    @Suppress("ClickableViewAccessibility") // Marks places in a photo, which needs sight of it.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (photo == null) return false
        val at = place(event)
        if (patches == null) drag(event, at) else edit(event, at)
        invalidate()
        return true
    }

    private fun drag(event: MotionEvent, at: ScreenPoint) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = handles.indices.minByOrNull { hypot(handles[it].x - at.x, handles[it].y - at.y) } ?: -1
                // The corner moves by as much as the finger does, so it need not be under it.
                if (held >= 0) {
                    holdX = handles[held].x - at.x
                    holdY = handles[held].y - at.y
                }
            }
            MotionEvent.ACTION_MOVE -> if (held >= 0) {
                val photo = photo ?: return
                val to = ScreenPoint(
                    (at.x + holdX).coerceIn(0f, photo.width * photoZoom), (at.y + holdY).coerceIn(0f, photo.height * photoZoom),
                )
                handles = handles.mapIndexed { i, p -> if (i == held) to else p }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held = -1
        }
    }

    private fun edit(event: MotionEvent, at: ScreenPoint) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stroke.clear()
                stroke += at
            }
            MotionEvent.ACTION_MOVE -> {
                val last = stroke.lastOrNull() ?: return
                // A finger that hardly moves is a tap.
                val least = if (stroke.size == 1) 10 * density / zoom else 2f
                if (hypot(at.x - last.x, at.y - last.y) >= least) stroke += at
            }
            MotionEvent.ACTION_UP -> {
                val done = stroke.toList()
                stroke.clear()
                if (done.isNotEmpty()) onEdit(done)
            }
            MotionEvent.ACTION_CANCEL -> stroke.clear()
        }
    }
}

package app.camerameasure

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws an object as a solid box with its sizes beside three edges. At a turn of 0 the
 * front faces the viewer. It is drawn from the sizes alone, not from a scan.
 */
class BoxDrawing(private val colors: PlanColors, private val scale: Float) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2 * scale
    }
    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.text
        textAlign = Paint.Align.CENTER
        textSize = 13 * scale
        isFakeBoldText = true
    }

    private class Side(val x: Float, val y: Float)

    fun draw(canvas: Canvas, size: BoxSize, unit: LengthUnit, area: RectF, turn: Float, tilt: Float) {
        val w = size.width / 2
        val d = size.depth / 2
        val h = size.height / 2
        val reach = hypot(w, d)
        // Sized for any angle, so the box does not grow and shrink as it turns. The rest is for the labels.
        val zoom = min((area.width() - 130 * scale) / (2 * reach), (area.height() - 60 * scale) / (2 * (reach + h)))
        if (zoom <= 0f) return
        fun screen(x: Float, y: Float, up: Float): ScreenPoint {
            val rx = x * cos(turn) - y * sin(turn)
            val ry = x * sin(turn) + y * cos(turn)
            return ScreenPoint(area.centerX() + rx * zoom, area.centerY() + (ry * sin(tilt) - up * cos(tilt)) * zoom)
        }
        fun shape(vararg points: ScreenPoint) = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }
        fun paint(path: Path, strength: Int) {
            face.color = colors.fill
            canvas.drawPath(path, face)
            face.color = colors.text
            face.alpha = strength
            canvas.drawPath(path, face)
            line.color = colors.wall
            canvas.drawPath(path, line)
        }

        // Facing the viewer: y grows towards the front, and the front is at +d.
        fun seen(side: Side) = side.x * sin(turn) + side.y * cos(turn) > 0f
        val front = if (seen(Side(0f, 1f))) 1 else -1
        val right = if (seen(Side(1f, 0f))) 1 else -1
        paint(shape(screen(-w, front * d, -h), screen(w, front * d, -h), screen(w, front * d, h), screen(-w, front * d, h)), 45)
        paint(shape(screen(right * w, -d, -h), screen(right * w, d, -h), screen(right * w, d, h), screen(right * w, -d, h)), 80)
        paint(shape(screen(-w, -d, h), screen(w, -d, h), screen(w, d, h), screen(-w, d, h)), 20)

        val middle = screen(0f, 0f, 0f)
        val taken = mutableListOf<RectF>()
        fun label(metres: Float, a: ScreenPoint, b: ScreenPoint, away: ScreenPoint) {
            val words = unit.format(metres)
            val x = (a.x + b.x) / 2
            val y = (a.y + b.y) / 2
            // Straight off the edge, on the side away from the box.
            val length = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(0.01f)
            var nx = (b.y - a.y) / length
            var ny = (a.x - b.x) / length
            if (nx * (x - away.x) + ny * (y - away.y) < 0f) {
                nx = -nx
                ny = -ny
            }
            val gap = 6 * scale + abs(nx) * text.measureText(words) / 2 + abs(ny) * text.textSize / 2
            val half = text.measureText(words) / 2 + 3 * scale
            val place = RectF(-half, -text.textSize / 2, half, text.textSize / 2)
            place.offset(x + nx * gap, y + ny * gap)
            // On a narrow object two labels would meet, so the later one goes below.
            while (taken.any { RectF.intersects(it, place) }) place.offset(0f, 2 * scale)
            taken += place
            canvas.drawText(words, place.centerX(), place.centerY() - (text.ascent() + text.descent()) / 2, text)
        }
        label(size.width, screen(-w, front * d, -h), screen(w, front * d, -h), middle)
        label(size.depth, screen(right * w, -d, -h), screen(right * w, d, -h), middle)
        // The upright edge at the far end of the front, clear of the other two labels.
        label(size.height, screen(-right * w, front * d, -h), screen(-right * w, front * d, h), middle)
    }
}

/** A box that turns when dragged. */
class BoxView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var box: Pair<BoxSize, LengthUnit>? = null
    private val drawing = BoxDrawing(PlanColors.SCREEN, resources.displayMetrics.density)
    private val area = RectF()
    private var turn = TURN
    private var tilt = TILT
    private var lastX = 0f
    private var lastY = 0f

    fun show(size: BoxSize, unit: LengthUnit) {
        box = size to unit
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val (size, unit) = box ?: return
        area.set(0f, 0f, width.toFloat(), height.toFloat())
        drawing.draw(canvas, size, unit, area, turn, tilt)
    }

    @Suppress("ClickableViewAccessibility") // Dragging only turns the picture. It has no click action.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_MOVE -> {
                turn -= (event.x - lastX) / width * 4f
                tilt = (tilt + (event.y - lastY) / height * 2f).coerceIn(0.15f, 1.4f)
                invalidate()
            }
        }
        lastX = event.x
        lastY = event.y
        return true
    }

    companion object {
        /** Shows the front, the top and one side. */
        const val TURN = 0.5f
        const val TILT = 0.5f
    }
}

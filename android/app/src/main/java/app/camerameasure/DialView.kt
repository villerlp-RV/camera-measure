package app.camerameasure

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * What one turn of each hand stands for. The long hand turns once per [turn] metres,
 * past [ticks] marks: every half inch, or every 5 cm. The two gauge scales turn once in
 * a tenth of an inch or a millimetre, as a dial depth gauge does.
 */
enum class DialScale(val turn: Float, val numbers: List<String>, val face: String, val counter: String, val ticks: Int) {
    FEET(0.3048f, listOf("0", "3", "6", "9"), "in", "ft", 24),
    METRES(1f, listOf("0", "25", "50", "75"), "cm", "m", 20),
    GAUGE_INCH(0.00254f, listOf("0", "25", "50", "75"), ".001 in", ".1", 20),
    GAUGE_MM(0.001f, listOf("0", "25", "50", "75"), ".01 mm", "mm", 20);

    /** Degrees clockwise from the top. */
    fun longHand(metres: Float): Float = metres / turn % 1f * 360f

    /** The short hand counts the long one's turns, ten to a round. */
    fun shortHand(metres: Float): Float = metres / turn / TURNS % 1f * 360f

    companion object {
        const val TURNS = 10

        fun of(unit: LengthUnit) = if (unit == LengthUnit.IN || unit == LengthUnit.FT) FEET else METRES
    }
}

/** A gauge with a hand that follows a depth, and a small one that counts its turns. */
class DialView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var scale = DialScale.FEET
    private var target: Float? = null
    private var live = false

    /** Where the hands are now. They glide to the reading, so that it does not flicker. */
    private var shown = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    /** [metres] is null when nothing is measured. [live] is false once the depth is locked. */
    fun show(metres: Float?, unit: LengthUnit, live: Boolean) = show(metres, DialScale.of(unit), live)

    fun show(metres: Float?, scale: DialScale, live: Boolean) {
        val target = metres?.coerceAtLeast(0f)
        if (scale == this.scale && target == this.target && live == this.live) return
        this.scale = scale
        this.target = target
        this.live = live
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val goal = target ?: 0f
        if (abs(goal - shown) < scale.turn * SETTLED) {
            shown = goal
        } else {
            shown += (goal - shown) * GLIDE
            postInvalidateOnAnimation()
        }
        draw(canvas, shown)
    }

    /** Draws the dial with its hands already at the reading, for a saved picture. */
    fun drawSettled(canvas: Canvas) = draw(canvas, target ?: 0f)

    private fun draw(canvas: Canvas, metres: Float) {
        val r = min(width, height) / 2f
        val cx = width / 2f
        val cy = height / 2f
        val hand = context.getColor(
            when {
                target == null -> R.color.text_soft
                live -> R.color.amber
                else -> R.color.green
            },
        )
        disc(canvas, cx, cy, r, R.color.ink_panel)
        ring(canvas, cx, cy, r * 0.97f, r * 0.03f, R.color.text_soft)
        for (i in 0 until scale.ticks) {
            val long = i % 2 == 0
            paint.color = context.getColor(if (long) R.color.text else R.color.text_soft)
            spoke(canvas, cx, cy, i * 360f / scale.ticks, r * if (long) 0.8f else 0.86f, r * 0.92f, r * 0.02f)
        }
        paint.color = context.getColor(R.color.text)
        scale.numbers.forEachIndexed { i, number ->
            val angle = i * PI / 2
            text(canvas, number, cx + sin(angle).toFloat() * r * 0.63f, cy - cos(angle).toFloat() * r * 0.63f, r * 0.23f)
        }
        paint.color = context.getColor(R.color.text_soft)
        text(canvas, scale.face, cx, cy - r * 0.32f, r * 0.17f)

        val small = r * 0.2f
        val sy = cy + r * 0.3f
        ring(canvas, cx, sy, small, r * 0.015f, R.color.text_soft)
        text(canvas, scale.counter, cx + r * 0.33f, sy, r * 0.15f)
        for (i in 0 until DialScale.TURNS) {
            spoke(canvas, cx, sy, i * 360f / DialScale.TURNS, small * 0.75f, small, r * 0.012f)
        }
        paint.color = hand
        spoke(canvas, cx, sy, scale.shortHand(metres), 0f, small * 0.8f, r * 0.03f)
        spoke(canvas, cx, cy, scale.longHand(metres), -r * 0.12f, r * 0.84f, r * 0.045f)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, r * 0.07f, paint)
    }

    private fun disc(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = context.getColor(color)
        canvas.drawCircle(x, y, radius, paint)
    }

    private fun ring(canvas: Canvas, x: Float, y: Float, radius: Float, thickness: Float, color: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thickness
        paint.color = context.getColor(color)
        canvas.drawCircle(x, y, radius, paint)
    }

    /** A line pointing [degrees] clockwise from the top, between two distances from the middle. */
    private fun spoke(canvas: Canvas, x: Float, y: Float, degrees: Float, from: Float, to: Float, thickness: Float) {
        val angle = Math.toRadians(degrees.toDouble())
        val dx = sin(angle).toFloat()
        val dy = -cos(angle).toFloat()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thickness
        canvas.drawLine(x + dx * from, y + dy * from, x + dx * to, y + dy * to, paint)
    }

    private fun text(canvas: Canvas, text: String, x: Float, y: Float, size: Float) {
        paint.style = Paint.Style.FILL
        paint.textSize = size
        canvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private companion object {
        const val GLIDE = 0.25f
        /** Of a turn. */
        const val SETTLED = 0.0015f
    }
}

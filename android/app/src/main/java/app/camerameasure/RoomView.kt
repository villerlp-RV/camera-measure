package app.camerameasure

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/** Shows a room as a flat plan or a solid that turns when dragged. */
class RoomView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var room: Room? = null
        set(value) { field = value; invalidate() }
    var unit: LengthUnit? = null
        set(value) { field = value; invalidate() }
    var solid = false
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val plan = PlanDrawing(PlanColors.SCREEN, density)
    private val model = SolidDrawing(PlanColors.SCREEN, density)
    private val area = RectF()
    private var turn = 0.6f
    private var tilt = 0.7f
    private var lastX = 0f
    private var lastY = 0f

    override fun onDraw(canvas: Canvas) {
        val room = room ?: return
        area.set(0f, 0f, width.toFloat(), height.toFloat())
        if (solid) model.draw(canvas, room, area, turn, tilt) else plan.draw(canvas, room, area, unit)
    }

    @Suppress("ClickableViewAccessibility") // Dragging only turns the picture. It has no click action.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!solid) return super.onTouchEvent(event)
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
}

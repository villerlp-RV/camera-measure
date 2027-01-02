package app.camerameasure

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class PlanColors(val wall: Int, val fill: Int, val opening: Int, val text: Int) {
    companion object {
        val SCREEN = PlanColors(0xFFE6E6F0.toInt(), 0x224ADE80, 0xFFFBBF24.toInt(), 0xFF4ADE80.toInt())
        val PAPER = PlanColors(0xFF1B1B26.toInt(), 0xFFF0F5F1.toInt(), 0xFFB45309.toInt(), 0xFF14532D.toInt())
    }
}

/** Draws a room from above, with the length of each wall outside it. */
class PlanDrawing(private val colors: PlanColors, private val scale: Float) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.fill }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.text
        textAlign = Paint.Align.CENTER
        textSize = 13 * scale
        isFakeBoldText = true
    }

    /** Leaves out the lengths when [unit] is null, for thumbnails. */
    fun draw(canvas: Canvas, room: Room, area: RectF, unit: LengthUnit?) {
        val margin = if (unit == null) 4 * scale else 36 * scale
        val left = room.corners.minOf { it.x }
        val top = room.corners.minOf { it.y }
        val roomWidth = max(room.corners.maxOf { it.x } - left, 0.01f)
        val roomHeight = max(room.corners.maxOf { it.y } - top, 0.01f)
        val zoom = min((area.width() - 2 * margin) / roomWidth, (area.height() - 2 * margin) / roomHeight)
        val x0 = area.centerX() - roomWidth * zoom / 2
        val y0 = area.centerY() - roomHeight * zoom / 2
        fun Corner.screen() = ScreenPoint(x0 + (x - left) * zoom, y0 + (y - top) * zoom)

        val outline = Path()
        room.corners.forEachIndexed { i, corner ->
            corner.screen().let { if (i == 0) outline.moveTo(it.x, it.y) else outline.lineTo(it.x, it.y) }
        }
        outline.close()
        canvas.drawPath(outline, fill)
        stroke.color = colors.wall
        stroke.strokeWidth = (if (unit == null) 2 else 5) * scale
        if (room.guessed.isEmpty()) canvas.drawPath(outline, stroke)
        else for (i in room.corners.indices) if (i !in room.guessed) {
            val (a, b) = room.wall(i).let { it.first.screen() to it.second.screen() }
            canvas.drawLine(a.x, a.y, b.x, b.y, stroke)
        }
        // Dashed as well as amber, as a plan may be printed without color.
        val dashed = Paint(stroke).apply {
            color = colors.opening
            strokeCap = Paint.Cap.BUTT
            pathEffect = DashPathEffect(floatArrayOf(stroke.strokeWidth * 2, stroke.strokeWidth * 1.5f), 0f)
        }
        for (i in room.guessed) {
            val (a, b) = room.wall(i).let { it.first.screen() to it.second.screen() }
            canvas.drawLine(a.x, a.y, b.x, b.y, dashed)
        }

        stroke.color = colors.opening
        for (opening in room.openings) {
            val a = room.along(opening.wall, opening.start).screen()
            val b = room.along(opening.wall, opening.start + opening.width).screen()
            canvas.drawLine(a.x, a.y, b.x, b.y, stroke)
            if (opening.kind == OpeningKind.DOOR && unit != null) drawSwing(canvas, a, b, room)
        }
        if (unit == null) return

        // Walls run clockwise or not depending on how the user walked, so find which side is outside.
        val outward = if (Polygon.signedArea(room.corners) > 0) 1 else -1
        for (i in room.corners.indices) {
            val (a, b) = room.wall(i).let { it.first.screen() to it.second.screen() }
            val length = hypot(b.x - a.x, b.y - a.y)
            if (length < 1f) continue
            var angle = Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat()
            if (angle > 90f) angle -= 180f
            if (angle <= -90f) angle += 180f
            val distance = 16 * scale
            canvas.save()
            canvas.translate(
                (a.x + b.x) / 2 + outward * (b.y - a.y) / length * distance,
                (a.y + b.y) / 2 - outward * (b.x - a.x) / length * distance,
            )
            canvas.rotate(angle)
            val words = unit.format(room.wallLength(i)).let { if (room.isUnsure(i)) "$it ?" else it }
            canvas.drawText(words, 0f, -(text.ascent() + text.descent()) / 2, text)
            canvas.restore()
        }
    }

    /** The quarter circle that marks a door on a floor plan, opening into the room. */
    private fun drawSwing(canvas: Canvas, hinge: ScreenPoint, edge: ScreenPoint, room: Room) {
        val radius = hypot(edge.x - hinge.x, edge.y - hinge.y)
        val start = Math.toDegrees(atan2(edge.y - hinge.y, edge.x - hinge.x).toDouble()).toFloat()
        val sweep = if (Polygon.signedArea(room.corners) > 0) 90f else -90f
        val thin = Paint(stroke).apply { strokeWidth = 1.5f * scale }
        canvas.drawArc(
            RectF(hinge.x - radius, hinge.y - radius, hinge.x + radius, hinge.y + radius), start, sweep, false, thin,
        )
        val end = Math.toRadians((start + sweep).toDouble())
        canvas.drawLine(
            hinge.x, hinge.y, hinge.x + radius * cos(end).toFloat(), hinge.y + radius * sin(end).toFloat(), thin,
        )
    }
}

/** Draws a room as a solid seen from outside. Walls facing the viewer are left open. */
class SolidDrawing(private val colors: PlanColors, private val scale: Float) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val face = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, room: Room, area: RectF, turn: Float, tilt: Float) {
        val cx = (room.corners.minOf { it.x } + room.corners.maxOf { it.x }) / 2
        val cy = (room.corners.minOf { it.y } + room.corners.maxOf { it.y }) / 2
        val reach = room.corners.maxOf { hypot(it.x - cx, it.y - cy) }
        // Sized for any angle, so the room does not grow and shrink as it turns.
        val zoom = min(area.width() / (2 * reach), area.height() / (2 * reach + room.height)) * 0.9f
        fun screen(corner: Corner, up: Float): ScreenPoint {
            val x = corner.x - cx
            val y = corner.y - cy
            val rx = x * cos(turn) - y * sin(turn)
            val ry = x * sin(turn) + y * cos(turn)
            return ScreenPoint(
                area.centerX() + rx * zoom,
                area.centerY() + (ry * sin(tilt) - (up - room.height / 2) * cos(tilt)) * zoom,
            )
        }
        fun path(vararg points: ScreenPoint) = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }

        val outline = room.corners.map { screen(it, 0f) }.toTypedArray()
        face.color = colors.fill
        canvas.drawPath(path(*outline), face)
        line.color = colors.wall
        line.strokeWidth = 2 * scale
        if (room.guessed.isEmpty()) canvas.drawPath(path(*outline), line)

        val dashes = DashPathEffect(floatArrayOf(6 * scale, 4 * scale), 0f)
        val clockwise = Polygon.signedArea(room.corners) > 0
        for (i in room.corners.indices) {
            val (a, b) = room.wall(i)
            // On screen, x across the wall tells which side of it we see.
            val runsRight = screen(b, 0f).x > screen(a, 0f).x
            val seenFromInside = runsRight == clockwise
            line.color = if (i in room.guessed) colors.opening else colors.wall
            line.pathEffect = if (i in room.guessed) dashes else null
            line.alpha = if (seenFromInside) 255 else 90
            val wall = path(screen(a, 0f), screen(b, 0f), screen(b, room.height), screen(a, room.height))
            if (seenFromInside) canvas.drawPath(wall, face)
            canvas.drawPath(wall, line)
        }
        line.pathEffect = null
        line.color = colors.opening
        for (opening in room.openings) {
            val a = room.along(opening.wall, opening.start)
            val b = room.along(opening.wall, opening.start + opening.width)
            val top = opening.bottom + opening.height
            canvas.drawPath(path(screen(a, opening.bottom), screen(b, opening.bottom), screen(b, top), screen(a, top)), line)
        }
    }
}

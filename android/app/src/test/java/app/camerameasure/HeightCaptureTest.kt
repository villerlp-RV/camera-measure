package app.camerameasure

import app.camerameasure.HeightCapture.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aims at a simulated 2.03 m door from eye level, 2.5 m away and off to one side. */
class HeightCaptureTest {
    private val capture = HeightCapture().apply { start() }
    private val eye = Vec3(1.5f, 1.6f, 2f)

    private fun aim(target: Vec3, from: Vec3 = eye): HeightCapture.Aim? {
        val length = from.distanceTo(target)
        val d = Vec3((target.x - from.x) / length, (target.y - from.y) / length, (target.z - from.z) / length)
        return capture.aim(Ray(from, d))
    }

    @Test fun doorHeight() {
        val aim = aim(Vec3(0f, 2.03f, 0f))
        assertEquals(2.03f, aim!!.top.y, 0.001f)
        assertTrue(capture.place(aim))
        assertEquals(2.03f, capture.height!!, 0.001f)
        // Locked: moving on does not change it.
        assertNull(aim(Vec3(0f, 1f, 0f)))
        assertFalse(capture.place(aim))
        assertEquals(2.03f, capture.edges(null).single().let { it.from.distanceTo(it.to) }, 0.001f)
    }

    @Test fun onlyTheVerticalPartCountsWhenAimIsOffToTheSide() {
        // 40 cm sideways as seen from the phone, at the same height.
        val aim = aim(Vec3(0.32f, 2.03f, -0.24f))!!
        assertEquals(2.03f, aim.top.y, 0.001f)
        assertEquals(0f, aim.top.x, 0f)
        val live = capture.edges(aim).single { it.labelled }
        assertEquals(2.03f, live.from.distanceTo(live.to), 0.001f)
    }

    @Test fun worksBelowEyeLevelAndFromFurtherAway() {
        assertEquals(0.75f, aim(Vec3(0f, 0.75f, 0f))!!.top.y, 0.001f)
        assertEquals(6f, aim(Vec3(0f, 6f, 0f), Vec3(-5f, 1.6f, 4f))!!.top.y, 0.001f)
    }

    @Test fun refusesAimThatCannotBeRight() {
        assertNull(aim(Vec3(0f, -0.2f, 0f)))
        assertNull(aim(Vec3(0f, 2f, 0f), Vec3(0.1f, 1.6f, 0f)))
        assertNull(aim(Vec3(0f, 12f, 0f), Vec3(1f, 1.6f, 0f)))
        assertNull(aim(Vec3(3f, 1.6f, 4f)))
        assertFalse(capture.place(null))
        assertEquals(Step.TOP, capture.step)
    }

    @Test fun undoStepsBack() {
        capture.place(aim(Vec3(0f, 1f, 0f)))
        val steps = List(3) { capture.undo(); capture.step }
        assertEquals(listOf(Step.TOP, Step.BASE, Step.BASE), steps)
        assertNull(capture.height)
    }
}

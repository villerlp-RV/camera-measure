package app.camerameasure

import app.camerameasure.PitCapture.Placed
import app.camerameasure.PitCapture.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Measures a simulated pit, 2 m by 4 m and 1.8 m deep, from beside its first corner. */
class PitCaptureTest {
    private val capture = PitCapture()
    private val eye = Vec3(-0.5f, 1.5f, -0.8f)

    private fun aimAt(x: Float, z: Float, seen: Vec3? = null): Vec3? {
        val length = eye.distanceTo(Vec3(x, 0f, z))
        return capture.aim(Ray(eye, Vec3((x - eye.x) / length, -eye.y / length, (z - eye.z) / length)), seen)
    }

    private val floor = Vec3(1f, -1.8f, 2.5f)

    private fun rim(farX: Float = 1.2f, farZ: Float = 4f) {
        capture.start()
        assertEquals(Placed.YES, capture.place(aimAt(2f, 0f)))
        assertEquals(Placed.YES, capture.place(aimAt(farX, farZ)))
        assertEquals(Step.BOTTOM, capture.step)
    }

    @Test fun wholePit() {
        rim()
        assertEquals(Placed.YES, capture.place(aimAt(1f, 2f, floor)))
        val size = capture.size!!
        // The longer side is the length, though the shorter one was marked first.
        assertEquals(4f, size.length!!, 0.001f)
        assertEquals(2f, size.width!!, 0.001f)
        assertEquals(1.8f, size.depth, 0.001f)
        assertEquals(14.4f, size.volume!!, 0.01f)
        assertEquals("14.40 m³", LengthUnit.CM.formatDigVolume(size.volume!!))
        assertEquals("508.5 ft³ (18.83 yd³)", LengthUnit.FT.formatDigVolume(size.volume!!))
    }

    @Test fun pitOnTheOtherSideOfTheEdge() {
        rim(farX = 0.5f, farZ = -4f)
        capture.place(Vec3(1f, -1.8f, -2f))
        assertEquals(4f, capture.size!!.length!!, 0.001f)
        assertEquals(14.4f, capture.size!!.volume!!, 0.01f)
    }

    @Test fun finishedOutlineIsABoxWithThreeLabels() {
        rim()
        capture.place(floor)
        val edges = capture.edges(null)
        assertEquals(13, edges.size) // Twelve sides and the depth line.
        val labels = edges.filter { it.labelled }.map { it.from.distanceTo(it.to) }
        listOf(2f, 4f, 1.8f).zip(labels).forEach { (want, got) -> assertEquals(want, got, 0.001f) }
    }

    @Test fun depthOnlySkipsTheRim() {
        capture.start()
        capture.depthOnly()
        assertEquals(Placed.YES, capture.place(floor))
        assertEquals(PitSize(null, null, 1.8f), capture.size)
        assertNull(capture.size!!.volume)
        assertEquals(2, capture.edges(null).size)
        capture.undo()
        capture.undo()
        assertEquals(Step.LENGTH, capture.step)
    }

    @Test fun depthOnlyAfterUndoForgetsTheRim() {
        rim()
        repeat(2) { capture.undo() }
        capture.depthOnly()
        capture.place(floor)
        assertNull(capture.size!!.length)
    }

    @Test fun badTapsAreRefused() {
        capture.start()
        assertEquals(Placed.TOO_SMALL, capture.place(aimAt(0.01f, 0f)))
        assertEquals(Placed.NOT_AIMED, capture.place(null))
        capture.place(aimAt(2f, 0f))
        assertEquals(Placed.TOO_SMALL, capture.place(aimAt(1f, 0.01f)))
        capture.place(aimAt(1f, 4f))
        assertEquals(Placed.TOO_SMALL, capture.place(Vec3(1f, -0.01f, 1f)))
        assertNull(capture.size)
    }

    @Test fun undoStepsBack() {
        rim()
        capture.place(floor)
        val steps = List(5) { capture.undo(); capture.step }
        assertEquals(listOf(Step.BOTTOM, Step.WIDTH, Step.LENGTH, Step.CORNER, Step.CORNER), steps)
    }
}

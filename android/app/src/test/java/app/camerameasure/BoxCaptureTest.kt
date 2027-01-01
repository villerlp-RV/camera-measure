package app.camerameasure

import app.camerameasure.BoxCapture.Placed
import app.camerameasure.BoxCapture.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** Measures a simulated 66 x 43 x 41 cm cooler, turned at an angle, from in front and above. */
class BoxCaptureTest {
    private val capture = BoxCapture()
    private val angle = 0.5f

    /** A position on the cooler: across the front, up, and back from the front. */
    private fun at(across: Float, up: Float, back: Float) =
        Vec3(across * cos(angle) + back * sin(angle), up, across * sin(angle) - back * cos(angle))

    private fun aimFrom(eye: Vec3, target: Vec3): Vec3? {
        val length = eye.distanceTo(target)
        val d = Vec3((target.x - eye.x) / length, (target.y - eye.y) / length, (target.z - eye.z) / length)
        return capture.aim(Ray(eye, d))
    }

    private val eye = at(0.3f, 0.9f, -0.9f)
    private fun tap(target: Vec3) = capture.place(aimFrom(eye, target))

    private fun measure() {
        capture.start()
        assertEquals(Placed.YES, tap(at(0.66f, 0f, 0f)))
        assertEquals(Placed.YES, tap(at(0.2f, 0.41f, 0f)))
        assertEquals(Placed.YES, tap(at(0.5f, 0.41f, 0.43f)))
    }

    @Test fun coolerHasTheRightSize() {
        measure()
        val size = capture.size!!
        assertEquals(0.66f, size.width, 0.001f)
        assertEquals(0.41f, size.height, 0.001f)
        assertEquals(0.43f, size.depth, 0.001f)
        assertEquals("4.11 ft³", LengthUnit.IN.formatCapacity(size.volume))
    }

    @Test fun startingFromTheRightCornerGivesTheSameSize() {
        capture.start()
        // The origin is now the right corner, so the front runs the other way.
        fun mirrored(across: Float, up: Float, back: Float) = at(across - 0.66f, up, back)
        val from = mirrored(0.3f, 0.9f, -0.9f)
        capture.place(aimFrom(from, mirrored(0f, 0f, 0f)))
        capture.place(aimFrom(from, mirrored(0.3f, 0.41f, 0f)))
        capture.place(aimFrom(from, mirrored(0.3f, 0.41f, 0.43f)))
        val size = capture.size!!
        assertEquals(0.66f, size.width, 0.001f)
        assertEquals(0.43f, size.depth, 0.001f)
    }

    @Test fun finishedOutlineHasTwelveEdgesAndThreeLabels() {
        measure()
        val edges = capture.edges(null)
        assertEquals(12, edges.size)
        val labels = edges.filter { it.labelled }.map { it.from.distanceTo(it.to) }.sorted()
        listOf(0.41f, 0.43f, 0.66f).zip(labels).forEach { (want, got) -> assertEquals(want, got, 0.001f) }
    }

    @Test fun depthNeedsAViewOfTheTop() {
        capture.start()
        tap(at(0.66f, 0f, 0f))
        tap(at(0.2f, 0.41f, 0f))
        assertNull(aimFrom(at(0.3f, 0.3f, -0.9f), at(0.3f, 0.2f, 0.4f)))
        assertEquals(Placed.NOT_AIMED, capture.place(null))
        assertEquals(Step.DEPTH, capture.step)
    }

    @Test fun spaceInFrontIsNotItsDepth() {
        capture.start()
        tap(at(0.66f, 0f, 0f))
        tap(at(0.2f, 0.41f, 0f))
        // Just below the top front edge, the line of sight meets the top's level short of the front.
        assertNull(aimFrom(eye, at(0.3f, 0.3f, 0f)))
        assertTrue(capture.isInFront)
        assertEquals(Placed.NOT_AIMED, tap(at(0.3f, 0.1f, 0f)))
        assertEquals(R.string.box_in_front, BoxState(Step.DEPTH, problem = Problem.NONE, inFront = true).hint)
        // Leaning over the object to see its back edge does not turn it round.
        assertEquals(Placed.YES, capture.place(aimFrom(at(0.3f, 0.9f, 0.1f), at(0.3f, 0.41f, 0.43f))))
        assertEquals(false, capture.isInFront)
        assertEquals(0.43f, capture.size!!.depth, 0.001f)
    }

    @Test fun tapsInTheSamePlaceAreRefused() {
        capture.start()
        assertEquals(Placed.TOO_SMALL, tap(at(0.002f, 0f, 0f)))
        assertEquals(Step.WIDTH, capture.step)
    }

    @Test fun aimingUpTheObjectIsNotItsWidth() {
        capture.start()
        val front = Vec3(0f, 0.5f, 0.8f)
        // Up a 20 cm candle standing on the first corner: the view lands on the table behind it.
        assertNull(aimFrom(front, Vec3(0.01f, 0.15f, 0f)))
        assertTrue(capture.isInLine)
        assertEquals(Placed.NOT_AIMED, capture.place(aimFrom(front, Vec3(0.01f, 0.15f, 0f))))
        assertEquals(Step.WIDTH, capture.step)
        // To the side is fine, even when the front is turned well away.
        assertEquals(0.34f, aimFrom(front, Vec3(0.17f, 0f, -0.295f))!!.distanceTo(ORIGIN), 0.01f)
        assertEquals(false, capture.isInLine)
    }

    @Test fun undoStepsBack() {
        measure()
        val steps = List(5) { capture.undo(); capture.step }
        assertEquals(listOf(Step.DEPTH, Step.HEIGHT, Step.WIDTH, Step.FIRST, Step.FIRST), steps)
        assertTrue(capture.edges(null).isEmpty())
    }
}

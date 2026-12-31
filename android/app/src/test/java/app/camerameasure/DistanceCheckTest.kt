package app.camerameasure

import app.camerameasure.StretchedSurface.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DistanceCheckTest {
    @Test fun floorBehindAStretchedBedIsFound() {
        // The bed's surface reaches into the line of sight at 1.5 m. The floor is at 3.3 m.
        assertEquals(Verdict.SEEN_THROUGH, StretchedSurface.judge(listOf(1.5f, 3.3f), 3.2f))
        assertFalse(StretchedSurface.agrees(1.5f, 3.2f))
        assertTrue(StretchedSurface.agrees(3.3f, 3.2f))
    }

    @Test fun depthAloneIsNotEnough() {
        assertEquals(Verdict.UNCLEAR, StretchedSurface.judge(listOf(1.5f), 3.2f))
    }

    @Test fun realSurfacesAreKept() {
        // A real table, with the floor known below it.
        assertEquals(Verdict.FINE, StretchedSurface.judge(listOf(1.5f, 3.3f), 1.6f))
        assertEquals(Verdict.FINE, StretchedSurface.judge(listOf(1.5f), 1.7f))
        assertEquals(Verdict.FINE, StretchedSurface.judge(listOf(0.4f), 0.52f))
        assertEquals(Verdict.FINE, StretchedSurface.judge(listOf(1.5f), null))
        assertEquals(Verdict.FINE, StretchedSurface.judge(listOf(3f), 9f))
        assertEquals(Verdict.FINE, StretchedSurface.judge(emptyList(), 2f))
    }

    @Test fun aBaseLockedTooNearIsNoticed() {
        val check = BaseCheck()
        repeat(19) { check.update(1.5f, 3.3f) }
        assertFalse(check.isDoubtful)
        check.update(1.5f, 3.3f)
        assertTrue(check.isDoubtful)
        check.update(1.5f, 1.5f)
        assertTrue(check.isDoubtful)
        check.reset()
        assertFalse(check.isDoubtful)
    }

    @Test fun thingsInTheWayAndStrayFramesAreIgnored() {
        val check = BaseCheck()
        repeat(100) { check.update(3.3f, 1f) }
        repeat(100) { check.update(3.3f, null) }
        repeat(100) { check.update(3.3f, if (it % 10 == 0) 3.3f else 5f) }
        repeat(100) { check.update(3.3f, 3.7f) }
        assertFalse(check.isDoubtful)
    }

    @Test fun aBaseTooNearShrinksTheHeightByTheSameShare() {
        // Eye 1.17 m up, floor 3.3 m away, 1.972 m tall, but the base locks at 46% of the way.
        val eye = Vec3(0f, 1.17f, 3.3f)
        val k = 0.4575f
        val base = Vec3(0f, eye.y * (1 - k), eye.z * (1 - k))
        val top = Vec3(0f, 1.972f, 0f)
        val length = eye.distanceTo(top)
        val ray = Ray(eye - base, Vec3(0f, (top.y - eye.y) / length, -eye.z / length))
        val height = HeightCapture().apply { start() }.aim(ray)!!.top.y
        assertEquals(35.5f, height / 0.0254f, 0.1f)
    }
}

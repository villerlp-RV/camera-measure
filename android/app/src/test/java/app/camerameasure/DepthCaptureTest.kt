package app.camerameasure

import app.camerameasure.DepthCapture.Candidate
import app.camerameasure.DepthCapture.Step
import app.camerameasure.Pit.Source.DEPTH
import app.camerameasure.Pit.Source.PLANE
import app.camerameasure.Pit.Source.POINT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class DepthCaptureTest {
    private val eye = Vec3(0.3f, 1.5f, 1.2f)

    /** Nine spots, 6 cm apart, on the surface through [at] that faces [normal]. */
    private fun patch(at: Vec3, normal: Vec3, rough: Float = 0f): List<Vec3> {
        val u = (if (kotlin.math.abs(normal.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)).cross(normal).unit()
        val v = normal.cross(u)
        return (0..8).map {
            val a = (it % 3 - 1) * 0.06f
            val b = (it / 3 - 1) * 0.06f
            val c = if (it % 2 == 0) rough else -rough
            Vec3(
                at.x + u.x * a + v.x * b + normal.x * c,
                at.y + u.y * a + v.y * b + normal.y * c,
                at.z + u.z * a + v.z * b + normal.z * c,
            )
        }
    }

    private fun assertClose(want: Vec3, got: Vec3?) = assertEquals(0f, want.distanceTo(got!!), 0.002f)

    /** Turns [p] by a rotation, as ARCore's Pose does. */
    private fun turn(q: FloatArray, p: Vec3): Vec3 {
        val axis = Vec3(q[0], q[1], q[2])
        val t = axis.cross(p).let { Vec3(it.x * 2, it.y * 2, it.z * 2) }
        val s = axis.cross(t)
        return Vec3(p.x + q[3] * t.x + s.x, p.y + q[3] * t.y + s.y, p.z + q[3] * t.z + s.z)
    }

    @Test fun findsWhichWayASurfaceFaces() {
        val floor = Vec3(0f, 1f, 0f)
        val wall = Vec3(0f, 0f, 1f)
        val ramp = Vec3(0f, cos(0.5f), sin(0.5f))
        for (n in listOf(floor, wall, ramp)) assertClose(n, SurfaceFit.normal(patch(ORIGIN, n), eye))
    }

    @Test fun nearlyUprightOrLevelIsMadeExact() {
        assertClose(Vec3(0f, 0f, 1f), SurfaceFit.normal(patch(ORIGIN, Vec3(0f, sin(0.05f), cos(0.05f))), eye))
        assertClose(Vec3(0f, 1f, 0f), SurfaceFit.normal(patch(ORIGIN, Vec3(0f, cos(0.05f), sin(0.05f))), eye))
        // Ten degrees is a real slope, so it is kept.
        val slope = Vec3(0f, cos(0.175f), sin(0.175f))
        assertClose(slope, SurfaceFit.normal(patch(ORIGIN, slope), eye))
    }

    @Test fun edgesAndRoughPatchesAreRefused() {
        val wall = Vec3(0f, 0f, 1f)
        assertNotNull(SurfaceFit.normal(patch(ORIGIN, wall, rough = 0.004f), eye))
        assertNull(SurfaceFit.normal(patch(ORIGIN, wall, rough = 0.04f), eye))
        assertNull(SurfaceFit.normal(patch(ORIGIN, wall).take(5), eye))
    }

    @Test fun rotationPointsUpOutOfTheSurface() {
        for (n in listOf(Vec3(0f, 1f, 0f), Vec3(0f, -1f, 0f), Vec3(1f, 0f, 0f), Vec3(0f, cos(2f), sin(2f)))) {
            assertClose(n, turn(SurfaceFit.rotationTo(n), Vec3(0f, 1f, 0f)))
        }
    }

    @Test fun depthIsSquareToTheSurfaceHoweverFarAcross() {
        val capture = DepthCapture()
        capture.start()
        assertTrue(capture.place(Vec3(0.6f, -0.12f, 0.3f)))
        assertEquals(-0.12f, capture.offset!!, 0f)
        assertEquals(0.12f, capture.edges(null).single { it.labelled }.let { it.from.distanceTo(it.to) }, 1e-6f)
        assertFalse(capture.place(ORIGIN))
        assertEquals(R.string.depth_done_in, DepthState(Step.DONE, false, -0.12f, Problem.NONE).hint)
        assertEquals(R.string.depth_done_out, DepthState(Step.DONE, false, 0.12f, Problem.NONE).hint)
        assertEquals(R.string.depth_done_level, DepthState(Step.DONE, false, -0.004f, Problem.NONE).hint)
    }

    @Test fun surfaceStretchedOverARecessIsIgnored() {
        val stretched = Candidate(PLANE, 0f, 1f)
        assertEquals(1, DepthCapture.seen(listOf(stretched, Candidate(DEPTH, -0.3f, 1.3f))))
        assertEquals(1, DepthCapture.seen(listOf(stretched, Candidate(POINT, -0.3f, 1.3f))))
        // A shallow recess is not mistaken for the surface in front of it.
        assertEquals(1, DepthCapture.seen(listOf(stretched, Candidate(DEPTH, -0.03f, 1.03f))))
        assertEquals(2, DepthCapture.seen(listOf(stretched, Candidate(DEPTH, -0.3f, 1.3f), Candidate(PLANE, -0.302f, 1.302f))))
    }

    @Test fun theSurfaceItselfReadsAsLevel() {
        assertEquals(0, DepthCapture.seen(listOf(Candidate(PLANE, 0f, 1f), Candidate(DEPTH, -0.004f, 1.004f))))
        assertEquals(0, DepthCapture.seen(listOf(Candidate(PLANE, 0f, 1f))))
        assertNull(DepthCapture.seen(emptyList()))
    }

    @Test fun undoStepsBack() {
        val capture = DepthCapture()
        capture.start()
        capture.place(Vec3(0f, 0.1f, 0f))
        val steps = List(3) { capture.undo(); capture.step }
        assertEquals(listOf(Step.SPOT, Step.SURFACE, Step.SURFACE), steps)
        assertNull(capture.offset)
    }
}

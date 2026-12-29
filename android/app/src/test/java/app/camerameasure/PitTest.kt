package app.camerameasure

import app.camerameasure.Pit.Candidate
import app.camerameasure.Pit.Source.DEPTH
import app.camerameasure.Pit.Source.PLANE
import app.camerameasure.Pit.Source.POINT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The ground is at -1.4 m, as ARCore puts the phone near 0. */
class PitTest {
    private val ground = -1.4f
    private val falseGround = Candidate(PLANE, -1.4f, 2f)

    private fun bottom(vararg candidates: Candidate) = Pit.bottom(ground, candidates.toList())

    @Test fun groundStretchedOverTheHoleIsIgnored() {
        assertEquals(1, bottom(falseGround, Candidate(DEPTH, -3.2f, 4.5f)))
        assertEquals(1, bottom(falseGround, Candidate(POINT, -3.2f, 4.5f)))
    }

    @Test fun aFlatBottomIsPreferredWhenItAgreesWithDepth() {
        assertEquals(2, bottom(falseGround, Candidate(DEPTH, -3.2f, 4.5f), Candidate(PLANE, -3.22f, 4.53f)))
        assertEquals(1, bottom(falseGround, Candidate(DEPTH, -2.4f, 3.4f), Candidate(PLANE, -3.2f, 4.5f)))
    }

    @Test fun realGroundHidesAnythingBelowIt() =
        assertNull(bottom(falseGround, Candidate(DEPTH, -1.41f, 2.01f), Candidate(PLANE, -3.2f, 4.5f)))

    @Test fun phonesWithoutDepthUseTheNearestSurfaceBelowGround() {
        assertEquals(1, bottom(falseGround, Candidate(PLANE, -3.2f, 4.5f), Candidate(POINT, -3.3f, 4.7f)))
        assertNull(bottom(falseGround))
        assertNull(bottom())
    }
}

package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class TrustCheckTest {
    private val check = TrustCheck()
    private val second = 1_000_000_000L

    private fun lean(degrees: Double) = Math.toRadians(degrees).let { Vec3(9.81f * sin(it).toFloat(), 9.81f * cos(it).toFloat(), 0f) }

    @Test fun aLeanThatLastsIsCaught() {
        check.update(ORIGIN, lean(4.5), 2f, second)
        assertEquals(4.5f, check.tilt!!, 0.05f)
        assertFalse(check.isTilted(second))
        check.update(ORIGIN, lean(4.5), 2f, 2 * second)
        assertTrue(check.isTilted(2 * second))
        check.update(ORIGIN, lean(1.0), 2f, 3 * second)
        assertFalse(check.isTilted(3 * second))
    }

    @Test fun aJoltIsNotALean() {
        check.update(ORIGIN, lean(6.0), 2f, second)
        check.update(ORIGIN, lean(0.5), 2f, second + second / 5)
        check.update(ORIGIN, lean(6.0), 2f, 2 * second)
        assertFalse(check.isTilted(2 * second))
    }

    @Test fun phonesWithoutAGravitySensorStillWork() {
        check.update(ORIGIN, null, 2f, second)
        check.update(ORIGIN, null, 2f, 9 * second)
        assertFalse(check.isTilted(9 * second))
    }

    @Test fun farThingsNeedMoreMovement() {
        check.update(ORIGIN, null, 3f, 1)
        assertTrue(check.needsStep(3f))
        check.update(Vec3(0.2f, 0f, 0f), null, 3f, 2)
        assertFalse(check.needsStep(0.6f))
        assertTrue(check.needsStep(3f))
        check.update(Vec3(0.65f, 0f, 0f), null, 3f, 2)
        assertFalse(check.needsStep(16f))
        assertFalse(check.needsStep(null))
        // Coming back does not undo it.
        check.update(ORIGIN, null, 3f, 3)
        assertEquals(0.65f, check.moved, 1e-6f)
    }

    @Test fun aJumpingDistanceIsNotSteady() {
        assertFalse(check.isSteady)
        for (i in 1..8) check.update(ORIGIN, null, 3f + 0.02f * i, i.toLong())
        assertTrue(check.isSteady)
        check.update(ORIGIN, null, 16f, 9)
        assertFalse(check.isSteady)
        for (i in 10..17) check.update(ORIGIN, null, 3f, i.toLong())
        assertTrue(check.isSteady)
    }

    @Test fun aSpotThatJumpsByASeventhIsNotSteady() {
        for (i in 1..8) check.update(ORIGIN, null, if (i < 5) 0.3f else 0.345f, i.toLong())
        assertFalse(check.isSteady)
    }

    @Test fun aNewSessionStartsAfresh() {
        check.update(ORIGIN, lean(9.0), 3f, 1)
        check.update(Vec3(1f, 0f, 0f), lean(9.0), 3f, second)
        check.reset()
        assertEquals(0f, check.moved, 0f)
        assertFalse(check.isTilted(5 * second))
        assertFalse(check.isSteady)
    }
}

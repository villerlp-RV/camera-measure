package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AimAverageTest {
    private val forward = Ray(ORIGIN, Vec3(0f, 0f, -1f))
    private val average = AimAverage()

    @Test fun oneBadFrameDoesNotMoveThePoint() {
        repeat(10) { average.add(forward, Vec3(0f, 0f, -0.6f)) }
        assertEquals(-0.6f, average.add(forward, Vec3(0f, 0f, -0.7f)).z, 1e-6f)
    }

    @Test fun scatterIsSmoothed() {
        val last = (1..15).map { average.add(forward, Vec3(0f, 0f, if (it % 2 == 0) -0.58f else -0.62f)) }.last()
        assertTrue(last.z in -0.62f..-0.58f)
        assertEquals(0f, last.x, 0f)
    }

    @Test fun movingToANewSpotForgetsTheOldOne() {
        repeat(15) { average.add(forward, Vec3(0f, 0f, -0.6f)) }
        val aside = Ray(ORIGIN, Vec3(0.6f, 0f, -0.8f))
        assertEquals(1f, average.add(aside, Vec3(0.6f, 0f, -0.8f)).distanceTo(ORIGIN), 1e-5f)
    }

    @Test fun finishedLengthDoesNotChange() {
        val length = LockedLength(0.292f)
        length.update(0.295f)
        assertFalse(length.isDoubtful)
        length.update(0.31f)
        assertTrue(length.isDoubtful)
        length.update(0.292f)
        assertTrue(length.isDoubtful)
        assertEquals(0.292f, length.metres, 0f)
    }

    @Test fun showsWhereALengthHasSettled() {
        val length = LockedLength(0.668f)
        assertEquals(0.668f, length.recent, 0f)
        repeat(60) { length.update(if (it % 2 == 0) 0.710f else 0.712f) }
        assertEquals(0.711f, length.recent, 0.001f)
        assertEquals(0.668f, length.metres, 0f)
    }

    @Test fun shortLengthsAreNotCalledDoubtfulForAHairsBreadth() {
        val length = LockedLength(0.03f)
        length.update(0.034f)
        assertFalse(length.isDoubtful)
    }
}

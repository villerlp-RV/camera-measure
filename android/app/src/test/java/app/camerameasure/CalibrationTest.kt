package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalibrationTest {
    @Test fun factorComesFromTheRealLength() =
        assertEquals(1.02f, (Calibration.work(1f, 1.02f) as Calibration.Result.Good).scale, 1e-6f)

    @Test fun shortThingsAreRefused() =
        assertEquals(Calibration.Result.TooShort, Calibration.work(0.305f, 0.3f))

    @Test fun badPointsAreNotCalibratedAway() {
        assertEquals(Calibration.Result.TooFarOff, Calibration.work(1f, 0.67f))
        assertEquals(Calibration.Result.TooFarOff, Calibration.work(1f, 0f))
    }

    @Test fun description() {
        assertEquals("+1.5%", Calibration.describe(1.015f))
        assertEquals("-2.0%", Calibration.describe(0.98f))
        assertNull(Calibration.describe(1f))
    }
}

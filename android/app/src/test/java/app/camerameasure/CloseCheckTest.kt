package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloseCheckTest {
    @Test fun lensAtFourInchesIsTooCloseWhateverArSays() {
        assertTrue(CloseCheck.isTooClose(focus = 0.1f, surface = 0.7f))
        assertTrue(CloseCheck.isTooClose(focus = 0.1f, surface = null))
    }

    @Test fun surfaceFarBehindTheFocusIsRefused() =
        assertTrue(CloseCheck.isTooClose(focus = 0.3f, surface = 1f))

    @Test fun normalDistancesAreFine() {
        assertFalse(CloseCheck.isTooClose(focus = 0.35f, surface = 0.4f))
        assertFalse(CloseCheck.isTooClose(focus = 1.2f, surface = 4f))
        assertFalse(CloseCheck.isTooClose(focus = null, surface = 0.5f))
        assertFalse(CloseCheck.isTooClose(focus = null, surface = null))
    }

    @Test fun surfaceDistanceCountsWhenTheLensDoesNotReport() =
        assertTrue(CloseCheck.isTooClose(focus = null, surface = 0.12f))

    @Test fun focusConversion() {
        assertEquals(0.1f, CloseCheck.focusMetres(10f)!!, 1e-6f)
        assertNull(CloseCheck.focusMetres(0f))
        assertNull(CloseCheck.focusMetres(null))
    }
}

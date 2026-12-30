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
        assertTrue(CloseCheck.isTooClose(focus = 0.5f, surface = 1.5f))

    @Test fun normalDistancesAreFine() {
        assertFalse(CloseCheck.isTooClose(focus = 0.28f, surface = 0.28f))
        assertTrue(CloseCheck.isTooClose(focus = null, surface = 0.22f))
        assertFalse(CloseCheck.isTooClose(focus = 1.2f, surface = 4f))
        assertFalse(CloseCheck.isTooClose(focus = null, surface = 0.5f))
        assertFalse(CloseCheck.isTooClose(focus = null, surface = null))
    }

    @Test fun surfaceDistanceCountsWhenTheLensDoesNotReport() =
        assertTrue(CloseCheck.isTooClose(focus = null, surface = 0.12f))

    @Test fun nearLensWithAFarSurfaceIsRefusedWithoutRealDistances() {
        // About 8 in from a ruler, with AR seeing something 7 ft away.
        assertTrue(CloseCheck.isMismatch(CloseCheck.focusShare(5f, 10f), 2.2f))
        assertFalse(CloseCheck.isMismatch(CloseCheck.focusShare(3f, 10f), 0.4f))
        assertFalse(CloseCheck.isMismatch(CloseCheck.focusShare(0.5f, 10f), 2.2f))
        assertFalse(CloseCheck.isMismatch(null, 2.2f))
    }

    @Test fun lensThatCannotMoveSaysNothing() {
        assertNull(CloseCheck.focusShare(0f, 0f))
        assertNull(CloseCheck.focusShare(null, 10f))
        assertNull(CloseCheck.focusShare(5f, null))
        assertEquals(0.5f, CloseCheck.focusShare(5f, 10f)!!, 1e-6f)
    }

    @Test fun focusConversion() {
        assertEquals(0.1f, CloseCheck.focusMetres(10f)!!, 1e-6f)
        assertNull(CloseCheck.focusMetres(0f))
        assertNull(CloseCheck.focusMetres(null))
    }
}

package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {
    // A camera at the origin looking along -z, with a 90 degree view.
    private val projector = Projector(
        floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, -1f, -1f, 0f, 0f, -0.02f, 0f), 1000, 1000,
    )
    private val area = LabelArea(10f, 100f, 990f, 800f)

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float) = ScreenLine(ScreenPoint(x1, y1), ScreenPoint(x2, y2))
    private fun label(line: ScreenLine) = LabelPlacement.above(line, 200f, 60f, 12f, area)

    @Test fun distanceIsInMetres() = assertEquals(0.5f, Vec3(0f, 0.3f, 0f).distanceTo(Vec3(0.4f, 0f, 0f)), 1e-6f)

    @Test fun centreOfViewIsCentreOfScreen() = assertEquals(ScreenPoint(500f, 500f), projector.point(Vec3(0f, 0f, -2f)))

    @Test fun upInTheRoomIsUpOnTheScreen() = assertEquals(ScreenPoint(750f, 250f), projector.point(Vec3(1f, 1f, -2f)))

    @Test fun pointBehindCameraIsHidden() = assertNull(projector.point(Vec3(0f, 0f, 1f)))

    @Test fun lineIsKeptWhenOneEndIsBehindCamera() {
        val result = projector.line(Vec3(0f, 0f, -1f), Vec3(1f, 0f, 1f))!!
        assertEquals(500f, result.start.x, 0.01f)
        assertTrue(result.end.x > 1000f)
        assertNull(projector.line(Vec3(0f, 0f, 1f), Vec3(1f, 0f, 1f)))
    }

    @Test fun labelSitsAboveAFlatLine() = assertEquals(ScreenPoint(500f, 458f), label(line(300f, 500f, 700f, 500f)))

    @Test fun labelIsTheSameWhicheverEndIsFirst() =
        assertEquals(label(line(300f, 400f, 700f, 500f)), label(line(700f, 500f, 300f, 400f)))

    @Test fun labelSitsBesideAnUprightLineWithoutTouchingIt() {
        val center = label(line(500f, 200f, 500f, 600f))!!
        assertEquals(112f, kotlin.math.abs(center.x - 500f), 0.01f)
        assertEquals(400f, center.y, 0.01f)
    }

    @Test fun labelFollowsTheVisiblePartWhenAPointIsOffScreen() {
        val center = label(line(-5000f, 500f, 500f, 500f))!!
        assertEquals(255f, center.x, 0.01f)
    }

    @Test fun labelStaysClearOfTheControls() {
        val center = label(line(300f, 105f, 700f, 105f))!!
        assertEquals(130f, center.y, 0.01f)
    }

    @Test fun labelHidesWhenTheLineIsOutOfView() = assertNull(label(line(-500f, 500f, -100f, 500f)))

    @Test fun labelWorksWhileBothEndsTouch() = assertNotNull(label(line(500f, 400f, 500f, 400f)))

    @Test fun unitsFormat() {
        assertEquals("25.0 cm", LengthUnit.CM.format(0.25f))
        assertEquals("1,250 mm", LengthUnit.MM.format(1.25f))
        assertEquals("9.8 in", LengthUnit.IN.format(0.25f))
        assertEquals("10.76 ft", LengthUnit.FT.format(3.28f))
        assertEquals("1.25 m", LengthUnit.M.format(1.25f))
        assertEquals(LengthUnit.CM, LengthUnit.FT.next())
    }
}

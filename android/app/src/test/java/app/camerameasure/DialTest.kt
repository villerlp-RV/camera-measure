package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Test

class DialTest {
    @Test fun longHandTurnsOnceAFoot() {
        val inch = 0.0254f
        assertEquals(90f, DialScale.FEET.longHand(3 * inch), 0.01f)
        assertEquals(180f, DialScale.FEET.longHand(42 * inch), 0.05f)
        assertEquals(0f, DialScale.FEET.longHand(0f), 0f)
    }

    @Test fun shortHandCountsFeet() {
        assertEquals(126f, DialScale.FEET.shortHand(3.5f * 0.3048f), 0.05f)
        assertEquals(36f, DialScale.FEET.shortHand(11f * 0.3048f), 0.05f)
    }

    @Test fun metricTurnsOnceAMetre() {
        assertEquals(90f, DialScale.METRES.longHand(1.25f), 0.01f)
        assertEquals(45f, DialScale.METRES.shortHand(1.25f), 0.01f)
    }

    @Test fun gaugeScalesTurnLikeADepthGauge() {
        assertEquals(90f, DialScale.GAUGE_INCH.longHand(GaugeUnit.metres(GaugeUnit.INCH.parse("0.125")!!)), 0.1f)
        assertEquals(45f, DialScale.GAUGE_INCH.shortHand(GaugeUnit.metres(GaugeUnit.INCH.parse("0.125")!!)), 0.1f)
        assertEquals(180f, DialScale.GAUGE_MM.longHand(GaugeUnit.metres(GaugeUnit.MM.parse("2.5")!!)), 0.1f)
    }

    @Test fun scaleFollowsTheUnit() {
        val feet = LengthUnit.entries.filter { DialScale.of(it) == DialScale.FEET }
        assertEquals(listOf(LengthUnit.IN, LengthUnit.FT), feet)
    }

    @Test fun labelsKeepOffTheDial() {
        val dial = LabelArea(600f, 200f, 860f, 460f)
        assertEquals(ScreenPoint(490f, 300f), LabelPlacement.clearOf(ScreenPoint(650f, 300f), 200f, 80f, dial, 10f))
        val clear = ScreenPoint(300f, 300f)
        assertEquals(clear, LabelPlacement.clearOf(clear, 200f, 80f, dial, 10f))
        val below = ScreenPoint(650f, 600f)
        assertEquals(below, LabelPlacement.clearOf(below, 200f, 80f, dial, 10f))
    }
}

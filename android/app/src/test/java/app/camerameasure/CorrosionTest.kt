package app.camerameasure

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Measures corrosion of known size in drawn photos of a steel plate with a bank card on it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class CorrosionTest {
    /** A camera [far] metres above the plate and leaning by [tilt] radians. */
    private class Camera(val w: Int, val h: Int, val tilt: Float, val far: Float = 0.35f) {
        private val focal = h * 0.9f

        fun copy(far: Float) = Camera(w, h, tilt, far)

        /** Where a pixel lands on the plate, in metres from its middle. */
        fun plate(p: ScreenPoint): ScreenPoint {
            val x = (p.x - w / 2f) / focal
            val y = (p.y - h / 2f) / focal
            val t = far / (cos(tilt) - y * sin(tilt))
            return ScreenPoint(x * t, (y * cos(tilt) + sin(tilt)) * t - far * sin(tilt) / cos(tilt))
        }

        fun photo(s: ScreenPoint): ScreenPoint {
            val y = s.y + far * sin(tilt) / cos(tilt)
            val depth = y * sin(tilt) + far * cos(tilt)
            return ScreenPoint(w / 2f + s.x / depth * focal, h / 2f + (y * cos(tilt) - far * sin(tilt)) / depth * focal)
        }
    }

    private val letter = listOf(-0.1f to -0.09f, 0.1159f to -0.09f, 0.1159f to 0.1894f, -0.1f to 0.1894f)
        .map { ScreenPoint(it.first, it.second) }

    private val card = listOf(-0.05f to -0.1f, 0.0356f to -0.1f, 0.0356f to -0.04602f, -0.05f to -0.04602f)
        .map { ScreenPoint(it.first, it.second) }

    /** An oval 4 x 2 in, turned by 30 degrees. */
    private fun oval(p: ScreenPoint): Boolean {
        val c = cos(PI / 6).toFloat()
        val s = sin(PI / 6).toFloat()
        val x = p.x * c + (p.y - 0.03f) * s
        val y = -p.x * s + (p.y - 0.03f) * c
        return hypot(x / 0.0508f, y / 0.0254f) < 1
    }

    private fun draw(camera: Camera, rust: Int = 0x8A4B22, patch: (ScreenPoint) -> Boolean): IntArray {
        val random = Random(5)
        return IntArray(camera.w * camera.h) { i ->
            val p = ScreenPoint(i % camera.w + 0.5f, i / camera.w + 0.5f)
            val s = camera.plate(p)
            val onCard = s.x in card[0].x..card[1].x && s.y in card[0].y..card[2].y
            val base = if (onCard) 0xC03028 else if (patch(s)) rust else 0x8C9096
            // Brighter on one side, with grain, and blotches in the rust.
            val light = 0.8f + 0.4f * p.x / camera.w + random.nextGaussian().toFloat() * 0.06f +
                if (patch(s)) 0.15f * sin(s.x * 700) * cos(s.y * 500) else 0f
            val rgb = listOf(16, 8, 0).map { ((base shr it and 255) * light).toInt().coerceIn(0, 255) }
            0xFF shl 24 or (rgb[0] shl 16) or (rgb[1] shl 8) or rgb[2]
        }
    }

    private val straight = Camera(450, 600, 0f)
    private fun Camera.corners() = card.map(::photo)
    private fun Camera.scale() = FlatScale.rectangle(corners(), 0.0856f, 0.05398f, WHOLE)!!
    private fun near(want: Float, got: Float, share: Float) = assertEquals(want, got, want * share)

    @Test fun theTestCameraAgreesWithItself() {
        val camera = Camera(450, 600, 0.4f)
        val p = ScreenPoint(0.03f, -0.05f)
        val back = camera.plate(camera.photo(p))
        assertEquals(p.x, back.x, 1e-5f)
        assertEquals(p.y, back.y, 1e-5f)
    }

    @Test fun cardGivesSizesAtASlantEitherWayRound() {
        for (tilt in listOf(-0.7f, -0.3f, 0f, 0.2f, 0.4f, 0.7f)) {
            val camera = Camera(450, 600, tilt)
            val a = camera.photo(ScreenPoint(-0.03f, 0f))
            val b = camera.photo(ScreenPoint(0.05f, 0.06f))
            for (first in 0..3) {
                val corners = camera.corners().let { it.drop(first) + it.take(first) }
                val scale = FlatScale.rectangle(corners, 0.0856f, 0.05398f, WHOLE)!!
                val (p, q) = scale.surface(a) to scale.surface(b)
                near(0.1f, hypot(q.x - p.x, q.y - p.y), 0.002f)
                val back = scale.photo(p)
                assertEquals(a.x, back.x, 0.01f)
                // Letter paper is nearer to square, so its sides are easier to mix up.
                val paper = camera.copy(0.6f).run {
                    val marks = letter.map(::photo).let { it.drop(first) + it.take(first) }
                    val sheet = FlatScale.rectangle(marks, 0.2794f, 0.2159f, WHOLE)!!
                    val (c, d) = sheet.surface(photo(ScreenPoint(-0.03f, 0f))) to sheet.surface(photo(ScreenPoint(0.05f, 0.06f)))
                    hypot(d.x - c.x, d.y - c.y)
                }
                near(0.1f, paper, 0.002f)
            }
        }
        assertEquals(1f, straight.scale().stretchAt(ScreenPoint(225f, 300f)), 0.01f)
        assertTrue(Camera(450, 600, -0.75f).run { scale().stretchAt(corners()[0]) } > 1.25f)
    }

    @Test fun crossedCornersAndShortLinesAreRefused() {
        val c = straight.corners()
        assertNull(FlatScale.rectangle(listOf(c[0], c[2], c[1], c[3]), 0.0856f, 0.05398f, WHOLE))
        assertNull(FlatScale.line(ScreenPoint(1f, 1f), ScreenPoint(4f, 1f), 0.3f))
        assertNull(FlatScale.line(ScreenPoint(1f, 1f), ScreenPoint(400f, 1f), 0f))
    }

    @Test fun rustIsFoundAndSizedUnaided() {
        for (tilt in listOf(0f, 0.3f)) {
            val camera = Camera(450, 600, tilt)
            val finder = PatchFinder(draw(camera, patch = ::oval), camera.w, camera.h)
            // The card is red, which must not count as rust.
            val patches = finder.patches(finder.find(camera.corners(), emptyList(), 0f), camera.scale())
            assertEquals(1, patches.size)
            near(0.1016f, patches[0].length, 0.03f)
            near(0.0508f, patches[0].width, 0.04f)
            near((PI * 0.0508 * 0.0254).toFloat(), patches[0].area, 0.05f)
        }
    }

    @Test fun separatePatchesAreListedAndCanBeErased() {
        fun two(p: ScreenPoint) = oval(p) || hypot(p.x + 0.055f, p.y - 0.09f) < 0.0127f
        val finder = PatchFinder(draw(straight, patch = ::two), straight.w, straight.h)
        fun sizes(vararg edits: PatchEdit) =
            finder.patches(finder.find(straight.corners(), edits.toList(), 0f), straight.scale()).map { it.length }
        assertEquals(2, sizes().size)
        near(0.0254f, sizes()[1], 0.06f)
        val small = straight.photo(ScreenPoint(-0.055f, 0.09f))
        near(0.1016f, sizes(PatchEdit(false, listOf(small))).single(), 0.03f)
        // A finger stroke joins them.
        val joined = sizes(PatchEdit(true, listOf(small, straight.photo(ScreenPoint(0f, 0.03f)))))
        assertEquals(1, joined.size)
        // Erasing what is not there changes nothing.
        assertEquals(2, sizes(PatchEdit(false, listOf(ScreenPoint(5f, 5f)))).size)
    }

    @Test fun cleanMetalHasNoneAndDarkCorrosionNeedsATap() {
        val clean = PatchFinder(draw(straight) { false }, straight.w, straight.h)
        assertFalse(clean.find(straight.corners(), emptyList(), 0f).any { it })
        for (colour in listOf(0x3A3B3E, 0xE4E6E8)) {
            val finder = PatchFinder(draw(straight, colour, ::oval), straight.w, straight.h)
            assertFalse(finder.find(straight.corners(), emptyList(), 0f).any { it })
            val tap = PatchEdit(true, listOf(straight.photo(ScreenPoint(0f, 0.03f))))
            val patch = finder.patches(finder.find(straight.corners(), listOf(tap), 0f), straight.scale()).single()
            near(0.1016f, patch.length, 0.05f)
            near(0.0508f, patch.width, 0.06f)
        }
    }

    @Test fun theSliderLoosensTheOutline() {
        // Rust that fades out at its edge.
        val finder = PatchFinder(draw(straight, patch = ::oval), straight.w, straight.h)
        val sizes = listOf(-1f, 0f, 1f).map { spread -> finder.find(straight.corners(), emptyList(), spread).count { it } }
        assertEquals(sizes.sorted(), sizes)
    }

    @Test fun smallAreasHaveTheirOwnUnits() {
        assertEquals("6.28 in²", LengthUnit.IN.formatSmallArea(0.0040537f))
        assertEquals("40.5 cm²", LengthUnit.CM.formatSmallArea(0.0040537f))
        assertEquals("288.00 in² (2.00 ft²)", LengthUnit.IN.formatSmallArea(0.18580608f))
    }

    private fun shot(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        save(bitmap, name)
    }

    private fun save(bitmap: Bitmap, name: String) {
        val folder = File("build/screens").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertNothingClipped(view: View) {
        if (view.visibility != View.VISIBLE) return
        if (view is TextView && view.layout != null) assertTrue("clipped: ${view.text}", view.layout.height <= view.height)
        if (view is ViewGroup) for (i in 0 until view.childCount) assertNothingClipped(view.getChildAt(i))
    }

    @Test fun screenGoesFromPhotoToSavedMeasurement() {
        val camera = Camera(1200, 1600, 0f)
        fun two(p: ScreenPoint) = oval(p) || hypot(p.x + 0.055f, p.y - 0.09f) < 0.0127f
        val photo = Bitmap.createBitmap(draw(camera, patch = ::two), camera.w, camera.h, Bitmap.Config.ARGB_8888)
        val screen = Robolectric.buildActivity(CorrosionActivity::class.java).setup().get()
        val root = screen.window.decorView
        fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNothingClipped(root)
        shot(root, "corrosion-start")
        screen.use(photo)
        idle()
        assertNothingClipped(root)
        shot(root, "corrosion-scale")
        val corners = camera.corners().map { ScreenPoint(it.x * 600 / 1600, it.y * 600 / 1600) }
        screen.setScale(corners, SizeReference.CARD.long)
        idle()
        assertEquals(CorrosionActivity.Step.OUTLINE, screen.step)
        assertEquals(2, screen.patches.size)
        screen.findViewById<View>(R.id.units).run { while ((this as TextView).text != "in") performClick() }
        idle()
        assertNothingClipped(root)
        shot(root, "corrosion-outline")
        val (measurement, picture) = screen.measurement("Plate, north side", 1_700_000_000_000)!!
        assertTrue(measurement.title, Regex("Corrosion {2}[34]\\.\\d × [12]\\.\\d in").matches(measurement.title))
        assertTrue(measurement.details, measurement.details.startsWith("2 patches, "))
        assertTrue(measurement.details, measurement.details.contains("2.  1.0 × 1.0 in,  0.7"))
        val page = Bitmap.createBitmap(MeasurementReport.WIDTH * 2, MeasurementReport.HEIGHT * 2, Bitmap.Config.ARGB_8888)
        MeasurementReport(screen, measurement, picture).draw(Canvas(page).apply { scale(2f, 2f) })
        save(page, "corrosion-report")
        // Taking both out leaves nothing to save.
        screen.choose(false)
        for (at in listOf(ScreenPoint(0f, 0.03f), ScreenPoint(-0.055f, 0.09f))) {
            screen.edit(listOf(camera.photo(at).let { ScreenPoint(it.x * 600 / 1600, it.y * 600 / 1600) }))
        }
        assertEquals(0, screen.patches.size)
        assertFalse(screen.findViewById<View>(R.id.save).isEnabled)
        screen.onBackPressedDispatcher.onBackPressed()
        assertEquals(CorrosionActivity.Step.SCALE, screen.step)
    }

    private companion object {
        val WHOLE = ScreenPoint(450f, 600f)
    }
}

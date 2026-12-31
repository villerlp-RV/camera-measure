package app.camerameasure

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class GaugeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val time = 1_700_000_000_000
    private fun inch(text: String) = GaugeUnit.INCH.parse(text)!!
    private fun pit(n: Int, depth: String, position: String = "", photo: Boolean = false) =
        GaugePit("p$n", time + n * 60_000L, inch(depth), position, "", photo)

    private val tank = Inspection(
        "i1", time, "Tank 4, shell course 1", "North side, after blasting", "PG-12", inch("0.375"), inch("0.250"),
        listOf(pit(1, "0.045", "12 in from the weld"), pit(2, "0.130", "3 o'clock, near the drain"), pit(3, "0.062")),
    )

    private fun shot(view: View, name: String) = createBitmap(view.width, view.height).let {
        view.draw(Canvas(it))
        save(it, name)
    }

    private fun save(bitmap: Bitmap, name: String) {
        val folder = File("build/screens").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertNothingClipped(view: View) {
        if (view.visibility != View.VISIBLE) return
        if (view is TextView && view.layout != null && view.ellipsize == null) {
            assertTrue("clipped: ${view.text}", view.layout.height <= view.height)
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) assertNothingClipped(view.getChildAt(i))
    }

    private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idle()
    private fun ComponentActivity.text(id: Int) = findViewById<TextView>(id).text.toString()
    private fun ComponentActivity.type(id: Int, text: String) {
        findViewById<TextView>(id).text = text
    }

    private fun pitScreen(pitId: String?): GaugePitActivity {
        val intent = Intent(app, GaugePitActivity::class.java)
            .putExtra(InspectionActivity.EXTRA_INSPECTION, "i1").putExtra(GaugePitActivity.EXTRA_PIT, pitId)
        return Robolectric.buildActivity(GaugePitActivity::class.java, intent).setup().get()
    }

    @Test fun readingsAreKeptExactly() {
        assertEquals("0.045 in", GaugeUnit.INCH.format(inch("0.045")))
        assertEquals("0.045 in", GaugeUnit.INCH.format(inch(".045")))
        assertEquals("0.0625 in", GaugeUnit.INCH.format(inch("0.0625")))
        assertEquals("1.14 mm", GaugeUnit.MM.format(GaugeUnit.MM.parse("1,14")!!))
        assertEquals("1.143 mm", GaugeUnit.MM.format(inch("0.045")))
        for (text in listOf("", "-1", "0", "abc", "1.2.3", "1e9", "0.00000001")) assertNull(text, GaugeUnit.INCH.parse(text))
        for (thou in 1..2000) {
            val text = "%d.%03d".format(java.util.Locale.US, thou / 1000, thou % 1000)
            assertEquals(text, GaugeUnit.INCH.value(inch(text)))
        }
    }

    @Test fun figuresAreWorkedOut() {
        assertEquals("p2", tank.deepest?.id)
        assertEquals(inch("0.079"), tank.average)
        assertEquals(inch("0.245"), tank.remaining(tank.pits[1]))
        assertEquals(34.67f, tank.loss(tank.pits[1])!!, 0.01f)
        assertEquals(listOf(false, true, false), tank.pits.map(tank::isBelowMinimum))
        // Exactly the minimum is allowed.
        assertFalse(tank.isBelowMinimum(pit(4, "0.125")))
        assertEquals(2, tank.number(tank.pits[1]))
        val bare = tank.copy(wall = null)
        assertNull(bare.remaining(bare.pits[0]))
        assertFalse(bare.isBelowMinimum(bare.pits[1]))
        assertNull(tank.copy(pits = emptyList()).deepest)
    }

    @Test fun missedDecimalPointsAreCaught() {
        assertEquals(GaugeCheck.Result.NOT_A_NUMBER, GaugeCheck.depth(null, null))
        assertEquals(GaugeCheck.Result.TOO_DEEP, GaugeCheck.depth(inch("45"), null))
        assertEquals(GaugeCheck.Result.THROUGH_THE_WALL, GaugeCheck.depth(inch("0.45"), tank.wall))
        assertEquals(GaugeCheck.Result.OK, GaugeCheck.depth(tank.wall, tank.wall))
    }

    @Test fun inspectionsSurvive() {
        val store = GaugeStore(app)
        store.save(tank)
        store.save(Inspection("i2", time + 1, "Pipe"))
        assertEquals(tank, store.find("i1"))
        assertEquals(listOf("i2", "i1"), store.all().map { it.id })
        store.photo("i1", "p1").writeText("x")
        store.delete(tank)
        assertFalse(store.photo("i1", "p1").exists())
        assertEquals(listOf("i2"), store.all().map { it.id })
    }

    @Test fun startScreenOpensTheLogAndListsInspections() {
        GaugeStore(app).save(tank)
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        home.findViewById<View>(R.id.gauge).performClick()
        val log = Robolectric.buildActivity(GaugeLogActivity::class.java, shadowOf(home).nextStartedActivity).setup().get()
        val rows = log.findViewById<ViewGroup>(R.id.inspections)
        assertTrue(rows.getChildAt(0).findViewById<TextView>(R.id.details).text.startsWith("3 pits, deepest 0.130 in"))
        assertNothingClipped(log.window.decorView)
        shot(log.window.decorView, "gauge-log")
        log.findViewById<View>(R.id.add).performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        fun type(id: Int, text: String) {
            dialog.findViewById<TextView>(id).text = text
        }
        fun press() = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick().also { idle() }
        type(R.id.name, "Pipe 7")
        type(R.id.wall, "0.28")
        type(R.id.minimum, "0.3")
        press()
        assertEquals(app.getString(R.string.minimum_over_wall), ShadowToast.getTextOfLatestToast())
        assertTrue(dialog.isShowing)
        type(R.id.minimum, "0.2")
        dialog.findViewById<View>(R.id.unit).performClick()
        assertEquals("7.112", dialog.findViewById<TextView>(R.id.wall).text.toString())
        dialog.findViewById<View>(R.id.unit).performClick()
        shot(dialog.window!!.decorView, "gauge-form")
        press()
        assertFalse(dialog.isShowing)
        val made = GaugeStore(app).all().first { it.name == "Pipe 7" }
        assertEquals(inch("0.28"), made.wall)
        assertEquals(made.id, shadowOf(log).nextStartedActivity.getStringExtra(InspectionActivity.EXTRA_INSPECTION))
    }

    @Test fun inspectionShowsTheDeepestPit() {
        GaugeStore(app).save(tank)
        val intent = Intent(app, InspectionActivity::class.java).putExtra(InspectionActivity.EXTRA_INSPECTION, "i1")
        val screen = Robolectric.buildActivity(InspectionActivity::class.java, intent).setup().get()
        assertEquals("0.130 in", screen.text(R.id.deepest))
        assertEquals(View.VISIBLE, screen.findViewById<View>(R.id.warning).visibility)
        assertEquals(3, screen.findViewById<ViewGroup>(R.id.pits).childCount)
        assertNothingClipped(screen.window.decorView)
        val content = (screen.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0)
        repeat(60) { shot(content, "gauge-inspection") }
        screen.findViewById<View>(R.id.units).performClick()
        idle()
        assertEquals("3.302 mm", screen.text(R.id.deepest))
        // A change made in the other unit's screen must not round what was typed.
        screen.findViewById<View>(R.id.edit).performClick()
        ShadowAlertDialog.getLatestAlertDialog().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(tank, GaugeStore(app).find("i1"))
    }

    @Test fun pitIsAddedChangedAndDeleted() {
        val store = GaugeStore(app)
        store.save(tank)
        val screen = pitScreen(null)
        fun press(id: Int) = screen.findViewById<View>(id).performClick().also { idle() }
        press(R.id.save)
        assertEquals(app.getString(R.string.type_depth), ShadowToast.getTextOfLatestToast())
        screen.type(R.id.depth, "0.45")
        press(R.id.save)
        assertEquals(app.getString(R.string.depth_through_wall), ShadowToast.getTextOfLatestToast())
        assertEquals(3, store.find("i1")?.pits?.size)
        screen.type(R.id.depth, "0.145")
        screen.type(R.id.position, "Bottom edge")
        assertEquals("Wall left 0.230 in", screen.text(R.id.left))
        val photo = File(app.cacheDir, "taken.jpg")
        createBitmap(3000, 4000).apply { eraseColor(Color.GRAY) }
            .let { b -> photo.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
        screen.useTaken(photo)
        idle()
        press(R.id.unit)
        assertEquals("3.683", screen.text(R.id.depth))
        assertEquals("Wall left 5.842 mm", screen.text(R.id.left))
        press(R.id.unit)
        assertEquals("0.145", screen.text(R.id.depth))
        assertNothingClipped(screen.window.decorView)
        repeat(60) { shot(screen.window.decorView, "gauge-pit") }
        press(R.id.save)
        assertTrue(screen.isFinishing)
        val added = store.find("i1")!!.pits.last()
        assertEquals(inch("0.145"), added.depth)
        assertEquals(1200, store.picture("i1", added.id, 1200)?.width)

        GaugeUnit.set(app, GaugeUnit.MM)
        val again = pitScreen(added.id)
        assertEquals("3.683", again.text(R.id.depth))
        again.type(R.id.note, "Rechecked")
        again.findViewById<View>(R.id.save).performClick()
        assertEquals(added.copy(note = "Rechecked"), store.find("i1")!!.pits.last())

        pitScreen(added.id).findViewById<View>(R.id.delete).performClick()
        ShadowAlertDialog.getLatestAlertDialog().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(tank, store.find("i1"))
        assertFalse(store.photo("i1", added.id).exists())
    }

    @Test fun reportHoldsEveryPit() {
        val store = GaugeStore(app)
        val many = tank.copy(
            pits = (1..45).map { pit(it, "0.%03d".format(java.util.Locale.US, 20 + it * 3), "Grid $it", photo = it <= 5) },
        )
        store.save(many)
        val scene = createBitmap(1200, 1600).apply { eraseColor(Color.GRAY) }
        for (i in 1..5) store.photo("i1", "p$i").outputStream().use { scene.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        // 16 + 22 + 7 rows, then 4 + 1 photos.
        assertEquals(5, GaugeReport(app, many, GaugeUnit.INCH).pages().size)
        assertEquals(1, GaugeReport(app, tank, GaugeUnit.INCH).pages().size)
        for ((inspection, name) in listOf(tank to "one", many to "many")) {
            GaugeReport(app, inspection, GaugeUnit.INCH).pages().forEachIndexed { i, draw ->
                val page = createBitmap(GaugeReport.WIDTH * 2, GaugeReport.HEIGHT * 2)
                draw(Canvas(page).apply { scale(2f, 2f) })
                save(page, "report-$name-${i + 1}")
            }
        }
    }
}

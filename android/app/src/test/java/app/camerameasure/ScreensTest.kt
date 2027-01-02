package app.camerameasure

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val room = Room(
        "id1", "Kitchen", 1_700_000_000_000,
        listOf(0f to 0f, 4f to 0f, 4f to 1.5f, 2.4f to 1.5f, 2.4f to 3f, 0f to 3f).map { Corner(it.first, it.second) },
        2.5f,
        listOf(Opening(OpeningKind.DOOR, 5, 0.4f, 0.9f, 0f, 2f), Opening(OpeningKind.WINDOW, 0, 1f, 1.5f, 0.9f, 1.2f)),
    )

    private fun shot(view: View, name: String) {
        val bitmap = createBitmap(view.width, view.height)
        view.draw(Canvas(bitmap))
        save(bitmap, name)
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

    @Test fun savedRoomSurvives() {
        val store = RoomStore(app)
        store.save(room)
        assertEquals(room, store.find("id1"))
        assertEquals(listOf(room), store.all())
        File(app.filesDir, "rooms/broken.json").writeText("{")
        assertEquals(1, store.all().size)
        store.delete("id1")
        assertNull(store.find("id1"))
    }

    @Test fun homeListsRooms() {
        RoomStore(app).save(room)
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val rooms = home.findViewById<ViewGroup>(R.id.rooms)
        assertEquals(1, rooms.childCount)
        assertEquals("Version 1.24", home.findViewById<TextView>(R.id.version).text.toString())
        assertNothingClipped(home.window.decorView)
        shot(home.window.decorView, "home")
        rooms.getChildAt(0).performClick()
        assertEquals(PlanActivity::class.java.name, shadowOf(home).nextStartedActivity.component?.className)
    }

    @Test fun planShowsBothViewsAndFigures() {
        RoomStore(app).save(room)
        val intent = Intent(app, PlanActivity::class.java).putExtra(PlanActivity.EXTRA_ROOM, "id1")
        val plan = Robolectric.buildActivity(PlanActivity::class.java, intent).setup().get()
        assertEquals(6, plan.findViewById<ViewGroup>(R.id.figures).childCount)
        assertNothingClipped(plan.window.decorView)
        shot(plan.window.decorView, "plan")
        plan.findViewById<View>(R.id.solid).performClick()
        shot(plan.window.decorView, "plan3d")
    }

    @Test fun roomKeepsItsDescription() {
        RoomStore(app).save(room)
        val intent = Intent(app, PlanActivity::class.java).putExtra(PlanActivity.EXTRA_ROOM, "id1")
        val plan = Robolectric.buildActivity(PlanActivity::class.java, intent).setup().get()
        assertEquals(View.GONE, plan.findViewById<View>(R.id.description).visibility)
        plan.change("Shop", "North wall, before the new door")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("North wall, before the new door", RoomStore(app).find("id1")?.description)
        assertEquals(View.VISIBLE, plan.findViewById<View>(R.id.description).visibility)
        assertTrue(plan.findViewById<TextView>(R.id.time).text.contains("2023"))
        assertNothingClipped(plan.window.decorView)
        shot(plan.window.decorView, "plan-described")
        PlanExport(app).picture(RoomStore(app).find("id1")!!, LengthUnit.IN)
            .copyTo(File("build/screens/sheet-described.png"), overwrite = true)
        // A room saved by an older version has no description, and no list of guessed walls.
        val old = org.json.JSONObject(room.toJson()).apply {
            remove("description")
            remove("guessed")
        }.toString()
        assertEquals(room, Room.fromJson(old))
    }

    @Test fun guessedWallsStayMarked() {
        RoomStore(app).save(room.copy(guessed = setOf(2)))
        val intent = Intent(app, PlanActivity::class.java).putExtra(PlanActivity.EXTRA_ROOM, "id1")
        val plan = Robolectric.buildActivity(PlanActivity::class.java, intent).setup().get()
        // Changing the words must not take the warning away.
        plan.change("Shop", "")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(setOf(2), RoomStore(app).find("id1")?.guessed)
        assertEquals(View.VISIBLE, plan.findViewById<View>(R.id.guessed).visibility)
        assertNothingClipped(plan.window.decorView)
        shot(plan.window.decorView, "plan-guessed")
        plan.findViewById<View>(R.id.solid).performClick()
        shot(plan.window.decorView, "plan-guessed3d")
        PlanExport(app).picture(RoomStore(app).find("id1")!!, LengthUnit.IN)
            .copyTo(File("build/screens/sheet-guessed.png"), overwrite = true)
        RoomStore(app).save(room)
        val sure = Robolectric.buildActivity(PlanActivity::class.java, intent).setup().get()
        assertEquals(View.GONE, sure.findViewById<View>(R.id.guessed).visibility)
    }

    @Test fun measurementIsKeptWithItsDescriptionAndTime() {
        val store = MeasurementStore(app)
        val scene = createBitmap(780, 1688).apply { eraseColor(android.graphics.Color.GRAY) }
        val time = 1_700_000_000_000
        store.save(Measurement("m1", time, "Tank 4, north flange", "Length  11.5 in", "", "small"), scene)
        store.save(Measurement("m2", time + 1, "", "Height  80.1 in", "", "small"), scene)
        assertEquals(listOf("m2", "m1"), store.all().map { it.id })
        assertEquals(192, store.thumbnail("m1")?.width)
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val rows = home.findViewById<ViewGroup>(R.id.measurements)
        assertEquals("Height  80.1 in", rows.getChildAt(0).findViewById<TextView>(R.id.name).text.toString())
        assertEquals("Tank 4, north flange", rows.getChildAt(1).findViewById<TextView>(R.id.name).text.toString())
        val details = rows.getChildAt(1).findViewById<TextView>(R.id.details).text.toString()
        assertTrue(details, details.contains("11.5 in") && details.contains("2023") && details.contains(":"))
        assertNothingClipped(home.window.decorView)
        val list = home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        shot(list.getChildAt(0), "home-list")
        rows.getChildAt(1).performClick()
        val opened = shadowOf(home).nextStartedActivity
        val screen = Robolectric.buildActivity(MeasurementActivity::class.java, opened).setup().get()
        assertEquals("Tank 4, north flange", screen.findViewById<TextView>(R.id.description).text.toString())
        screen.findViewById<View>(R.id.edit).performClick()
        val dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        dialog.findViewById<TextView>(R.id.description).text = " Tank 5 "
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("Tank 5", store.find("m1")?.description)
        assertNothingClipped(screen.window.decorView)
        shot(screen.window.decorView, "measurement")
        screen.findViewById<View>(R.id.share).performClick()
        assertTrue(File(app.cacheDir, "shared/measurement.jpg").length() > 5_000)
        store.delete("m1")
        assertEquals(listOf("m2"), store.all().map { it.id })
        assertNull(store.picture("m1"))
    }

    @Test fun reportHoldsTheFiguresAndPicture() {
        val figures = "Width 67.9 in\nDepth 33.6 in\nHeight 32.8 in\nVolume 43.30 ft³\nTop 15.8 ft²\nFront 15.5 ft²"
        val cabinet = Measurement("m1", 1_700_000_000_000, "Cabinet, before it is moved", "Object", figures, "Camera Measure 1.24", BoxSize(1.725f, 0.853f, 0.833f), LengthUnit.IN)
        val scene = createBitmap(900, 2000).apply { eraseColor(android.graphics.Color.GRAY) }
        val long = cabinet.copy(title = "Length  26.3 in", description = "word ".repeat(60), box = null, details = figures + "\n" + figures)
        for ((measurement, name) in listOf(cabinet to "measurement-report", long to "measurement-report-long")) {
            val page = createBitmap(MeasurementReport.WIDTH * 2, MeasurementReport.HEIGHT * 2)
            MeasurementReport(app, measurement, scene).draw(Canvas(page).apply { scale(2f, 2f) })
            save(page, name)
            assertEquals(android.graphics.Color.WHITE, page.getPixel(4, 4))
        }
        assertEquals(cabinet, Measurement.fromJson(cabinet.toJson()))
        assertEquals(long, Measurement.fromJson(long.toJson()))
        MeasurementStore(app).save(cabinet, scene)
        val intent = Intent(app, MeasurementActivity::class.java).putExtra(MeasurementActivity.EXTRA_MEASUREMENT, "m1")
        val screen = Robolectric.buildActivity(MeasurementActivity::class.java, intent).setup().get()
        assertEquals(View.VISIBLE, screen.findViewById<View>(R.id.solid).visibility)
        assertNothingClipped(screen.window.decorView)
        shot(screen.window.decorView, "measurement-3d")
    }

    @Test fun boxIsDrawnFromEverySide() {
        val sheet = createBitmap(1600, 1200).apply { eraseColor(0xFF0F0F18.toInt()) }
        val drawing = BoxDrawing(PlanColors.SCREEN, 2f)
        val sizes = listOf(BoxSize(1.725f, 0.853f, 0.833f), BoxSize(0.1f, 0.1f, 1f), BoxSize(2f, 0.05f, 0.3f))
        sizes.forEachIndexed { row, size ->
            for (column in 0..3) {
                val area = android.graphics.RectF(column * 400f, row * 400f, column * 400f + 400f, row * 400f + 400f)
                drawing.draw(Canvas(sheet), size, LengthUnit.IN, area, 0.5f + column * 1.57f, 0.5f)
            }
        }
        save(sheet, "box-sides")
    }

    @Test fun leavingTheDescriptionEmptyOrCancellingWorks() {
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        var saved: String? = null
        var cancelled = false
        screen.askForDescription(R.string.describe, "", { cancelled = true }) { saved = it }
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
            .getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("", saved)
        screen.askForDescription(R.string.describe, "", { cancelled = true }) { saved = it }
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().cancel()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(cancelled)
    }

    @Test fun missingRoomClosesThePlan() {
        val plan = Robolectric.buildActivity(PlanActivity::class.java).create().get()
        assertTrue(plan.isFinishing)
    }

    @Test fun sharedPictureIsMade() {
        val file = PlanExport(app).picture(room, LengthUnit.M)
        assertTrue(file.length() > 10_000)
        file.copyTo(File("build/screens/sheet.png").apply { parentFile?.mkdirs() }, overwrite = true)
    }

    @Test fun tapeLabelSitsAboveTheLine() {
        val tape = Robolectric.buildActivity(TapeActivity::class.java).create().start().visible().get()
        tape.state = TapeState(placed = 1, aiming = true, metres = 0.842f, problem = Problem.NONE)
        tape.showState()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val line = ScreenLine(ScreenPoint(140f, 980f), ScreenPoint(390f, 844f))
        tape.showLabels(listOf(LineLabel(line, 0.842f, true)))
        val label = tape.findViewById<ViewGroup>(R.id.labels).getChildAt(0) as TextView
        assertEquals("84.2 cm", label.text.toString())
        assertEquals(View.VISIBLE, label.visibility)
        assertTrue(label.translationY + label.measuredHeight / 2f < 912f)
        assertNothingClipped(tape.window.decorView)
        label.layout(0, 0, label.measuredWidth, label.measuredHeight)
        shot(tape.window.decorView, "tape")
        for (state in listOf(
            TapeState(2, false, 0.668f, Problem.NONE, changedTo = 0.711f) to tape.getString(R.string.hint_doubtful, "71.1 cm"),
            TapeState(1, false, null, Problem.NONE, unsteady = true) to tape.getString(R.string.hint_unsteady),
        )) {
            tape.state = state.first
            tape.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(tape.window.decorView)
            if (state.first.done) shot(tape.window.decorView, "tape-doubtful")
            assertEquals(state.second, tape.findViewById<TextView>(R.id.hint).text.toString())
            assertEquals(if (state.first.done) state.second else "", tape.caption(0).details)
        }
        tape.showLabels(emptyList())
        assertEquals(View.INVISIBLE, label.visibility)
    }

    @Test fun objectScreenFitsAtEveryStep() {
        val screen = Robolectric.buildActivity(BoxActivity::class.java).create().start().visible().get()
        for (step in BoxCapture.Step.entries) {
            val size = BoxSize(0.66f, 0.43f, 0.41f).takeIf { step == BoxCapture.Step.DONE }
            screen.state = BoxState(step, true, 0.66f, size, Problem.NONE)
            screen.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(screen.window.decorView)
            shot(screen.window.decorView, "box-${step.name.lowercase()}")
        }
        val details = screen.findViewById<TextView>(R.id.details).text.toString()
        screen.state = BoxState(BoxCapture.Step.WIDTH, problem = Problem.NONE, inLine = true)
        screen.showState()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNothingClipped(screen.window.decorView)
        assertEquals(screen.getString(R.string.box_in_line), screen.findViewById<TextView>(R.id.hint).text.toString())
        assertEquals(false, screen.findViewById<View>(R.id.primary).isEnabled)
        screen.state = BoxState(BoxCapture.Step.DONE, true, 0.66f, BoxSize(0.66f, 0.43f, 0.41f), Problem.NONE)
        screen.showState()
        assertEquals("Width 66.0 cm\nDepth 43.0 cm\nHeight 41.0 cm\nVolume 116.4 L\nTop 0.28 m² (3.1 ft²)\nFront 0.27 m² (2.9 ft²)", details)
        assertEquals("Object", screen.caption(0).title)
        assertEquals(details, screen.caption(0).details)
    }

    @Test fun pitScreenFitsAtEveryStep() {
        val screen = Robolectric.buildActivity(PitActivity::class.java).create().start().visible().get()
        repeat(3) { screen.findViewById<View>(R.id.units).performClick() } // Inches have the longest text.
        val extra = screen.findViewById<View>(R.id.extra)
        for (step in PitCapture.Step.entries) for (aiming in listOf(true, false)) {
            val size = PitSize(4.2f, 2.1f, 1.83f).takeIf { step == PitCapture.Step.DONE }
            screen.state = PitState(step, aiming, 1.83f, size, Problem.NONE)
            screen.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(screen.window.decorView)
            assertEquals(step != PitCapture.Step.CORNER && step != PitCapture.Step.DONE, extra.visibility == View.VISIBLE)
            val dial = screen.findViewById<View>(R.id.dial)
            assertEquals(step == PitCapture.Step.BOTTOM || step == PitCapture.Step.DONE, dial.visibility == View.VISIBLE)
            if (dial.visibility == View.VISIBLE) {
                assertTrue(dial.y >= screen.findViewById<View>(R.id.top).bottom)
                assertTrue(dial.y + dial.height <= screen.findViewById<View>(R.id.panel).top)
                assertEquals("Depth dial: 72.0 in", dial.contentDescription)
                val overlay = createBitmap(screen.window.decorView.width, screen.window.decorView.height)
                screen.drawOverlay(Canvas(overlay))
                assertTrue(overlay.getPixel((dial.x + dial.width / 2).toInt(), (dial.y + dial.height / 2).toInt()) != 0)
                if (aiming) save(overlay, "dial-${step.name.lowercase()}")
            }
            if (aiming) shot(screen.window.decorView, "pit-${step.name.lowercase()}")
        }
        val details = screen.findViewById<TextView>(R.id.details)
        assertEquals("Length 165.4 in\nWidth 82.7 in\nDepth 72.0 in\nVolume 570.0 ft³ (21.11 yd³)", details.text.toString())
        screen.state = PitState(PitCapture.Step.DONE, false, 1.83f, PitSize(null, null, 1.83f), Problem.NONE)
        screen.showState()
        assertEquals(View.GONE, details.visibility)
    }

    @Test fun modesSwitchOnlyBeforeAnythingIsPlaced() {
        val tape = Robolectric.buildActivity(TapeActivity::class.java).create().start().visible().get()
        val modes = tape.findViewById<View>(R.id.modes)
        assertEquals(View.VISIBLE, modes.visibility)
        assertEquals("Length", (modes as TextView).text.toString())
        tape.findViewById<View>(R.id.hint).performLongClick()
        tape.showDiagnostics(Diagnostics("PAUSED INSUFFICIENT_FEATURES", 12, "plane", 1.234f, 0.103f, 1f, 4.5f, 0.12f, true, true))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNothingClipped(tape.window.decorView)
        shot(tape.window.decorView, "tape-start")
        tape.findViewById<View>(R.id.hint).performLongClick()
        assertEquals(View.GONE, tape.findViewById<View>(R.id.diagnostics).visibility)

        for (placed in 1..2) {
            tape.state = TapeState(placed, true, 0.5f, Problem.NONE)
            tape.showState()
            assertEquals(View.GONE, modes.visibility)
            assertEquals(View.VISIBLE, tape.findViewById<View>(R.id.secondary).visibility)
        }
        fun choose(name: String) {
            modes.performClick()
            val list = org.robolectric.shadows.ShadowPopupMenu.getLatestPopupMenu()
            val items = List(list.menu.size()) { list.menu.getItem(it) }
            assertEquals(listOf("Length", "Height", "Object", "Pit", "Depth", "Room"), items.map { it.title.toString() })
            assertEquals("Length", items.single { it.isChecked }.title.toString())
            shadowOf(list).onMenuItemClickListener.onMenuItemClick(items.first { it.title == name })
        }
        choose("Pit") // Two points are placed, so nothing may be lost.
        assertNull(shadowOf(tape).nextStartedActivity)
        tape.state = TapeState(problem = Problem.NONE)
        tape.showState()
        choose("Length")
        assertNull(shadowOf(tape).nextStartedActivity)
        choose("Pit")
        assertEquals(PitActivity::class.java.name, shadowOf(tape).nextStartedActivity.component?.className)
        assertTrue(tape.isFinishing)
    }

    @Test fun heightScreenFitsAtEveryStep() {
        val screen = Robolectric.buildActivity(HeightActivity::class.java).create().start().visible().get()
        assertEquals("Height", screen.findViewById<TextView>(R.id.modes).text.toString())
        for (step in HeightCapture.Step.entries) {
            screen.state = HeightState(step, true, 2.032f.takeIf { step != HeightCapture.Step.BASE }, Problem.NONE)
            screen.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(screen.window.decorView)
            val start = step == HeightCapture.Step.BASE
            assertEquals(start, screen.findViewById<View>(R.id.modes).visibility == View.VISIBLE)
            assertEquals(!start, screen.findViewById<View>(R.id.secondary).visibility == View.VISIBLE)
            shot(screen.window.decorView, "height-${step.name.lowercase()}")
        }
        assertEquals("", screen.caption(0).details)
        screen.state = HeightState(HeightCapture.Step.DONE, false, 0.9f, Problem.NONE, doubtful = true)
        screen.showState()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNothingClipped(screen.window.decorView)
        assertEquals(app.getString(R.string.height_doubtful), screen.caption(0).details)
        shot(screen.window.decorView, "height-doubtful")
        assertEquals(R.string.hint_unsteady, HeightState(problem = Problem.NONE, unsteady = true).hint)
    }

    @Test fun reasonsForNoReadingFit() {
        val screen = Robolectric.buildActivity(PitActivity::class.java).create().start().visible().get()
        val states = mapOf(
            R.string.pit_too_shallow to PitState(PitCapture.Step.BOTTOM, problem = Problem.NONE, tooShallow = true),
            R.string.hint_too_close to PitState(PitCapture.Step.BOTTOM, problem = Problem.TOO_CLOSE),
            R.string.hint_tilted to PitState(PitCapture.Step.BOTTOM, problem = Problem.TILTED),
            R.string.hint_needs_step to PitState(PitCapture.Step.BOTTOM, problem = Problem.NEEDS_STEP),
        )
        for ((text, state) in states) {
            screen.state = state
            screen.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(screen.getString(text), screen.findViewById<TextView>(R.id.hint).text.toString())
            assertNothingClipped(screen.window.decorView)
            assertEquals(false, screen.findViewById<View>(R.id.primary).isEnabled)
        }
        shot(screen.window.decorView, "too-close")
    }

    @Test fun savedPictureHoldsTheViewTheLabelAndTheFigures() {
        val screen = Robolectric.buildActivity(DepthActivity::class.java).create().start().visible().get()
        screen.state = DepthState(DepthCapture.Step.DONE, false, -0.086f, Problem.NONE)
        screen.showState()
        val line = ScreenLine(ScreenPoint(140f, 980f), ScreenPoint(590f, 844f))
        screen.showLabels(listOf(LineLabel(line, 0.086f, true)))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = screen.window.decorView
        val camera = createBitmap(root.width, root.height).apply { eraseColor(android.graphics.Color.GRAY) }
        val labels = createBitmap(root.width, root.height)
        screen.findViewById<View>(R.id.labels).draw(Canvas(labels))
        val caption = screen.caption(1_700_000_000_000).copy(description = "Tank 4, north flange")
        assertEquals("Depth  8.6 cm", caption.title)
        assertEquals(screen.getString(R.string.depth_done_in), caption.details)
        assertTrue(caption.small, caption.small.endsWith("Camera Measure 1.24"))
        val picture = Snapshot(app).compose(camera, labels, caption)
        assertEquals(root.width, picture.width)
        assertTrue(picture.height > root.height)
        assertEquals(android.graphics.Color.GRAY, picture.getPixel(5, 5))
        save(picture, "capture")
        assertTrue(Snapshot(app).saveToShare(picture).length() > 5_000)
    }

    @Test fun pictureGoesToTheGallery() {
        val uri = Snapshot(app).saveToGallery(createBitmap(20, 20), 5L)
        val insert = shadowOf(app.contentResolver).insertStatements.single().contentValues
        assertEquals("Pictures/Camera Measure", insert.getAsString("relative_path"))
        assertEquals("image/jpeg", insert.getAsString("mime_type"))
        val update = shadowOf(app.contentResolver).updateStatements.single()
        assertEquals(uri, update.uri)
        assertEquals(0, update.contentValues.getAsInteger("is_pending"))
    }

    @Test fun typedLengthsCanChangeUnit() {
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val box = LengthBox(home, LengthUnit.IN, R.string.calibrate_real)
        val text = box.view.findViewById<TextView>(R.id.length)
        assertNull(box.metres)
        text.text = "100"
        box.change(LengthUnit.MM)
        assertEquals("2540", text.text.toString())
        assertEquals("mm", box.view.findViewById<TextView>(R.id.unit).text.toString())
        box.change(LengthUnit.M)
        // Exact, though 2.54 is all that shows.
        assertEquals(2.54f, box.metres!!, 1e-6f)
        box.change(LengthUnit.IN)
        assertEquals("100.0", text.text.toString())
        text.text = "8,5"
        assertEquals(0.2159f, box.metres!!, 1e-6f)
        box.view.findViewById<View>(R.id.unit).performClick()
        val menu = org.robolectric.shadows.ShadowPopupMenu.getLatestPopupMenu().menu
        assertEquals(LengthUnit.entries.map { it.label }, List(menu.size()) { menu.getItem(it).title.toString() })
    }

    @Test fun calibratingCorrectsEveryScreen() {
        val tape = Robolectric.buildActivity(TapeActivity::class.java).create().start().visible().get()
        repeat(3) { tape.findViewById<View>(R.id.units).performClick() } // Inches.
        tape.state = TapeState(2, false, 1f, Problem.NONE)
        tape.showState()
        val reading = tape.findViewById<TextView>(R.id.reading)
        assertEquals("39.4", reading.text.toString())
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNothingClipped(tape.window.decorView)
        shot(tape.window.decorView, "tape-done")
        tape.findViewById<View>(R.id.extra).performClick()
        assertTrue(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().isShowing)

        // A reading that the app itself doubts is refused, before and after typing.
        tape.state = TapeState(2, false, 1f, Problem.NONE, changedTo = 1.05f)
        tape.findViewById<View>(R.id.extra).performClick()
        val refused = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
        assertEquals(tape.getString(R.string.calibrate_doubtful), shadowOf(refused).message.toString())
        tape.finishCalibrating(1f, LengthUnit.IN.toMetres(40.2f))
        assertEquals(1f, Calibration.get(app), 0f)
        tape.state = TapeState(2, false, 1f, Problem.NONE)
        tape.finishCalibrating(1f, LengthUnit.IN.toMetres(60f))
        tape.finishCalibrating(1f, null)
        assertEquals("39.4", reading.text.toString())
        tape.finishCalibrating(1f, LengthUnit.IN.toMetres(40.2f))
        assertEquals("40.2", reading.text.toString())
        assertTrue(tape.caption(0).small.contains("+2.1%"))

        val box = Robolectric.buildActivity(BoxActivity::class.java).create().start().visible().get()
        box.state = BoxState(BoxCapture.Step.DONE, false, null, BoxSize(1f, 1f, 1f), Problem.NONE)
        box.showState()
        assertTrue(box.findViewById<TextView>(R.id.details).text.startsWith("Width 40.2 in\nDepth 40.2 in"))
        assertEquals(1.021f, box.captureBox!!.width, 0.001f)
        // One square metre is 10.76 ft², and the 2% counts twice.
        assertTrue(box.findViewById<TextView>(R.id.details).text.endsWith("Top 11.2 ft²\nFront 11.2 ft²"))
        val home = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertTrue(home.findViewById<TextView>(R.id.version).text.contains("+2.1%"))

        // Calibrating again starts from the AR length, not from the corrected one.
        tape.finishCalibrating(1f, LengthUnit.IN.toMetres(39.4f))
        assertEquals("39.4", reading.text.toString())
    }

    @Test fun depthScreenFitsAtEveryStep() {
        val screen = Robolectric.buildActivity(DepthActivity::class.java).create().start().visible().get()
        assertEquals("Depth", screen.findViewById<TextView>(R.id.modes).text.toString())
        for (step in DepthCapture.Step.entries) for (aiming in listOf(true, false)) {
            val start = step == DepthCapture.Step.SURFACE
            screen.state = DepthState(step, aiming, (-0.086f).takeIf { !start }, Problem.NONE)
            screen.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(screen.window.decorView)
            assertEquals(start, screen.findViewById<View>(R.id.modes).visibility == View.VISIBLE)
            if (!start) assertEquals("8.6", screen.findViewById<TextView>(R.id.reading).text.toString())
            if (aiming) shot(screen.window.decorView, "depth-${step.name.lowercase()}")
        }
    }

    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi") fun startFitsOnANarrowPhone() {
        val screen = Robolectric.buildActivity(TapeActivity::class.java).create().start().visible().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNothingClipped(screen.window.decorView)
        shot(screen.window.decorView, "tape-narrow")
    }

    @Test fun floorAreaIsInSquareFeetAndCorrected() {
        Calibration.set(app, 1.02f)
        val screen = Robolectric.buildActivity(RoomActivity::class.java).create().start().visible().get()
        repeat(3) { screen.findViewById<View>(R.id.units).performClick() } // Inches.
        screen.state = RoomState(RoomCapture.Step.HEIGHT, corners = 4, floorArea = 10f, problem = Problem.NONE)
        screen.showState()
        // 107.64 ft² before the 2% correction, which counts for both length and width.
        assertEquals("Floor area 112.0 ft²", screen.findViewById<TextView>(R.id.area).text.toString())
        screen.state = RoomState(corners = 2, problem = Problem.NONE)
        screen.showState()
        assertEquals(View.GONE, screen.findViewById<View>(R.id.area).visibility)

        // The same goes for a scan: twice for its area, and once for a length beside a line.
        screen.state = RoomState(scanning = true, floorArea = 10f, guessed = true, problem = Problem.NONE)
        screen.showState()
        assertEquals("Floor area 112.0 ft², partly guessed", screen.findViewById<TextView>(R.id.area).text.toString())
        val line = ScreenLine(ScreenPoint(100f, 400f), ScreenPoint(600f, 400f))
        screen.showLabels(listOf(LineLabel(line, 1f, false), LineLabel(line, 1f, false, unsure = true)))
        val labels = screen.findViewById<ViewGroup>(R.id.labels)
        assertEquals(listOf("40.2 in", "40.2 in ?"), List(2) { (labels.getChildAt(it) as TextView).text.toString() })

        // And once for what AR makes a finished length later.
        val tape = Robolectric.buildActivity(TapeActivity::class.java).create().start().visible().get()
        tape.state = TapeState(2, false, 2f, Problem.NONE, changedTo = 1f)
        tape.showState()
        assertEquals(tape.getString(R.string.hint_doubtful, "40.2 in"), tape.findViewById<TextView>(R.id.hint).text.toString())
    }

    @Test fun roomScreenFitsAtEveryStep() {
        val screen = Robolectric.buildActivity(RoomActivity::class.java).create().start().visible().get()
        for (step in RoomCapture.Step.entries) {
            screen.state = RoomState(
                step = step, corners = 4, aiming = true, metres = 2.5f, floorArea = 9.6f, problem = Problem.NONE,
            )
            screen.showState()
            val start = if (step == RoomCapture.Step.CORNERS) "Floor area so far" else "Floor area"
            assertEquals("$start 9.60 m² (103.3 ft²)", screen.findViewById<TextView>(R.id.area).text.toString())
            assertTrue(screen.caption(0).details.contains("103.3 ft²"))
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(screen.window.decorView)
            shot(screen.window.decorView, "room-${step.name.lowercase()}")
        }
        for (rising in listOf(true, false)) {
            screen.state = RoomState(corners = 2, aiming = rising, rising = rising, metres = 2.1f, problem = Problem.NONE)
            screen.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(screen.window.decorView)
            if (rising) {
                assertEquals("Set height", screen.findViewById<TextView>(R.id.primary).text.toString())
                shot(screen.window.decorView, "room-rising")
            }
        }
    }

    @Test fun roomScanFitsAtEveryStage() {
        val screen = Robolectric.buildActivity(RoomActivity::class.java).create().start().visible().get()
        fun words(id: Int) = screen.findViewById<TextView>(id).text.toString()
        fun show(state: RoomState, name: String) {
            screen.state = state
            screen.showState()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNothingClipped(screen.window.decorView)
            shot(screen.window.decorView, name)
        }
        show(RoomState(aiming = true, problem = Problem.NONE), "scan-before")
        assertEquals("Scan the room automatically", words(R.id.extra))
        assertEquals(View.VISIBLE, screen.findViewById<View>(R.id.extra).visibility)
        show(RoomState(aiming = true, scanning = true, problem = Problem.NONE), "scan-start")
        assertEquals("Finish scan", words(R.id.primary))
        assertEquals(false, screen.findViewById<View>(R.id.primary).isEnabled)
        val part = RoomScan.Result(room.corners, room.corners.indices.map { it != 2 }, null)
        show(RoomState(aiming = true, scanning = true, scan = part, floorArea = part.area, problem = Problem.NONE), "scan-part")
        assertTrue(words(R.id.hint).startsWith("Amber walls"))
        assertEquals(View.VISIBLE, screen.findViewById<View>(R.id.plan).visibility)
        val whole = part.copy(seen = part.seen.map { true })
        show(RoomState(aiming = true, scanning = true, scan = whole, floorArea = part.area, problem = Problem.NONE), "scan-walls")
        assertTrue(words(R.id.hint).contains("ceiling"))
        show(RoomState(aiming = true, scanning = true, scan = whole.copy(height = 2.4f), floorArea = part.area, problem = Problem.NONE), "scan-done")
        assertTrue(screen.findViewById<View>(R.id.primary).isEnabled)
        // Once kept, it goes on as a room marked by hand.
        show(RoomState(RoomCapture.Step.OPENINGS, corners = 6, aiming = true, floorArea = part.area, guessed = true, problem = Problem.NONE), "scan-kept")
        assertEquals("Save room", words(R.id.extra))
        assertTrue(words(R.id.area).endsWith("partly guessed"))
        assertEquals(View.GONE, screen.findViewById<View>(R.id.plan).visibility)
    }
}

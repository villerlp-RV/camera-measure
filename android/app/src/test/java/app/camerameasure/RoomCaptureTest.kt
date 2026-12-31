package app.camerameasure

import app.camerameasure.RoomCapture.Placed
import app.camerameasure.RoomCapture.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Measures a simulated 4 x 3 x 2.5 m room, aiming from eye level near its middle. */
class RoomCaptureTest {
    private val eye = Vec3(1.8f, 1.5f, 1.4f)
    private val capture = RoomCapture()

    private fun aimAt(x: Float, y: Float, z: Float): RoomCapture.Aim? {
        val length = eye.distanceTo(Vec3(x, y, z))
        return capture.aim(Ray(eye, Vec3((x - eye.x) / length, (y - eye.y) / length, (z - eye.z) / length)))
    }

    private fun tap(x: Float, y: Float, z: Float) = capture.place(aimAt(x, y, z))

    private fun outline() {
        assertEquals(Placed.YES, tap(0f, 0f, 0f))
        assertEquals(Placed.YES, tap(4f, 0f, 0f))
        assertEquals(Placed.YES, tap(4f, 0f, 3f))
        assertEquals(Placed.YES, tap(0f, 0f, 3f))
    }

    @Test fun floorAreaFollowsTheCorners() {
        assertNull(capture.floorArea)
        tap(0f, 0f, 0f)
        tap(4f, 0f, 0f)
        assertNull(capture.floorArea)
        tap(4f, 0f, 3f)
        assertEquals(6f, capture.floorArea!!, 0.01f)
        tap(0f, 0f, 3f)
        assertEquals(12f, capture.floorArea!!, 0.01f)
        assertEquals("129.2 ft²", LengthUnit.IN.formatArea(capture.floorArea!!))
        capture.close()
        assertEquals(12f, capture.floorArea!!, 0.01f)
        capture.undo()
        capture.undo()
        assertEquals(6f, capture.floorArea!!, 0.01f)
    }

    @Test fun wholeRoom() {
        outline()
        // Aim lands on the first corner exactly, though the user is 10 cm off.
        assertTrue((aimAt(0.08f, 0f, 0.06f) as RoomCapture.Aim.Floor).closes)
        assertEquals(Placed.YES, tap(0.08f, 0f, 0.06f))
        assertEquals(Step.HEIGHT, capture.step)
        assertEquals(Placed.YES, tap(2f, 2.5f, 0f))
        assertEquals(2.5f, capture.height, 0.001f)

        assertEquals(Placed.YES, tap(1f, 2f, 0f))
        assertEquals(Placed.YES, tap(1.9f, 0.4f, 0f))
        capture.choose(OpeningKind.WINDOW)
        assertEquals(Placed.YES, tap(4f, 2f, 2f))
        assertEquals(Placed.YES, tap(4f, 1f, 0.8f))

        val room = capture.toRoom("a", "Room", 1)!!
        assertEquals(12f, room.floorArea, 0.01f)
        assertEquals(14f, room.perimeter, 0.01f)
        assertEquals(30f, room.volume, 0.02f)
        val (door, window) = room.openings
        assertEquals(0, door.wall)
        assertEquals(0f, door.bottom, 0f)
        assertEquals(0.9f, door.width, 0.001f)
        assertEquals(2f, door.height, 0.001f)
        assertEquals(1, window.wall)
        assertEquals(1f, window.bottom, 0.001f)
        assertEquals(1.2f, window.width, 0.001f)
        assertEquals(1f, window.height, 0.001f)
        assertEquals(35f - 1.8f - 1.2f, room.wallArea, 0.02f)
    }

    @Test fun floorIsNotFoundWhenAimingLevelOrUp() {
        assertNull(aimAt(4f, 1.5f, 1f))
        assertNull(aimAt(4f, 2f, 1f))
        assertEquals(Placed.NOT_AIMED, capture.place(null))
    }

    @Test fun crossingWallsAreRefused() {
        tap(0f, 0f, 0f); tap(4f, 0f, 3f); tap(4f, 0f, 0f); tap(0f, 0f, 3f)
        assertEquals(Placed.WALLS_CROSS, capture.close())
        assertEquals(Step.CORNERS, capture.step)
    }

    @Test fun cornersOnTopOfEachOtherAreRefused() {
        tap(0f, 0f, 0f)
        assertEquals(Placed.TOO_CLOSE, tap(0.02f, 0f, 0f))
        assertEquals(1, capture.corners.size)
        assertEquals(Placed.TOO_SMALL, capture.close())
    }

    @Test fun anOpeningStaysOnTheWallItStartedOn() {
        outline(); capture.close(); capture.setHeight(2.5f)
        tap(3f, 2f, 0f)
        val aim = aimAt(4f, 1f, 0.5f) as RoomCapture.Aim.Wall
        assertEquals(0, aim.wall)
        assertEquals(4f, aim.along, 0.001f)
    }

    @Test fun undoStepsAllTheWayBack() {
        outline(); capture.close(); capture.setHeight(2.5f)
        tap(1f, 2f, 0f); tap(1.9f, 1f, 0f); tap(3f, 2f, 0f)
        assertTrue(capture.undo()); assertNull(capture.openingStart); assertEquals(1, capture.openings.size)
        assertTrue(capture.undo()); assertEquals(0, capture.openings.size)
        assertTrue(capture.undo()); assertEquals(Step.HEIGHT, capture.step)
        assertTrue(capture.undo()); assertEquals(Step.CORNERS, capture.step); assertEquals(4, capture.corners.size)
        repeat(4) { assertTrue(capture.undo()) }
        assertFalse(capture.undo())
    }

    @Test fun lShapedRoomHasTheRightArea() {
        val corners = listOf(0f to 0f, 4f to 0f, 4f to 1f, 2f to 1f, 2f to 3f, 0f to 3f).map { Corner(it.first, it.second) }
        assertEquals(8f, Room("a", "L", 1, corners, 2.5f).floorArea, 0.001f)
        assertEquals(8f, Room("a", "L", 1, corners.reversed(), 2.5f).floorArea, 0.001f)
        assertFalse(Polygon.crossesItself(corners))
    }

    private fun aimAt(x: Float, y: Float, z: Float, seen: Vec3?): RoomCapture.Aim? =
        capture.aim(Ray(eye, (Vec3(x, y, z) - eye).unit()), seen)

    @Test fun heightCanBeTakenStraightUpFromACorner() {
        tap(0f, 0f, 0f); tap(4f, 0f, 0f)
        // About level, then up at the ceiling, and slightly off to one side.
        assertEquals(1.4f, (aimAt(4f, 1.4f, 0f) as RoomCapture.Aim.Up).position.y, 0.01f)
        val top = aimAt(4.05f, 2.5f, 0.05f, Vec3(4f, 2.5f, 0f)) as RoomCapture.Aim.Up
        assertEquals(4f, top.position.x, 0f)
        assertEquals(Placed.YES, capture.place(top))
        assertEquals(2.5f, capture.height, 0.05f)
        assertEquals(Corner(4f, 0f), capture.heightCorner)
        // Corners go on as before, and closing skips the height.
        tap(4f, 0f, 3f); tap(0f, 0f, 3f)
        assertEquals(Placed.YES, capture.close())
        assertEquals(Step.OPENINGS, capture.step)

        assertTrue(capture.undo()); assertEquals(Step.CORNERS, capture.step)
        capture.undo(); capture.undo()
        assertEquals(2, capture.corners.size)
        assertTrue(capture.height > 0f)
        capture.undo()
        assertEquals(2, capture.corners.size)
        assertEquals(0f, capture.height, 0f)
        capture.undo()
        assertEquals(1, capture.corners.size)
    }

    @Test fun aimIsNotCarriedThroughAWall() {
        tap(0f, 0f, 0f)
        // Up the wall at x = 4, the floor would only be met far outside the room.
        assertNull(aimAt(4f, 1.2f, 1f, Vec3(4f, 1.2f, 1f)))
        // A low box in front of a corner does not get in the way.
        assertTrue(aimAt(4f, 0f, 0f, Vec3(3.4f, 0.4f, 0.4f)) is RoomCapture.Aim.Floor)
    }

    @Test fun floorInPlainViewPastACornerIsStillACorner() {
        tap(3f, 0f, 1.4f)
        assertTrue(aimAt(5f, 0f, 1.4f, Vec3(5f, 0f, 1.4f)) is RoomCapture.Aim.Floor)
    }

    @Test fun scalingChangesEveryLength() {
        val room = Room("a", "R", 1, listOf(Corner(0f, 0f), Corner(4f, 0f), Corner(4f, 3f), Corner(0f, 3f)), 2f,
            listOf(Opening(OpeningKind.WINDOW, 0, 1f, 1f, 1f, 0.5f))).scaled(1.1f)
        assertEquals(12f * 1.21f, room.floorArea, 0.001f)
        assertEquals(24f * 1.331f, room.volume, 0.001f)
        assertEquals(Opening(OpeningKind.WINDOW, 0, 1.1f, 1.1f, 1.1f, 0.55f), room.openings.single())
    }
}

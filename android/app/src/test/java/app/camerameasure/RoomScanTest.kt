package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Scans made-up rooms of known size with a made-up phone. */
class RoomScanTest {
    /** An upright panel from [a] to [b]. */
    private class Panel(val a: Corner, val b: Corner, val low: Float, val high: Float)

    private class House(
        val panels: List<Panel>,
        val ceiling: Float,
        val turn: Float = 0.3f,
        val noise: Float = 0.01f,
    ) {
        private val random = Random(3)
        private fun turned(x: Float, z: Float) = x * cos(turn) - z * sin(turn) to x * sin(turn) + z * cos(turn)

        /** What is seen from [eye], both turned as AR's own axes never follow the walls. */
        fun look(scan: RoomScan, eye: Vec3, yaw: Float, pitch: Float) {
            val dx = cos(pitch) * cos(yaw)
            val dy = sin(pitch)
            val dz = cos(pitch) * sin(yaw)
            var t = if (dy < 0) -eye.y / dy else if (dy > 0) (ceiling - eye.y) / dy else 99f
            for (p in panels) {
                val ex = p.b.x - p.a.x
                val ez = p.b.y - p.a.y
                val cross = dx * ez - dz * ex
                if (abs(cross) < 1e-6f) continue
                val at = ((p.a.x - eye.x) * ez - (p.a.y - eye.z) * ex) / cross
                val along = ((p.a.x - eye.x) * dz - (p.a.y - eye.z) * dx) / cross
                if (at > 0.05f && at < t && along in 0f..1f && eye.y + dy * at in p.low..p.high) t = at
            }
            if (t > 12f) return
            val seen = t * (1 + random.nextGaussian().toFloat() * noise)
            val (x, z) = turned(eye.x + dx * seen, eye.z + dz * seen)
            val (x0, z0) = turned(eye.x, eye.z)
            scan.see(Vec3(x0, eye.y, z0), Vec3(x, eye.y + dy * seen, z))
        }

        fun sweep(scan: RoomScan, stands: List<Corner>, from: Float = 0f, to: Float = 360f, high: Float = 55f) {
            for (stand in stands) repeat(9000) {
                val yaw = (from + random.nextFloat() * (to - from)) * PI.toFloat() / 180
                val pitch = (-50 + random.nextFloat() * (50 + high)) * PI.toFloat() / 180
                look(scan, Vec3(stand.x, 1.5f, stand.y), yaw, pitch)
            }
        }

        fun piece(p: Panel) = WallPiece(
            turned(p.a.x, p.a.y).let { Corner(it.first, it.second) }, turned(p.b.x, p.b.y).let { Corner(it.first, it.second) }, p.low, p.high,
        )
    }

    private fun walls(vararg corners: Pair<Float, Float>, high: Float = 2.4f) = corners.indices.map { i ->
        val (a, b) = corners[i] to corners[(i + 1) % corners.size]
        Panel(Corner(a.first, a.second), Corner(b.first, b.second), 0f, high)
    }

    private fun block(x0: Float, z0: Float, x1: Float, z1: Float, high: Float) =
        walls(x0 to z0, x1 to z0, x1 to z1, x0 to z1, high = high)

    private fun RoomScan.Result.lengths() = corners.indices.map { corners[it].distanceTo(corners[(it + 1) % corners.size]) }.sorted()

    private fun assertLengths(want: List<Float>, result: RoomScan.Result, within: Float = 0.04f) {
        val got = result.lengths()
        assertEquals("$got", want.size, got.size)
        want.sorted().zip(got).forEach { (w, g) -> assertEquals("$got", w, g, within) }
    }

    private val plain = walls(0f to 0f, 4f to 0f, 4f to 3f, 0f to 3f)
    private val middle = listOf(Corner(1.5f, 1.4f), Corner(2.4f, 1.7f))

    @Test fun plainRoomAtAnyAngle() {
        for (turn in listOf(0f, 0.3f, 0.79f, 1.5f)) {
            val scan = RoomScan()
            House(plain, 2.4f, turn).sweep(scan, middle)
            val result = scan.solve(emptyList(), emptyList())!!
            assertLengths(listOf(4f, 3f, 4f, 3f), result)
            assertEquals(2.4f, result.height!!, 0.04f)
            assertTrue(result.isComplete)
            assertEquals(12f, result.area, 0.25f)
        }
    }

    @Test fun furnitureDoesNotMoveTheWalls() {
        val sofa = block(0f, 0.6f, 0.9f, 2.6f, 0.8f)
        val table = block(1.9f, 0.7f, 2.9f, 1.2f, 0.75f)
        val scan = RoomScan()
        House(plain + sofa + table, 2.4f).sweep(scan, listOf(Corner(1.5f, 1.8f), Corner(3.3f, 2f)))
        val result = scan.solve(emptyList(), emptyList())!!
        assertLengths(listOf(4f, 3f, 4f, 3f), result)
    }

    @Test fun roomWithACornerCutOut() {
        val scan = RoomScan()
        House(walls(0f to 0f, 5f to 0f, 5f to 2f, 3f to 2f, 3f to 4f, 0f to 4f), 2.4f)
            .sweep(scan, listOf(Corner(1.5f, 1f), Corner(1.5f, 3f), Corner(4f, 1f)))
        val result = scan.solve(emptyList(), emptyList())!!
        assertLengths(listOf(5f, 2f, 2f, 2f, 3f, 4f), result)
        assertEquals(16f, result.area, 0.4f)
        assertTrue(result.isComplete)
    }

    @Test fun anOpenDoorDoesNotLetTheNextRoomIn() {
        // A 0.9 m gap in the right wall, with a passage beyond.
        val panels = plain.filterIndexed { i, _ -> i != 1 } + Panel(Corner(4f, 0f), Corner(4f, 1f), 0f, 2.4f) +
            Panel(Corner(4f, 1.9f), Corner(4f, 3f), 0f, 2.4f) + Panel(Corner(4f, 1f), Corner(4f, 1.9f), 2f, 2.4f) +
            walls(4.1f to -1f, 7f to -1f, 7f to 5f, 4.1f to 5f).drop(1).dropLast(1)
        val scan = RoomScan()
        House(panels, 2.4f).sweep(scan, middle)
        assertLengths(listOf(4f, 3f, 4f, 3f), scan.solve(emptyList(), emptyList())!!)
    }

    @Test fun whatWasNotSeenIsNotClaimed() {
        val scan = RoomScan()
        // Turned through half the room only, and never up at the ceiling.
        House(plain, 2.4f).sweep(scan, middle, from = -90f, to = 90f, high = 5f)
        val result = scan.solve(emptyList(), emptyList())
        if (result != null) {
            assertFalse(result.isComplete)
            assertFalse(result.seen.all { it })
            assertNull(result.height)
        }
        assertNull(RoomScan().solve(emptyList(), emptyList()))
    }

    @Test fun roughDepthStillFindsTheRoom() {
        val scan = RoomScan()
        House(plain, 2.4f, noise = 0.03f).sweep(scan, middle)
        assertLengths(listOf(4f, 3f, 4f, 3f), scan.solve(emptyList(), emptyList())!!, within = 0.08f)
    }

    @Test fun roomsOfManySizesComeOutRight() {
        val random = Random(8)
        val wrong = mutableListOf<String>()
        repeat(40) {
            val wide = 2f + random.nextFloat() * 4
            val deep = 2f + random.nextFloat() * 4
            val scan = RoomScan()
            val bed = block(0f, 0f, 0.9f, 1.3f, 0.6f)
            House(walls(0f to 0f, wide to 0f, wide to deep, 0f to deep) + bed, 2.4f, random.nextFloat() * 6, 0.02f)
                .sweep(scan, listOf(Corner(wide * 0.6f, deep * 0.4f), Corner(wide * 0.55f, deep * 0.75f)))
            val got = scan.solve(emptyList(), emptyList())?.lengths()
            val want = listOf(wide, wide, deep, deep).sorted()
            if (got?.size != 4 || got.zip(want).any { (g, w) -> abs(g - w) > 0.08f }) wrong += "$want: $got"
        }
        assertTrue("$wrong", wrong.isEmpty())
    }

    @Test fun flatSurfacesAloneAreEnoughForWalls() {
        // A phone without depth gives fewer spots, all on surfaces that AR has found.
        val house = House(plain, 2.4f)
        val scan = RoomScan()
        val random = Random(1)
        for (stand in middle) repeat(1500) {
            house.look(scan, Vec3(stand.x, 1.5f, stand.y), random.nextFloat() * 6.28f, -0.6f + random.nextFloat() * 0.8f)
        }
        val result = scan.solve(plain.map(house::piece), listOf(Ceiling(2.41f, 3f)))!!
        assertLengths(listOf(4f, 3f, 4f, 3f), result)
        assertEquals(2.41f, result.height!!, 0.001f)
    }

    @Test fun startingAgainForgetsTheRoom() {
        val scan = RoomScan()
        House(plain, 2.4f).sweep(scan, middle)
        assertNotNull(scan.solve(emptyList(), emptyList()))
        scan.reset()
        assertNull(scan.solve(emptyList(), emptyList()))
    }

    @Test fun aScannedRoomGoesOnLikeAnyOther() {
        val corners = listOf(0f to 0f, 4f to 0f, 4f to 3f, 0f to 3f).map { Corner(it.first, it.second) }
        val capture = RoomCapture()
        assertEquals(RoomCapture.Placed.YES, capture.adopt(corners, 2.4f))
        assertEquals(RoomCapture.Step.OPENINGS, capture.step)
        assertEquals(12f, capture.toRoom("a", "b", 0)!!.floorArea, 0.001f)
        // Undo goes back through the height and then the corners, which can be marked again.
        capture.undo()
        assertEquals(RoomCapture.Step.CORNERS, capture.step)
        assertEquals(4, capture.corners.size)
        capture.undo()
        capture.undo()
        assertEquals(3, capture.corners.size)
        assertEquals(RoomCapture.Placed.NOT_AIMED, capture.adopt(corners, 2.4f))
        // A wall that was not seen stays marked in the saved room, and makes its neighbours unsure.
        val partly = RoomCapture()
        partly.adopt(corners, 2.4f, setOf(1))
        val room = partly.toRoom("a", "b", 0)!!.scaled(1.02f)
        assertEquals(setOf(1), room.guessed)
        assertEquals(listOf(true, true, true, false), List(4, room::isUnsure))
        // The corner that is left still stands on the guess, until it is taken back as well.
        // The first two undos go back through the height.
        repeat(4) { partly.undo() }
        assertEquals(2, partly.corners.size)
        assertEquals(setOf(1), partly.guessed)
        partly.undo()
        assertEquals(1, partly.corners.size)
        assertEquals(emptySet<Int>(), partly.guessed)
        // The first corner stays unsure when the wall back to it was guessed.
        val last = RoomCapture()
        last.adopt(corners, 2.4f, setOf(3))
        repeat(3) { last.undo() }
        assertEquals(3, last.corners.size)
        assertEquals(setOf(2), last.guessed)
        last.reset()
        assertEquals(emptySet<Int>(), last.guessed)
        // Without a height it has to be aimed at or typed.
        val low = RoomCapture()
        assertEquals(RoomCapture.Placed.YES, low.adopt(corners, null))
        assertEquals(RoomCapture.Step.HEIGHT, low.step)
    }
}

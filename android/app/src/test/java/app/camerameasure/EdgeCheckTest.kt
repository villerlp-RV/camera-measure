package app.camerameasure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class EdgeCheckTest {
    /** Distances around the centre, as seen by [at], which takes degrees right and up. */
    private fun pairs(at: (Float, Float) -> Float?): List<Pair<Float?, Float?>> =
        listOf(2f to 0f, 0f to 2f, 1.4f to 1.4f, 1.4f to -1.4f).map { (x, y) -> at(x, y) to at(-x, -y) }

    @Test fun justOffALaptopTakesTheLaptopNotTheWall() {
        // The lid is 60 cm away on the right, and the wall behind is at 90 cm.
        val seen = pairs { x, _ -> if (x > 0.5f) 0.6f else 0.9f }
        assertEquals(0.6f, EdgeCheck.nearer(0.9f, seen)!!, 0.001f)
    }

    @Test fun nothingBehindTheEdgeStillFindsIt() {
        val seen = pairs { _, y -> if (y < -0.5f) 3f else null }
        assertEquals(3f, EdgeCheck.nearer(null, seen)!!, 0.001f)
    }

    @Test fun onTheObjectNothingChanges() {
        assertNull(EdgeCheck.nearer(0.6f, pairs { x, _ -> if (x > -0.5f) 0.6f else 0.9f }))
        assertNull(EdgeCheck.nearer(0.6f, pairs { _, _ -> 0.6f }))
    }

    @Test fun aFloorSeenAtALowAngleIsNotAnEdge() {
        for (down in listOf(8f, 15f, 40f)) {
            fun floor(x: Float, y: Float): Float {
                val angle = Math.toRadians((down - y).toDouble())
                return (1.5 / sin(angle) / cos(Math.toRadians(x.toDouble()))).toFloat()
            }
            assertNull("$down degrees", EdgeCheck.nearer(floor(0f, 0f), pairs(::floor)))
        }
    }

    @Test fun oneStrayReadingIsIgnored() {
        assertNull(EdgeCheck.nearer(0.9f, pairs { x, _ -> if (x == 2f) 0.5f else 0.9f }))
        assertNull(EdgeCheck.nearer(null, pairs { _, _ -> null }))
    }
}

package app.camerameasure

import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import java.nio.ByteOrder
import kotlin.math.hypot
import kotlin.random.Random

/** Reads the phone's depth and AR's flat surfaces for [RoomScan]. Use it on the GL thread only. */
class ScanEye {
    private class Moment(val time: Long, val pose: Pose)

    /** Where the phone was lately, as a depth picture can be a little older than the frame. */
    private val moments = ArrayDeque<Moment>()
    private var lastDepth = 0L
    private var lookedAt = 0L

    fun reset() {
        moments.clear()
        lastDepth = 0L
        lookedAt = 0L
    }

    /** Passes on where the phone is and what it sees, both as seen from [base]. */
    fun look(frame: Frame, base: Pose, width: Int, height: Int, see: (Vec3, Vec3) -> Unit) {
        val pose = base.inverse().compose(frame.camera.pose)
        moments += Moment(frame.timestamp, pose)
        if (moments.size > 40) moments.removeFirst()
        if (frame.timestamp - lookedAt < LOOK_NANOS) return
        lookedAt = frame.timestamp
        lookAtPlanes(frame, base, pose, width, height, see)
        lookAtDepth(frame, see)
    }

    private fun lookAtPlanes(frame: Frame, base: Pose, pose: Pose, width: Int, height: Int, see: (Vec3, Vec3) -> Unit) {
        val inverse = base.inverse()
        repeat(12) {
            val hit = frame.hitTest(Random.nextFloat() * width, Random.nextFloat() * height)
                .firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true } ?: return@repeat
            see(pose.place(), inverse.compose(hit.hitPose).place())
        }
    }

    /** Raw depth is rougher than the smoothed kind but makes nothing up, and says how sure it is of each spot. */
    private fun lookAtDepth(frame: Frame, see: (Vec3, Vec3) -> Unit) {
        try {
            frame.acquireRawDepthImage16Bits().use { depth ->
                if (depth.timestamp == lastDepth) return
                lastDepth = depth.timestamp
                val then = moments.minByOrNull { kotlin.math.abs(it.time - depth.timestamp) } ?: return
                if (kotlin.math.abs(then.time - depth.timestamp) > SAME_NANOS) return
                frame.acquireRawDepthConfidenceImage().use { sure ->
                    val lens = frame.camera.textureIntrinsics
                    val kx = depth.width / lens.imageDimensions[0].toFloat()
                    val ky = depth.height / lens.imageDimensions[1].toFloat()
                    val fx = lens.focalLength[0] * kx
                    val fy = lens.focalLength[1] * ky
                    val cx = lens.principalPoint[0] * kx
                    val cy = lens.principalPoint[1] * ky
                    val far = depth.planes[0]
                    val millimetres = far.buffer.order(ByteOrder.nativeOrder())
                    val certain = sure.planes[0]
                    val eye = then.pose.place()
                    for (y in Random.nextInt(STEP) until depth.height step STEP) {
                        for (x in Random.nextInt(STEP) until depth.width step STEP) {
                            val share = certain.buffer.get(y * certain.rowStride + x * certain.pixelStride).toInt() and 255
                            if (share < SURE) continue
                            val z = (millimetres.getShort(y * far.rowStride + x * far.pixelStride).toInt() and 0xFFFF) / 1000f
                            if (z < 0.3f) continue
                            // The camera looks along minus z, with y up and depth pictures counted from the top.
                            val spot = then.pose.transformPoint(floatArrayOf(z * (x - cx) / fx, z * (cy - y) / fy, -z))
                            see(eye, Vec3(spot[0], spot[1], spot[2]))
                        }
                    }
                }
            }
        } catch (_: NotYetAvailableException) {
            // Comes a moment after the phone starts moving, and not at all on phones without depth.
        } catch (_: IllegalStateException) {
            // Depth is switched off on phones that cannot do it.
        }
    }

    fun walls(planes: Collection<Plane>, base: Pose): List<WallPiece> =
        planes.filter { it.isInUse(Plane.Type.VERTICAL) }.mapNotNull { plane ->
            val spots = plane.spots(base)
            val out = base.inverse().compose(plane.centerPose).yAxis
            val flat = hypot(out[0], out[2])
            if (spots.size < 3 || flat < 0.9f) return@mapNotNull null
            val dx = -out[2] / flat
            val dz = out[0] / flat
            val middle = base.inverse().compose(plane.centerPose).place()
            val along = spots.map { (it.x - middle.x) * dx + (it.z - middle.z) * dz }
            WallPiece(
                Corner(middle.x + dx * along.min(), middle.z + dz * along.min()),
                Corner(middle.x + dx * along.max(), middle.z + dz * along.max()),
                spots.minOf { it.y }, spots.maxOf { it.y },
            )
        }

    fun ceilings(planes: Collection<Plane>, base: Pose): List<Ceiling> =
        planes.filter { it.isInUse(Plane.Type.HORIZONTAL_DOWNWARD_FACING) }
            .map { Ceiling(it.centerPose.ty() - base.ty(), it.extentX * it.extentZ) }

    private fun Plane.isInUse(type: Plane.Type) =
        this.type == type && trackingState == TrackingState.TRACKING && subsumedBy == null

    private fun Plane.spots(base: Pose): List<Vec3> {
        val toBase = base.inverse().compose(centerPose)
        val edge = polygon
        edge.rewind()
        return List(edge.limit() / 2) {
            val spot = toBase.transformPoint(floatArrayOf(edge.get(), 0f, edge.get()))
            Vec3(spot[0], spot[1], spot[2])
        }
    }

    private fun Pose.place() = Vec3(tx(), ty(), tz())

    private companion object {
        const val LOOK_NANOS = 90_000_000L
        const val SAME_NANOS = 20_000_000L
        const val STEP = 7

        /** Out of 255. */
        const val SURE = 128
    }
}

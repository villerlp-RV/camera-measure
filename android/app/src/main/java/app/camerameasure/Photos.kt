package app.camerameasure

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import java.io.IOException

/** A photo turned upright, with its short side at most [side] pixels. */
@Throws(IOException::class)
fun uprightPhoto(file: File, side: Int): Bitmap {
    val full = GaugeStore.decode(file, side) ?: throw IOException("There is no photo")
    val degrees = when (
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    ) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    val zoom = minOf(1f, side.toFloat() / minOf(full.width, full.height))
    val turn = Matrix().apply {
        postScale(zoom, zoom)
        postRotate(degrees)
    }
    return Bitmap.createBitmap(full, 0, 0, full.width, full.height, turn, true)
}

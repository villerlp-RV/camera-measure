package app.camerameasure

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import java.io.File
import java.io.IOException

/** A picture of a measurement: the camera view and its lines, with the figures in a strip below. */
class Snapshot(private val context: Context) {

    /** [small] is the date, the app version and, when they are showing, the AR details. */
    data class Caption(val title: String, val details: String, val small: String, val description: String = "")

    /** [labels], if any, is drawn over [camera], which is the same size. */
    fun compose(camera: Bitmap, labels: Bitmap?, caption: Caption): Bitmap {
        val density = context.resources.displayMetrics.density
        val margin = 20 * density
        val width = (camera.width - 2 * margin).toInt()
        fun layout(text: String, size: Float, color: Int, face: Typeface): StaticLayout {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
            paint.textSize = size * density
            paint.color = context.getColor(color)
            paint.typeface = face
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build()
        }
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val rows = listOfNotNull(
            layout(caption.title, 26f, R.color.green, medium),
            caption.description.takeIf { it.isNotBlank() }?.let { layout(it, 18f, R.color.text, medium) },
            caption.details.takeIf { it.isNotBlank() }?.let { layout(it, 16f, R.color.text, Typeface.DEFAULT) },
            layout(caption.small, 12f, R.color.text_soft, Typeface.DEFAULT),
        )
        val gap = 6 * density
        val strip = 2 * margin + rows.sumOf { it.height } + gap * (rows.size - 1)
        val picture = createBitmap(camera.width, camera.height + strip.toInt())
        val canvas = Canvas(picture)
        canvas.drawColor(context.getColor(R.color.ink))
        canvas.drawBitmap(camera, 0f, 0f, null)
        if (labels != null) canvas.drawBitmap(labels, 0f, 0f, null)
        var y = camera.height + margin
        for (row in rows) {
            canvas.withTranslation(margin, y) { row.draw(this) }
            y += row.height + gap
        }
        return picture
    }

    /** Puts the picture in the phone's gallery. */
    @RequiresApi(Build.VERSION_CODES.Q)
    @Throws(IOException::class)
    fun saveToGallery(picture: Bitmap, time: Long): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "measurement-$time.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, TYPE)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("The gallery gave no place to save")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("The picture could not be opened")
            stream.use { write(picture, it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    /** Android 9 and older need an extra permission for the gallery, so there the picture is shared instead. */
    @Throws(IOException::class)
    fun saveToShare(picture: Bitmap): File =
        File(File(context.cacheDir, "shared").apply { mkdirs() }, "measurement.jpg").also { file ->
            file.outputStream().use { write(picture, it) }
        }

    private fun write(picture: Bitmap, stream: java.io.OutputStream) {
        if (!picture.compress(Bitmap.CompressFormat.JPEG, 92, stream)) throw IOException("The picture could not be written")
    }

    companion object {
        const val TYPE = "image/jpeg"
        const val FOLDER = "Camera Measure"
    }
}

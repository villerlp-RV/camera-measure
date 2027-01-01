package app.camerameasure

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** A measurement kept with its picture. The figures are text, as they were shown when it was taken. */
data class Measurement(
    val id: String,
    val createdAt: Long,
    val description: String,
    /** Such as "Length  11.5 in". */
    val title: String,
    val details: String,
    val small: String,
    /** The sizes of an object, for drawing it, and the unit they were shown in. */
    val box: BoxSize? = null,
    val unit: LengthUnit = LengthUnit.CM,
) {
    fun toJson(): String = JSONObject()
        .put("version", 1)
        .put("id", id)
        .put("createdAt", createdAt)
        .put("description", description)
        .put("title", title)
        .put("details", details)
        .put("small", small)
        .put("unit", unit.name)
        .apply {
            if (box != null) {
                put("width", box.width.toDouble())
                put("depth", box.depth.toDouble())
                put("height", box.height.toDouble())
            }
        }
        .toString()

    companion object {
        fun fromJson(text: String): Measurement = JSONObject(text).let {
            Measurement(
                it.getString("id"),
                it.getLong("createdAt"),
                it.getString("description"),
                it.getString("title"),
                it.getString("details"),
                it.getString("small"),
                if (!it.has("width")) null else BoxSize(
                    it.getDouble("width").toFloat(), it.getDouble("depth").toFloat(), it.getDouble("height").toFloat(),
                ),
                LengthUnit.named(it.optString("unit"), LengthUnit.CM),
            )
        }
    }
}

/**
 * Saved measurements, kept only on this phone: a JSON file, the camera view and a
 * small copy of it each. The view is kept without its caption, so that a changed
 * description shows when it is shared.
 */
class MeasurementStore(context: Context) {
    private val folder = File(context.filesDir, "measurements").apply { mkdirs() }

    fun all(): List<Measurement> =
        folder.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull(::read).sortedByDescending { it.createdAt }

    fun find(id: String): Measurement? = read(File(folder, "$id.json"))
    fun picture(id: String): Bitmap? = BitmapFactory.decodeFile(File(folder, "$id.jpg").path)
    fun thumbnail(id: String): Bitmap? = BitmapFactory.decodeFile(File(folder, "$id-small.jpg").path)

    @Throws(IOException::class)
    fun save(measurement: Measurement, picture: Bitmap) {
        write(picture, File(folder, "${measurement.id}.jpg"))
        // Square, from the middle, where the measurement usually is.
        val side = minOf(picture.width, picture.height)
        val middle = Bitmap.createBitmap(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side)
        write(Bitmap.createScaledBitmap(middle, SMALL, SMALL, true), File(folder, "${measurement.id}-small.jpg"))
        update(measurement)
    }

    @Throws(IOException::class)
    fun update(measurement: Measurement) {
        // Written beside the old file first, so a crash cannot leave half of it.
        val draft = File(folder, "${measurement.id}.tmp")
        draft.writeText(measurement.toJson())
        if (!draft.renameTo(File(folder, "${measurement.id}.json"))) throw IOException("Could not save ${measurement.id}")
    }

    fun delete(id: String) {
        for (name in listOf("$id.json", "$id.jpg", "$id-small.jpg")) File(folder, name).delete()
    }

    private fun write(picture: Bitmap, file: File) = file.outputStream().use {
        if (!picture.compress(Bitmap.CompressFormat.JPEG, 90, it)) throw IOException("Could not write ${file.name}")
    }

    private fun read(file: File): Measurement? = try {
        if (file.exists()) Measurement.fromJson(file.readText()) else null
    } catch (_: JSONException) {
        null
    } catch (_: IOException) {
        null
    }

    private companion object {
        const val SMALL = 192
    }
}

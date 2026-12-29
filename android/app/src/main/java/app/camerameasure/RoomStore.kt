package app.camerameasure

import android.content.Context
import org.json.JSONException
import java.io.File
import java.io.IOException

/** Saved rooms, one file each, kept only on this phone. */
class RoomStore(context: Context) {
    private val folder = File(context.filesDir, "rooms").apply { mkdirs() }

    fun all(): List<Room> =
        folder.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull(::read).sortedByDescending { it.createdAt }

    fun find(id: String): Room? = read(fileFor(id))

    fun save(room: Room) {
        // Written beside the old file first, so a crash cannot leave half a room.
        val file = fileFor(room.id)
        val draft = File(folder, "${room.id}.tmp")
        draft.writeText(room.toJson())
        if (!draft.renameTo(file)) throw IOException("Could not save ${file.name}")
    }

    fun delete(id: String) {
        fileFor(id).delete()
    }

    private fun fileFor(id: String) = File(folder, "$id.json")

    private fun read(file: File): Room? = try {
        if (file.exists()) Room.fromJson(file.readText()) else null
    } catch (_: JSONException) {
        null
    } catch (_: IOException) {
        null
    }
}

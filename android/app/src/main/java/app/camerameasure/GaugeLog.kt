package app.camerameasure

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * The unit a gauge is read in. Depths are whole numbers of 0.1 micron, so that both
 * thousandths of an inch and hundredths of a millimetre are kept exactly.
 */
enum class GaugeUnit(val label: String, private val size: Long, private val decimals: Int, val dial: DialScale) {
    INCH("in", 254_000, 3, DialScale.GAUGE_INCH),
    MM("mm", 10_000, 2, DialScale.GAUGE_MM);

    /** Null when [text] is not a number above 0. */
    fun parse(text: String): Long? = text.trim().replace(',', '.').toBigDecimalOrNull()
        ?.takeIf { it > BigDecimal.ZERO && it < LIMIT }
        ?.let { (it * BigDecimal(size)).setScale(0, RoundingMode.HALF_UP).toLong() }
        ?.takeIf { it > 0 }

    /** The usual decimals, and one more when the value has it. */
    fun value(depth: Long): String {
        val exact = BigDecimal(depth).divide(BigDecimal(size), decimals + 1, RoundingMode.HALF_UP)
        val short = exact.setScale(decimals, RoundingMode.HALF_UP)
        return (if (short.compareTo(exact) == 0) short else exact).toPlainString()
    }

    fun format(depth: Long): String = "${value(depth)} $label"

    fun other() = if (this == INCH) MM else INCH

    companion object {
        private val LIMIT = BigDecimal(100_000)
        private const val KEY = "gauge_unit"
        private fun preferences(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        fun get(context: Context) = entries.find { it.name == preferences(context).getString(KEY, null) } ?: INCH
        fun set(context: Context, unit: GaugeUnit) = preferences(context).edit { putString(KEY, unit.name) }
        fun metres(depth: Long): Float = depth / 10_000_000f
    }
}

/** One pit, as read off a gauge. [position] says where on the part it is. */
data class GaugePit(
    val id: String,
    val createdAt: Long,
    val depth: Long,
    val position: String = "",
    val note: String = "",
    val hasPhoto: Boolean = false,
)

/** The pits on one part. [wall] is its thickness beside the pits, and [minimum] the least allowed. */
data class Inspection(
    val id: String,
    val createdAt: Long,
    val name: String,
    val description: String = "",
    val gauge: String = "",
    val wall: Long? = null,
    val minimum: Long? = null,
    val pits: List<GaugePit> = emptyList(),
) {
    val deepest: GaugePit? get() = pits.maxByOrNull { it.depth }
    val average: Long? get() = if (pits.isEmpty()) null else pits.sumOf { it.depth } / pits.size

    /** What is left under a pit, if nothing is lost on the other side. Never below 0. */
    fun remaining(pit: GaugePit): Long? = wall?.let { (it - pit.depth).coerceAtLeast(0) }

    /** The share of the wall that a pit takes, in percent. */
    fun loss(pit: GaugePit): Float? = wall?.let { pit.depth * 100f / it }

    fun isBelowMinimum(pit: GaugePit): Boolean {
        val left = remaining(pit) ?: return false
        return minimum != null && left < minimum
    }

    /** Pits keep the number of the order they were added in. */
    fun number(pit: GaugePit): Int = pits.indexOfFirst { it.id == pit.id } + 1

    fun with(pit: GaugePit) =
        copy(pits = if (pits.any { it.id == pit.id }) pits.map { if (it.id == pit.id) pit else it } else pits + pit)

    fun without(pitId: String) = copy(pits = pits.filter { it.id != pitId })

    fun toJson(): String = JSONObject()
        .put("version", 1)
        .put("id", id)
        .put("createdAt", createdAt)
        .put("name", name)
        .put("description", description)
        .put("gauge", gauge)
        .put("wall", wall ?: 0)
        .put("minimum", minimum ?: 0)
        .put(
            "pits",
            JSONArray(
                pits.map {
                    JSONObject()
                        .put("id", it.id)
                        .put("createdAt", it.createdAt)
                        .put("depth", it.depth)
                        .put("position", it.position)
                        .put("note", it.note)
                        .put("hasPhoto", it.hasPhoto)
                },
            ),
        )
        .toString()

    companion object {
        fun fromJson(text: String): Inspection {
            val json = JSONObject(text)
            val pits = json.getJSONArray("pits")
            return Inspection(
                json.getString("id"),
                json.getLong("createdAt"),
                json.getString("name"),
                json.getString("description"),
                json.getString("gauge"),
                json.getLong("wall").takeIf { it > 0 },
                json.getLong("minimum").takeIf { it > 0 },
                List(pits.length()) { i ->
                    pits.getJSONObject(i).let {
                        GaugePit(
                            it.getString("id"),
                            it.getLong("createdAt"),
                            it.getLong("depth"),
                            it.getString("position"),
                            it.getString("note"),
                            it.getBoolean("hasPhoto"),
                        )
                    }
                },
            )
        }
    }
}

/** Catches readings that cannot be right, most often a missed decimal point. */
object GaugeCheck {
    enum class Result { OK, NOT_A_NUMBER, TOO_DEEP, THROUGH_THE_WALL }

    /** 2 in. */
    const val MAX_DEPTH = 508_000L

    fun depth(depth: Long?, wall: Long?): Result = when {
        depth == null -> Result.NOT_A_NUMBER
        depth > MAX_DEPTH -> Result.TOO_DEEP
        wall != null && depth > wall -> Result.THROUGH_THE_WALL
        else -> Result.OK
    }
}

/** Saved inspections, kept only on this phone: a JSON file each, and a photo for each pit that has one. */
class GaugeStore(context: Context) {
    private val folder = File(context.filesDir, "gauge").apply { mkdirs() }

    fun all(): List<Inspection> =
        folder.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull(::read).sortedByDescending { it.createdAt }

    fun find(id: String): Inspection? = read(File(folder, "$id.json"))

    @Throws(IOException::class)
    fun save(inspection: Inspection) {
        // Written beside the old file first, so a crash cannot leave half of it.
        val draft = File(folder, "${inspection.id}.tmp")
        draft.writeText(inspection.toJson())
        if (!draft.renameTo(File(folder, "${inspection.id}.json"))) throw IOException("Could not save ${inspection.id}")
    }

    fun delete(inspection: Inspection) {
        inspection.pits.forEach { photo(inspection.id, it.id).delete() }
        File(folder, "${inspection.id}.json").delete()
    }

    fun photo(inspectionId: String, pitId: String) = File(folder, "$inspectionId-$pitId.jpg")

    /** The photo, no smaller than [side] pixels along its shorter side if it was that big. */
    fun picture(inspectionId: String, pitId: String, side: Int): Bitmap? = decode(photo(inspectionId, pitId), side)

    private fun read(file: File): Inspection? = try {
        if (file.exists()) Inspection.fromJson(file.readText()) else null
    } catch (_: JSONException) {
        null
    } catch (_: IOException) {
        null
    }

    companion object {
        fun decode(file: File, side: Int): Bitmap? {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, size)
            var sample = 1
            while (minOf(size.outWidth, size.outHeight) / (sample * 2) >= side) sample *= 2
            return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}

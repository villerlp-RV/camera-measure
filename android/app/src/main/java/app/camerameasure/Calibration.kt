package app.camerameasure

import android.content.Context
import androidx.core.content.edit
import java.util.Locale
import kotlin.math.abs

/**
 * Corrects every reading by one factor, worked out from something of known
 * length. It fixes a phone whose sense of scale is off. It cannot fix a point
 * that landed in the wrong place, so results that look like that are refused.
 */
object Calibration {
    /** In metres, about 2 ft. On anything shorter, half an inch of aim error would spoil the factor. */
    const val MIN_LENGTH = 0.6f
    private const val MAX_CORRECTION = 0.1f
    private const val KEY = "calibration"

    sealed interface Result {
        data class Good(val scale: Float) : Result
        data object TooShort : Result
        data object TooFarOff : Result
    }

    /** [measured] is what AR gave before any correction, and [actual] is from a tape measure. */
    fun work(measured: Float, actual: Float): Result {
        if (measured < MIN_LENGTH) return Result.TooShort
        val scale = actual / measured
        return if (abs(scale - 1) <= MAX_CORRECTION) Result.Good(scale) else Result.TooFarOff
    }

    private fun preferences(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun get(context: Context): Float = preferences(context).getFloat(KEY, 1f)
    fun set(context: Context, scale: Float) = preferences(context).edit { putFloat(KEY, scale) }

    /** Such as "+1.5%", or null when readings are not corrected. */
    fun describe(scale: Float): String? =
        if (scale == 1f) null else String.format(Locale.US, "%+.1f%%", (scale - 1) * 100)
}

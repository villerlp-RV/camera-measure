package app.camerameasure

/**
 * Spots when the phone is too close to measure. AR loses its sense of scale at
 * a few inches and may lock onto something behind the target, which makes small
 * things read several times too big. The lens knows better: where it is focused
 * is a second opinion on how far away the target is.
 */
object CloseCheck {
    /** Closer than this, in metres, readings cannot be trusted. */
    const val MIN_DISTANCE = 0.2f
    private const val NEAR_FOCUS = 0.5f
    private const val MISMATCH = 2.5f

    /** Metres to where the lens is focused. It reports 1 / metres, and 0 for far away. */
    fun focusMetres(dioptres: Float?): Float? = dioptres?.takeIf { it > 0f }?.let { 1f / it }

    /** [focus] and [surface] are metres from the phone, or null when not known. */
    fun isTooClose(focus: Float?, surface: Float?): Boolean = when {
        surface != null && surface < MIN_DISTANCE -> true
        focus == null -> false
        focus < MIN_DISTANCE -> true
        else -> surface != null && focus < NEAR_FOCUS && surface > focus * MISMATCH
    }
}

package app.camerameasure

/**
 * Spots when the phone is too close to measure. AR loses its sense of scale at
 * a few inches and may lock onto something behind the target, which makes small
 * things read several times too big. The lens knows better: where it is focused
 * is a second opinion on how far away the target is.
 */
object CloseCheck {
    /** Closer than this, in metres, readings cannot be trusted. Most readings from about 28 cm were good. */
    const val MIN_DISTANCE = 0.25f
    private const val NEAR_FOCUS = 0.6f
    private const val MISMATCH = 2.5f
    private const val NEAR_SHARE = 0.3f
    private const val FAR_SURFACE = 0.8f

    /** Metres to where the lens is focused. It reports 1 / metres, and 0 for far away. */
    fun focusMetres(dioptres: Float?): Float? = dioptres?.takeIf { it > 0f }?.let { 1f / it }

    /**
     * How far the lens has moved from far focus, 0, to its nearest, 1. Phones that do
     * not give real focus distances still report this. Null when the lens cannot move.
     */
    fun focusShare(dioptres: Float?, nearest: Float?): Float? =
        if (dioptres == null || nearest == null || nearest <= 0f) null else (dioptres / nearest).coerceIn(0f, 1f)

    /**
     * For phones without real focus distances. A lens focused on something near while
     * AR sees a surface far off means that AR is wrong, or is looking at something else.
     */
    fun isMismatch(share: Float?, surface: Float?): Boolean =
        share != null && surface != null && share >= NEAR_SHARE && surface > FAR_SURFACE

    /** [focus] and [surface] are metres from the phone, or null when not known. */
    fun isTooClose(focus: Float?, surface: Float?): Boolean = when {
        surface != null && surface < MIN_DISTANCE -> true
        focus == null -> false
        focus < MIN_DISTANCE -> true
        else -> surface != null && focus < NEAR_FOCUS && surface > focus * MISMATCH
    }
}

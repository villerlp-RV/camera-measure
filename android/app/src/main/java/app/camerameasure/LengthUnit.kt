package app.camerameasure

import java.util.Locale

/** AR is good to roughly a centimetre, so readings show few decimals. */
enum class LengthUnit(val label: String, private val perMetre: Double, private val decimals: Int, private val metric: Boolean) {
    CM("cm", 100.0, 1, true),
    MM("mm", 1000.0, 0, true),
    M("m", 1.0, 2, true),
    IN("in", 1 / 0.0254, 1, false),
    FT("ft", 1 / 0.3048, 2, false);

    fun next(): LengthUnit = entries[(ordinal + 1) % entries.size]

    fun value(metres: Float): String = String.format(Locale.US, "%,.${decimals}f", metres * perMetre)

    fun format(metres: Float): String = "${value(metres)} $label"

    fun toMetres(value: Float): Float = (value / perMetre).toFloat()

    /** Always in square feet, after square metres when the length unit is metric. */
    fun formatArea(squareMetres: Float): String =
        String.format(Locale.US, "%,.1f ft²", squareMetres / FOOT / FOOT)
            .let { if (metric) String.format(Locale.US, "%,.2f m² (%s)", squareMetres, it) else it }

    /** For patches on a surface: square centimetres or inches, with square feet once there is one. */
    fun formatSmallArea(squareMetres: Float): String {
        if (metric) return String.format(Locale.US, "%,.1f cm²", squareMetres * 10_000)
        val feet = squareMetres / FOOT / FOOT
        val inches = String.format(Locale.US, "%,.2f in²", feet * 144)
        return if (feet < 1) inches else String.format(Locale.US, "%s (%,.2f ft²)", inches, feet)
    }

    fun formatVolume(cubicMetres: Float): String =
        if (metric) String.format(Locale.US, "%,.2f m³", cubicMetres)
        else String.format(Locale.US, "%,.0f ft³", cubicMetres / FOOT / FOOT / FOOT)

    /** For digging: cubic metres, or cubic feet with the cubic yards that soil is ordered in. */
    fun formatDigVolume(cubicMetres: Float): String =
        if (metric) String.format(Locale.US, "%,.2f m³", cubicMetres)
        else (cubicMetres / FOOT / FOOT / FOOT).let { String.format(Locale.US, "%,.1f ft³ (%,.2f yd³)", it, it / 27) }

    /** For objects, which are too small for whole feet or metres. */
    fun formatCapacity(cubicMetres: Float): String =
        if (metric) String.format(Locale.US, "%,.1f L", cubicMetres * 1000)
        else String.format(Locale.US, "%,.2f ft³", cubicMetres / FOOT / FOOT / FOOT)

    companion object {
        private const val FOOT = 0.3048f

        fun named(name: String?, fallback: LengthUnit): LengthUnit = entries.find { it.name == name } ?: fallback
    }
}

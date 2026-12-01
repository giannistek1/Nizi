package nl.stekkinger.nizi.classes.helper_classes

/**
 * Maps a dietary restriction to its min/max input pair on the dietary screens.
 * The screens list the inputs as: Calorie, Vocht, Natrium, Kalium, Eiwit, Vezel
 * (each as min, max). Matching by description keeps this independent of the
 * order in which the API returns the restrictions.
 */
object DietaryFieldHelper {

    private val fieldOrder = listOf("Calorie", "Vocht", "Natrium", "Kalium", "Eiwit", "Vezel")

    /** Returns the field position (0..5), or null when the restriction has no input on screen. */
    fun fieldIndex(description: String): Int? {
        val index = fieldOrder.indexOfFirst { description.contains(it, ignoreCase = true) }
        return if (index >= 0) index else null
    }
}

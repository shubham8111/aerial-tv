package app.orchard.tv.sky

import android.content.Context

/**
 * The exact place the sky is worked out for, set on this TV only (ConfigReceiver's sky_place), so
 * the owner's home coordinates are never in the repository. Without one the weather's city is used.
 */
object SkyPlace {
    private const val PREFS = "sky_place"
    private const val KEY = "place"

    /** Latitude and longitude in degrees, or null when none is set. */
    @Volatile var override: Pair<Double, Double>? = null
        private set

    fun load(context: Context) {
        override = parse(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
    }

    /** "12.9716,77.5946" sets it, "" clears it; false (and nothing changed) if [text] is not a place. */
    fun set(context: Context, text: String): Boolean {
        val place = if (text.isBlank()) null else parse(text) ?: return false
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (place == null) remove(KEY) else putString(KEY, "${place.first},${place.second}")
        }.apply()
        override = place
        return true
    }

    fun parse(text: String?): Pair<Double, Double>? {
        val parts = text?.split(',', ';', ' ')?.filter { it.isNotBlank() } ?: return null
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    }
}

package app.orchard.tv.info

import androidx.compose.runtime.mutableStateMapOf

/**
 * Lines the owner's Raspberry Pi sends for Home (ConfigReceiver's info_event): live cricket scores
 * and the like. Their text is the Pi's, as it gets it from its source; Aerial only shows it, under
 * the clock, and for a key moment as a banner over the app in front. Compose state, written on the
 * main thread (the receiver's).
 */
object InfoLines {
    class Line(val id: String, val kind: String, val text: String, val untilMs: Long, val updatedMs: Long) {
        /** The text with its kind's mark in front, unless the Pi put one there already. */
        val shown: String get() = mark(kind)?.takeUnless { text.startsWith(it) }?.let { "$it  $text" } ?: text
    }

    private val lines = mutableStateMapOf<String, Line>()

    /** At most this many under the clock. */
    const val MAX_SHOWN = 2

    fun put(line: Line) {
        lines[line.id] = line
        // Old ones go, so the map does not grow over a season of matches.
        val now = line.updatedMs
        lines.values.filter { it.untilMs <= now }.forEach { lines.remove(it.id) }
    }

    /** One line, or all of them for a null [id]. */
    fun clear(id: String?) {
        if (id == null) lines.clear() else lines.remove(id)
    }

    /** The lines to show at [atMs], the most recently updated first. */
    fun shown(atMs: Long): List<Line> =
        lines.values.filter { it.untilMs > atMs }.sortedByDescending { it.updatedMs }.take(MAX_SHOWN)

    fun mark(kind: String): String? = when (kind) {
        "cricket" -> "🏏"
        else -> null
    }
}

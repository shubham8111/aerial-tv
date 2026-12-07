package app.orchard.tv.sky

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.orchard.tv.R
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Something passing over the house right now, sent from the owner's Raspberry Pi (ConfigReceiver's
 * sky_event): a plane from ADS-B, or the ISS ahead of a visible pass. The Pi does the looking;
 * Aerial only shows it, under the clock and, for a notable one, over the app in front.
 */
sealed class SkyEvent(val untilMs: Long, val notable: Boolean) {
    class Plane(
        /** "IndiGo 6E 2135", or the callsign alone. */
        val name: String,
        val from: String?,
        val to: String?,
        val altitudeM: Int,
        /** From the house to the plane, degrees from north. */
        val bearing: Double,
        val type: String?,
        notable: Boolean,
        untilMs: Long,
        /** The airports' IATA codes, for the card's route ("BLR", "DEL"). */
        val fromCode: String? = null,
        val toCode: String? = null,
        /** How high it is in the sky from the house, degrees; null if the Pi did not say. */
        val elevation: Int? = null,
        /** Why it is worth a look: big_jet, military, helicopter, very_low, business_jet. */
        val reason: String? = null,
        /** "up" climbing (taking off), "down" descending (coming in to land); null when level or unknown. */
        val vertical: String? = null,
    ) : SkyEvent(untilMs, notable)

    class Iss(
        val inMinutes: Int,
        val bearing: Double,
        notable: Boolean,
        untilMs: Long,
        /** The pass's highest point, degrees above the horizon. */
        val maxAltitude: Int? = null,
    ) : SkyEvent(untilMs, notable)
}

object SkyEvents {
    var current by mutableStateOf<SkyEvent?>(null)

    fun shown(atMs: Long) = current?.takeIf { it.untilMs > atMs }
}

/** What tonight's sky has worth a look, worked out on the TV. */
class Tonight(
    val shower: Astro.Shower?,
    /** True for tonight, false for tomorrow night. */
    val showerTonight: Boolean,
    /** When the radiant is high enough in a dark sky; null if it already is, or never is tonight. */
    val showerFrom: Long?,
    val radiantAz: Double,
    val brightMoon: Boolean,
    /** Planets well up in a dark sky now, brightest first, with where they are. */
    val planets: List<Pair<Astro.Planet, Double>>,
) {
    companion object {
        private const val HOUR = 3_600_000L

        fun at(epochMs: Long, lat: Double, lon: Double, zone: ZoneId = ZoneId.systemDefault()): Tonight {
            val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zone)
            // The middle of the night ahead, or of the one under way before 06:00.
            val midnight = (if (local.hour < 6) local.toLocalDate() else local.toLocalDate().plusDays(1))
                .atStartOfDay(zone).toInstant().toEpochMilli()
            var shower: Astro.Shower? = null
            var tonight = false
            for (s in Astro.Shower.entries) {
                val off = Astro.peakNear(s, epochMs) - midnight
                if (off in -18 * HOUR..18 * HOUR) { shower = s; tonight = true; break }
                if (off in 18 * HOUR..42 * HOUR && shower == null) shower = s
            }
            var from: Long? = null
            var radiantAz = 0.0
            if (shower != null && tonight) {
                radiantAz = Astro.altAz(shower.raDeg, shower.dec, midnight, lat, lon).second
                var t = epochMs
                while (t < midnight + 6 * HOUR) {
                    val (alt, az) = Astro.altAz(shower.raDeg, shower.dec, t, lat, lon)
                    if (alt >= 30 && Astro.sun(t, lat, lon).alt < -12) {
                        radiantAz = az
                        if (t > epochMs) from = t
                        break
                    }
                    t += 10 * 60_000L
                }
            }
            val moon = Astro.moon(midnight, lat, lon)
            val planets = if (Astro.sun(epochMs, lat, lon).alt < -6) {
                Astro.Planet.entries.sortedBy { it.mag }
                    .map { it to Astro.planet(it, epochMs, lat, lon) }
                    .filter { it.second.alt > 10 && (it.first != Astro.Planet.Mercury) }
                    .take(2)
                    .map { it.first to it.second.az }
            } else emptyList()
            return Tonight(shower, tonight, from, radiantAz, moon.lit > 0.6 && moon.alt > -10, planets)
        }

        private val looks = intArrayOf(
            R.string.sky_look_n, R.string.sky_look_ne, R.string.sky_look_e, R.string.sky_look_se,
            R.string.sky_look_s, R.string.sky_look_sw, R.string.sky_look_w, R.string.sky_look_nw,
        )
        private val ins = intArrayOf(
            R.string.sky_in_n, R.string.sky_in_ne, R.string.sky_in_e, R.string.sky_in_se,
            R.string.sky_in_s, R.string.sky_in_sw, R.string.sky_in_w, R.string.sky_in_nw,
        )

        private fun octant(az: Double) = (((az % 360 + 360) % 360 + 22.5) / 45).toInt() % 8

        fun look(context: Context, az: Double) = context.getString(looks[octant(az)])
        fun inDirection(context: Context, az: Double) = context.getString(ins[octant(az)])

        fun planetName(context: Context, p: Astro.Planet) = context.getString(
            when (p) {
                Astro.Planet.Mercury -> R.string.sky_mercury
                Astro.Planet.Venus -> R.string.sky_venus
                Astro.Planet.Mars -> R.string.sky_mars
                Astro.Planet.Jupiter -> R.string.sky_jupiter
                Astro.Planet.Saturn -> R.string.sky_saturn
            },
        )

        fun showerName(context: Context, s: Astro.Shower) = context.getString(
            when (s) {
                Astro.Shower.Quadrantids -> R.string.sky_quadrantids
                Astro.Shower.Lyrids -> R.string.sky_lyrids
                Astro.Shower.EtaAquariids -> R.string.sky_eta_aquariids
                Astro.Shower.Perseids -> R.string.sky_perseids
                Astro.Shower.Orionids -> R.string.sky_orionids
                Astro.Shower.Leonids -> R.string.sky_leonids
                Astro.Shower.Geminids -> R.string.sky_geminids
                Astro.Shower.Ursids -> R.string.sky_ursids
            },
        )

        /** The plane or ISS line, under the clock and in the banner over apps. */
        fun eventText(context: Context, e: SkyEvent): String = when (e) {
            is SkyEvent.Plane -> {
                val name = e.name + (e.type?.let { " ($it)" } ?: "")
                // The arrow goes before the number, as each language puts its own unit after it.
                val alt = when (e.vertical) { "up" -> "\u2197 "; "down" -> "\u2198 "; else -> "" } +
                    NumberFormat.getIntegerInstance().format(e.altitudeM)
                val look = look(context, e.bearing)
                if (e.from != null && e.to != null) context.getString(R.string.sky_plane_route, name, e.from, e.to, alt, look)
                else context.getString(R.string.sky_plane, name, alt, look)
            }
            is SkyEvent.Iss ->
                if (e.inMinutes <= 0) context.getString(R.string.sky_iss_now, look(context, e.bearing))
                else context.getString(R.string.sky_iss_soon, e.inMinutes, look(context, e.bearing))
        }

        /** Tonight's line, or null when the sky has nothing to say. */
        fun text(context: Context, t: Tonight, nightCloud: Int?, time: (LocalDateTime) -> String): String? {
            val shower = t.shower
            if (shower != null) {
                val name = showerName(context, shower)
                if (!t.showerTonight) return context.getString(R.string.sky_shower_tomorrow, name)
                val look = look(context, t.radiantAz)
                val head = t.showerFrom?.let {
                    context.getString(R.string.sky_shower_tonight, name, look, time(LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault())))
                } ?: context.getString(R.string.sky_shower_tonight_now, name, look)
                val extras = listOfNotNull(
                    nightCloud?.let { context.getString(R.string.sky_cloud, it) },
                    context.getString(R.string.sky_moon_bright).takeIf { t.brightMoon },
                )
                return (listOf(head) + extras).joinToString(" · ")
            }
            if (t.planets.isEmpty()) return null
            return t.planets.joinToString(" · ") { (p, az) ->
                context.getString(R.string.sky_planet_up, planetName(context, p), inDirection(context, az))
            }
        }
    }
}

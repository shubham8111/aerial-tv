package app.orchard.tv.sky

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.orchard.tv.R
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Something passing over the house right now, sent from the owner's Raspberry Pi (ConfigReceiver's
 * sky_event): a plane from ADS-B, or a space station or Starlink train ahead of a visible pass. The
 * Pi does the looking; Aerial only shows it, under the clock and, for a notable one, over the app
 * in front. Not drawn in the sky: it moves, and nothing moves on Home (the owner, 2026-12-08).
 */
sealed class SkyEvent(val untilMs: Long, val notable: Boolean) {
    /** From the house, degrees from north. */
    abstract val bearing: Double

    class Plane(
        /** "IndiGo 6E 2135", or the callsign alone. */
        val name: String,
        val from: String?,
        val to: String?,
        val altitudeM: Int,
        /** From the house to the plane, degrees from north. */
        override val bearing: Double,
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

    /** A satellite worth going out for: [inMinutes] to its visible pass, 0 while it is passing. */
    class Satellite(
        val body: Body,
        val inMinutes: Int,
        /** Where it rises, then (passing) where it is now. */
        override val bearing: Double,
        notable: Boolean,
        untilMs: Long,
        /** The pass's highest point, degrees above the horizon. */
        val maxAltitude: Int? = null,
        /** How high it is now while passing, degrees; null if the Pi did not say. */
        val elevation: Int? = null,
        /** For a Starlink train: how many satellites are in it, if the Pi knows. */
        val count: Int? = null,
    ) : SkyEvent(untilMs, notable)

    /** The Pi's names for them, in sky_event. */
    enum class Body(val key: String) {
        Iss("iss"), Tiangong("tiangong"), Starlink("starlink");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key }
        }
    }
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
    /** Planets well up in a dark sky now, brightest first, with where they are: azimuth and altitude. */
    val planets: List<Triple<Astro.Planet, Double, Double>>,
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
                    .map { Triple(it.first, it.second.az, it.second.alt) }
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
                // Where it is going (and from), not its height or direction (the owner, 2026-12-08:
                // "direction and height doesn't help much"). Cities, else the airports' codes.
                val name = e.name + (e.type?.let { " ($it)" } ?: "")
                val from = e.from ?: e.fromCode
                val to = e.to ?: e.toCode
                when {
                    from != null && to != null -> context.getString(R.string.sky_plane_route, name, from, to)
                    to != null -> context.getString(R.string.sky_plane_to, name, to)
                    from != null -> context.getString(R.string.sky_plane_from, name, from)
                    else -> name
                }
            }
            is SkyEvent.Satellite -> when {
                e.body == SkyEvent.Body.Iss && e.inMinutes <= 0 -> context.getString(R.string.sky_iss_now, look(context, e.bearing))
                e.body == SkyEvent.Body.Iss -> context.getString(R.string.sky_iss_soon, e.inMinutes, look(context, e.bearing))
                e.inMinutes <= 0 -> context.getString(R.string.sky_sat_now, satelliteName(context, e.body), look(context, e.bearing))
                else -> context.getString(R.string.sky_sat_soon, satelliteName(context, e.body), e.inMinutes, look(context, e.bearing))
            }
        }

        /** The satellite's name: "International Space Station", "Tiangong", "Starlink train". */
        fun satelliteName(context: Context, b: SkyEvent.Body) = context.getString(
            when (b) {
                SkyEvent.Body.Iss -> R.string.sky_card_iss
                SkyEvent.Body.Tiangong -> R.string.sky_tiangong
                SkyEvent.Body.Starlink -> R.string.sky_starlink
            },
        )


        /**
         * Tonight's line, or null when the sky has nothing to say. What the wallpaper draws in the sky
         * with its name ([drawn] for a planet at its azimuth and altitude, [showerDrawn] for the shower
         * whose radiant is named there) is left out: what is up now is shown, not said.
         */
        fun text(
            context: Context,
            t: Tonight,
            nightCloud: Int?,
            drawn: (Astro.Planet, Double, Double) -> Boolean = { _, _, _ -> false },
            showerDrawn: Boolean = false,
            time: (LocalDateTime) -> String,
        ): String? {
            val shower = t.shower
            if (shower != null && !(showerDrawn && t.showerTonight)) {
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
            val said = t.planets.filterNot { (p, az, alt) -> drawn(p, az, alt) }
            if (said.isEmpty()) return null
            return said.joinToString(" · ") { (p, az) ->
                context.getString(R.string.sky_planet_up, planetName(context, p), inDirection(context, az))
            }
        }
    }
}

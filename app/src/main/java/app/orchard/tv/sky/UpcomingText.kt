package app.orchard.tv.sky

import android.content.Context
import app.orchard.tv.R
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The line under the clock for [Upcoming] events: "Next: Moon near Jupiter · Thu 17 Dec, in the east". */
object UpcomingText {
    private const val HOUR = 3_600_000L
    private const val WINDOW_DAYS = 14

    /**
     * The event worth a line at [nowMs]: one that is on tonight (evening to 06:00), else the first
     * within two weeks. Null if the sky has none.
     */
    fun pick(nowMs: Long, lat: Double, lon: Double, zone: ZoneId): SkyHappening? {
        // Three hours back, so an evening pairing still shows late into the night.
        val all = Upcoming.events(nowMs - 3 * HOUR, WINDOW_DAYS + 1, lat, lon, zone)
        val tonight = all.firstOrNull { isTonight(it.timeMs, nowMs, zone) && (it.timeMs >= nowMs || it.kind.startsOvernight()) }
        return tonight ?: all.firstOrNull { it.timeMs >= nowMs && it.timeMs <= nowMs + WINDOW_DAYS * 24 * HOUR }
    }

    // Only things seen over a stretch of the night stay "tonight" once their time has passed.
    private fun HappeningKind.startsOvernight() = this == HappeningKind.Conjunction || this == HappeningKind.LunarEclipse

    /** Whether [eventMs] falls in the night [nowMs] is in: 17:00 to 06:00 around the next (or this) midnight. */
    fun isTonight(eventMs: Long, nowMs: Long, zone: ZoneId): Boolean {
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone)
        val midnight = (if (local.hour < 6) local.toLocalDate() else local.toLocalDate().plusDays(1))
            .atStartOfDay(zone).toInstant().toEpochMilli()
        return eventMs in (midnight - 7 * HOUR)..(midnight + 6 * HOUR)
    }

    private fun name(context: Context, e: SkyHappening): String = when (e.kind) {
        HappeningKind.Shower -> {
            val peak = context.getString(R.string.sky_shower_peak, Tonight.showerName(context, e.shower!!))
            peak + " · " + context.getString(R.string.sky_moon_lit, Math.round(e.moonLit * 100).toInt())
        }
        HappeningKind.FullMoon -> context.getString(if (e.supermoon) R.string.sky_supermoon else R.string.sky_full_moon)
        HappeningKind.NewMoon -> context.getString(R.string.sky_new_moon)
        HappeningKind.Conjunction ->
            if (e.other == null) context.getString(R.string.sky_moon_near, Tonight.planetName(context, e.planet!!))
            else context.getString(R.string.sky_planets_near, Tonight.planetName(context, e.planet!!), Tonight.planetName(context, e.other))
        HappeningKind.Opposition -> context.getString(R.string.sky_opposition, Tonight.planetName(context, e.planet!!))
        HappeningKind.LunarEclipse -> context.getString(
            if (e.eclipse == EclipseType.Total) R.string.sky_lunar_total else R.string.sky_lunar_partial,
        )
        HappeningKind.SolarEclipse -> context.getString(
            when (e.eclipse) {
                EclipseType.Total -> R.string.sky_solar_total
                EclipseType.Annular -> R.string.sky_solar_annular
                else -> R.string.sky_solar_partial
            },
        )
    }

    private fun timed(e: SkyHappening) = e.kind == HappeningKind.LunarEclipse || e.kind == HappeningKind.SolarEclipse

    /** "Next: Full moon · Thu 24 Dec", or for one on tonight "Moon near Jupiter · tonight, in the east". */
    fun text(context: Context, e: SkyHappening, nowMs: Long, zone: ZoneId, time: (LocalDateTime) -> String): String {
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.timeMs), zone)
        val tonight = isTonight(e.timeMs, nowMs, zone)
        val dir = if (e.kind == HappeningKind.Conjunction) Tonight.inDirection(context, e.az) else null
        val whenText = when {
            tonight && timed(e) -> context.getString(R.string.sky_tonight_at, time(local))
            tonight -> context.getString(R.string.sky_tonight)
            else -> DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).format(local) +
                if (timed(e)) " " + time(local) else ""
        }
        val line = name(context, e) + " · " + whenText + (dir?.let { ", $it" } ?: "")
        return if (tonight) line else context.getString(R.string.sky_next, line)
    }
}

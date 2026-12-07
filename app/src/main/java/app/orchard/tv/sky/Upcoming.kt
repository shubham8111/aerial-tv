package app.orchard.tv.sky

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class HappeningKind { Shower, FullMoon, NewMoon, Conjunction, Opposition, LunarEclipse, SolarEclipse }

enum class EclipseType { Total, Partial, Annular }

/**
 * One thing worth a look in the coming sky. Which fields are set depends on [kind]:
 *  - Shower: [shower], [moonLit] (the Moon's lit fraction at the peak).
 *  - FullMoon: [supermoon]. NewMoon: nothing more.
 *  - Conjunction: [planet] and [other] (null when the other body is the Moon), [separationDeg],
 *    [az] (where the first body is), [evening]. [timeMs] is when to look: the closest approach if it
 *    is dark and both are well up, else the nearest dark time that is.
 *  - Opposition: [planet].
 *  - LunarEclipse, SolarEclipse: [eclipse]; [timeMs] is the greatest eclipse (seen from the
 *    place, for a solar one).
 */
class SkyHappening(
    val kind: HappeningKind,
    val timeMs: Long,
    val shower: Astro.Shower? = null,
    val planet: Astro.Planet? = null,
    val other: Astro.Planet? = null,
    val moonLit: Double = 0.0,
    val supermoon: Boolean = false,
    val eclipse: EclipseType? = null,
    val separationDeg: Double = 0.0,
    val az: Double = 0.0,
    val evening: Boolean = false,
)

/**
 * The coming nights' sky, worked out on the TV from [Astro] (no network): meteor shower peaks, full
 * and new moons, close pairings of the Moon and planets, oppositions and eclipses. A scan in 2-hour
 * steps finds the candidates, which are then refined; it costs a few milliseconds.
 */
object Upcoming {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
    private const val EARTH_RADIUS_KM = 6371.0
    private const val SUPERMOON_KM = 360_000.0
    private const val MOON_CONJUNCTION_DEG = 3.0
    private const val PLANET_CONJUNCTION_DEG = 2.0

    /** What is worth a look in the [days] after [fromMs] from [lat], [lon], sorted by time. */
    fun events(fromMs: Long, days: Int = 60, lat: Double, lon: Double, zone: ZoneId = ZoneId.systemDefault()): List<SkyHappening> {
        val toMs = fromMs + days * DAY
        val out = ArrayList<SkyHappening>()
        showers(fromMs, toMs, lat, lon, out)
        phases(fromMs, toMs, out)
        conjunctions(fromMs, toMs, lat, lon, out)
        oppositions(fromMs, toMs, out)
        eclipses(fromMs, toMs, lat, lon, out)
        return out.sortedBy { it.timeMs }
    }

    private fun showers(fromMs: Long, toMs: Long, lat: Double, lon: Double, out: MutableList<SkyHappening>) {
        for (s in Astro.Shower.entries) {
            // The peak nearest the window's middle is the only one it can hold.
            val t = Astro.peakNear(s, (fromMs + toMs) / 2)
            if (t in fromMs..toMs) out += SkyHappening(HappeningKind.Shower, t, shower = s, moonLit = Astro.moon(t, lat, lon).lit)
        }
    }

    /** [f] is rising through 0 between [a] and [b] (a sign change); the time it crosses, to a millisecond. */
    private fun bisect(a: Long, b: Long, f: (Long) -> Double): Long {
        var lo = a
        var hi = b
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (f(mid) < 0) lo = mid else hi = mid
        }
        return hi
    }

    /** [x] in degrees brought to -180..180. */
    private fun wrap(x: Double) = ((x % 360 + 540) % 360) - 180

    private fun phases(fromMs: Long, toMs: Long, out: MutableList<SkyHappening>) {
        val step = 6 * HOUR
        for (target in doubleArrayOf(0.0, 180.0)) {
            val f = { t: Long -> wrap(Astro.moonElongation(t) - target) }
            var t = fromMs
            var prev = f(t)
            while (t < toMs) {
                val next = f(t + step)
                // Rising through the target, not the jump from +180 to -180 half a turn away.
                if (prev < 0 && next >= 0 && next - prev < 90) {
                    val at = bisect(t, t + step, f)
                    if (at in fromMs..toMs) {
                        out += if (target == 0.0) SkyHappening(HappeningKind.NewMoon, at)
                        else SkyHappening(
                            HappeningKind.FullMoon, at,
                            supermoon = Astro.moonDistance(at) * EARTH_RADIUS_KM < SUPERMOON_KM,
                        )
                    }
                }
                prev = next
                t += step
            }
        }
    }

    private class Spot(val ra: Double, val dec: Double)

    private fun spot(body: Astro.Planet?, t: Long) =
        (if (body == null) Astro.moonRaDec(t) else Astro.planetRaDec(body, t)).let { Spot(it.first, it.second) }

    private fun separation(a: Astro.Planet?, b: Astro.Planet?, t: Long): Double {
        val x = spot(a, t)
        val y = spot(b, t)
        return Astro.angle(x.ra, x.dec, y.ra, y.dec)
    }

    private fun altitude(body: Astro.Planet?, t: Long, lat: Double, lon: Double) =
        if (body == null) Astro.moon(t, lat, lon).alt else Astro.planet(body, t, lat, lon).alt

    private fun conjunctions(fromMs: Long, toMs: Long, lat: Double, lon: Double, out: MutableList<SkyHappening>) {
        val step = 2 * HOUR
        val planets = Astro.Planet.entries.sortedBy { it.mag }
        // The Moon (null) with each planet, then each planet pair, the brighter first.
        val pairs = ArrayList<Pair<Astro.Planet?, Astro.Planet>>()
        for (p in planets) pairs += null to p
        for (i in planets.indices) for (j in i + 1 until planets.size) pairs += planets[i] to planets[j]
        // Closest approaches from half a day either side: the time to look (look()) can be up to 12 h
        // from it, and it is that time which must fall in the window.
        val scanFrom = fromMs - 12 * HOUR
        val times = LongArray(((toMs + 12 * HOUR - scanFrom) / step).toInt() + 3) { scanFrom + (it - 1) * step }
        for ((a, b) in pairs) {
            val limit = if (a == null) MOON_CONJUNCTION_DEG else PLANET_CONJUNCTION_DEG
            val seps = DoubleArray(times.size) { separation(a, b, times[it]) }
            for (i in 1 until times.size - 1) {
                if (seps[i] > limit + 1.5 || seps[i] > seps[i - 1] || seps[i] >= seps[i + 1]) continue
                // Ternary search for the closest approach in the two steps around the sample.
                var lo = times[i - 1]
                var hi = times[i + 1]
                while (hi - lo > 60_000) {
                    val m1 = lo + (hi - lo) / 3
                    val m2 = hi - (hi - lo) / 3
                    if (separation(a, b, m1) < separation(a, b, m2)) hi = m2 else lo = m1
                }
                val tc = (lo + hi) / 2
                if (separation(a, b, tc) > limit) continue
                look(a, b, tc, lat, lon)?.takeIf { it.timeMs in fromMs..toMs }?.let { out += it }
            }
        }
    }

    /** The conjunction at [tc] as it can be seen from [lat], [lon]; null if it can't (day, low, near the Sun). */
    private fun look(a: Astro.Planet?, b: Astro.Planet, tc: Long, lat: Double, lon: Double): SkyHappening? {
        val cap = if (a == null) 5.0 else 2.5
        var best: Long? = null
        // Dark enough with both well up, nearest the closest approach, within the evening or morning around it.
        var t = tc - 12 * HOUR
        while (t <= tc + 12 * HOUR) {
            if (Astro.sun(t, lat, lon).alt < -6 && altitude(a, t, lat, lon) > 10 && altitude(b, t, lat, lon) > 10 &&
                (best == null || abs(t - tc) < abs(best - tc))
            ) best = t
            t += 10 * 60_000L
        }
        val at = best ?: return null
        if (separation(a, b, at) > cap) return null
        // Mercury is only worth naming when it has left the Sun's glare.
        val (sra, sdec) = Astro.sunRaDec(at)
        for (p in listOf(a, b)) {
            if (p == Astro.Planet.Mercury) {
                val s = spot(p, at)
                if (Astro.angle(s.ra, s.dec, sra, sdec) <= 18.0) return null
            }
        }
        val az = if (a == null) Astro.moon(at, lat, lon).az else Astro.planet(a, at, lat, lon).az
        val evening = Astro.sun(at, lat, lon).hourAngle > 0
        return SkyHappening(
            HappeningKind.Conjunction, at, planet = a ?: b, other = if (a == null) null else b,
            separationDeg = separation(a, b, at), az = az, evening = evening,
        )
    }

    private fun oppositions(fromMs: Long, toMs: Long, out: MutableList<SkyHappening>) {
        val step = 12 * HOUR
        for (p in listOf(Astro.Planet.Mars, Astro.Planet.Jupiter, Astro.Planet.Saturn)) {
            val f = { t: Long -> wrap(Astro.planetElongation(p, t) - 180) }
            // Mars and the others pass 180 from either side in a retrograde loop: look for either crossing.
            var t = fromMs
            var prev = f(t)
            while (t < toMs) {
                val next = f(t + step)
                if (prev * next <= 0 && abs(prev) < 90 && abs(next) < 90) {
                    val at = if (prev < 0) bisect(t, t + step, f) else bisect(t, t + step) { -f(it) }
                    if (at in fromMs..toMs) out += SkyHappening(HappeningKind.Opposition, at, planet = p)
                }
                prev = next
                t += step
            }
        }
    }

    private class Eclipse(val utc: String, val type: EclipseType)

    /**
     * Lunar eclipses that are partial or total, 2026-2035: the times of greatest eclipse are NASA's
     * catalog, https://eclipse.gsfc.nasa.gov/LEcat5/LE2001-2100.html (Fred Espenak, dynamical time,
     * 70 s taken off for UT), cross-checked against timeanddate.com's pages, e.g.
     * https://www.timeanddate.com/eclipse/lunar/2028-december-31 (16:52:03 UTC) and .../2033-april-14
     * (19:12:40 UTC). Whether one is seen is worked out for the place: the Moon above the horizon at
     * greatest eclipse. From Bengaluru that leaves 2028 Jul 6, 2028 Dec 31, 2029 Dec 20, 2030 Jun 15,
     * 2032 Apr 25, 2032 Oct 18 and 2033 Apr 14 (2033 Oct 8 and 2035 Aug 19 are at moonrise or
     * moonset, below it: left out). Penumbral ones are not here: they are hard to see.
     */
    private val lunarEclipses = listOf(
        Eclipse("2026-03-03T11:33:42Z", EclipseType.Total),
        Eclipse("2026-08-28T04:12:54Z", EclipseType.Partial),
        Eclipse("2028-01-12T04:13:03Z", EclipseType.Partial),
        Eclipse("2028-07-06T18:19:47Z", EclipseType.Partial),
        Eclipse("2028-12-31T16:52:05Z", EclipseType.Total),
        Eclipse("2029-06-26T03:22:12Z", EclipseType.Total),
        Eclipse("2029-12-20T22:42:02Z", EclipseType.Total),
        Eclipse("2030-06-15T18:33:24Z", EclipseType.Partial),
        Eclipse("2032-04-25T15:13:41Z", EclipseType.Total),
        Eclipse("2032-10-18T19:02:30Z", EclipseType.Total),
        Eclipse("2033-04-14T19:12:41Z", EclipseType.Total),
        Eclipse("2033-10-08T10:55:13Z", EclipseType.Total),
        Eclipse("2034-09-28T02:46:27Z", EclipseType.Partial),
        Eclipse("2035-08-19T01:11:05Z", EclipseType.Partial),
    )

    /**
     * Solar eclipses seen from Bengaluru (12.97 N, 77.59 E), as the time of the greatest eclipse
     * there: all partial from Bengaluru. Which of 2026-2035's eclipses reach it comes from
     * timeanddate.com's list, https://www.timeanddate.com/eclipse/in/india/bangalore (the global
     * pages: 2027 Aug 2 total, 2031 May 21 annular, 2034 Mar 20 total, none of them central here;
     * the India partial range for each matches), NASA's solar eclipse catalog
     * https://eclipse.gsfc.nasa.gov/SEcat5/SE2001-2100.html for the types, and the local greatest
     * time from the same Moon and Sun positions checked with PyEphem (about 0.5 minute): 49%, 88%
     * and 33% of the Sun's width covered. The 2028 Jul 22 one is only a sliver at sunrise (10%): left
     * out. Used only within 500 km of Bengaluru.
     */
    private val solarEclipsesBengaluru = listOf(
        Eclipse("2027-08-02T11:23:20Z", EclipseType.Partial),
        Eclipse("2031-05-21T07:39:20Z", EclipseType.Partial),
        Eclipse("2034-03-20T11:56:30Z", EclipseType.Partial),
    )
    private const val BENGALURU_LAT = 12.9716
    private const val BENGALURU_LON = 77.5946

    /** Great-circle distance in kilometres. */
    private fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val h = sin((p2 - p1) / 2).let { it * it } + cos(p1) * cos(p2) * sin(dl / 2).let { it * it }
        return 2 * EARTH_RADIUS_KM * asin(sqrt(h))
    }

    private fun eclipses(fromMs: Long, toMs: Long, lat: Double, lon: Double, out: MutableList<SkyHappening>) {
        for (e in lunarEclipses) {
            val t = Instant.parse(e.utc).toEpochMilli()
            if (t in fromMs..toMs && Astro.moon(t, lat, lon).alt > 0) out += SkyHappening(HappeningKind.LunarEclipse, t, eclipse = e.type)
        }
        if (km(lat, lon, BENGALURU_LAT, BENGALURU_LON) < 500) {
            for (e in solarEclipsesBengaluru) {
                val t = Instant.parse(e.utc).toEpochMilli()
                if (t in fromMs..toMs) out += SkyHappening(HappeningKind.SolarEclipse, t, eclipse = e.type)
            }
        }
    }

    private val calendarTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mmxxx")

    private val compass = arrayOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")

    private fun showerName(s: Astro.Shower) = if (s == Astro.Shower.EtaAquariids) "Eta Aquariids" else s.name

    /** One English line for [e], for logs and the Raspberry Pi: "2026-12-14 02:30+05:30 Geminids meteor shower peak (moon 12% lit)". */
    fun describe(e: SkyHappening, zone: ZoneId): String {
        val time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(e.timeMs), zone).format(calendarTime)
        val what = when (e.kind) {
            HappeningKind.Shower -> "${showerName(e.shower!!)} meteor shower peak (moon ${Math.round(e.moonLit * 100)}% lit)"
            HappeningKind.FullMoon -> if (e.supermoon) "Full moon (supermoon)" else "Full moon"
            HappeningKind.NewMoon -> "New moon"
            HappeningKind.Conjunction -> {
                val names = if (e.other == null) "Moon near ${e.planet}" else "${e.planet} near ${e.other}"
                "$names, %.1f deg apart, %s sky, %s".format(java.util.Locale.ROOT, e.separationDeg, if (e.evening) "evening" else "morning", compass[(((e.az % 360 + 360) % 360 + 22.5) / 45).toInt() % 8])
            }
            HappeningKind.Opposition -> "${e.planet} at opposition"
            HappeningKind.LunarEclipse -> "${e.eclipse} lunar eclipse (greatest)"
            HappeningKind.SolarEclipse -> "${e.eclipse} solar eclipse (greatest here)"
        }
        return "$time $what"
    }

    /** The next 60 days as one [describe] line each. */
    fun calendar(fromMs: Long, lat: Double, lon: Double, zone: ZoneId, days: Int = 60) =
        events(fromMs, days, lat, lon, zone).joinToString("\n") { describe(it, zone) }
}

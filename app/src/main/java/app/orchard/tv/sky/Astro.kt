package app.orchard.tv.sky

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Small astronomy for the sky behind Home: the Sun, Moon, five planets and the brightest stars,
 * worked out on the TV with no network. Paul Schlyter's "How to compute planetary positions"
 * (low-precision Keplerian elements, the Moon's main perturbations), the same as the owner's
 * Raspberry Pi sky app, which was checked against PyEphem to about 0.1°: far inside what a
 * wallpaper needs. Angles in degrees; azimuth from north through east.
 */
object Astro {
    private fun r(x: Double) = x * PI / 180
    private fun d(x: Double) = x * 180 / PI
    private fun rev(x: Double) = ((x % 360) + 360) % 360

    /** Schlyter's day number: days since 2000 Jan 0.0 UT. */
    fun day(epochMs: Long) = epochMs / 86_400_000.0 + 2440587.5 - 2451543.5

    private fun obliquity(d: Double) = 23.4393 - 3.563e-7 * d

    private fun kepler(m: Double, e: Double): Double {
        var ea = m + d(e * sin(r(m)) * (1 + e * cos(r(m))))
        repeat(6) { ea -= (ea - d(e * sin(r(ea))) - m) / (1 - e * cos(r(ea))) }
        return ea
    }

    /** The Sun's ecliptic longitude, distance (AU) and mean longitude. */
    private fun sunEcliptic(d: Double): Triple<Double, Double, Double> {
        val w = 282.9404 + 4.70935e-5 * d
        val e = 0.016709 - 1.151e-9 * d
        val m = rev(356.0470 + 0.9856002585 * d)
        val ea = kepler(m, e)
        val x = cos(r(ea)) - e
        val y = sqrt(1 - e * e) * sin(r(ea))
        return Triple(rev(d(atan2(y, x)) + w), hypot(x, y), rev(w + m))
    }

    /** The Sun's ecliptic longitude at [epochMs]: where meteor showers' peaks are fixed. */
    fun solarLongitude(epochMs: Long) = sunEcliptic(day(epochMs)).first

    private fun eclipticToEquatorial(lon: Double, lat: Double, d: Double): Pair<Double, Double> {
        val ob = r(obliquity(d))
        val x = cos(r(lon)) * cos(r(lat))
        val y0 = sin(r(lon)) * cos(r(lat))
        val z0 = sin(r(lat))
        val y = y0 * cos(ob) - z0 * sin(ob)
        val z = y0 * sin(ob) + z0 * cos(ob)
        return rev(d(atan2(y, x))) to d(atan2(z, hypot(x, y)))
    }

    enum class Planet(val mag: Double, internal val el: DoubleArray) {
        // N, rate; i, rate; w, rate; a, rate; e, rate; M, rate (per day).
        Mercury(-0.4, doubleArrayOf(48.3313, 3.24587e-5, 7.0047, 5.00e-8, 29.1241, 1.01444e-5, 0.387098, 0.0, 0.205635, 5.59e-10, 168.6562, 4.0923344368)),
        Venus(-4.2, doubleArrayOf(76.6799, 2.46590e-5, 3.3946, 2.75e-8, 54.8910, 1.38374e-5, 0.723330, 0.0, 0.006773, -1.302e-9, 48.0052, 1.6021302244)),
        Mars(0.5, doubleArrayOf(49.5574, 2.11081e-5, 1.8497, -1.78e-8, 286.5016, 2.92961e-5, 1.523688, 0.0, 0.093405, 2.516e-9, 18.6021, 0.5240207766)),
        Jupiter(-2.3, doubleArrayOf(100.4542, 2.76854e-5, 1.3030, -1.557e-7, 273.8777, 1.64505e-5, 5.20256, 0.0, 0.048498, 4.469e-9, 19.8950, 0.0830853001)),
        Saturn(0.7, doubleArrayOf(113.6634, 2.38980e-5, 2.4886, -1.081e-7, 339.3939, 2.97661e-5, 9.55475, 0.0, 0.055546, -9.499e-9, 316.9670, 0.0334442282)),
    }

    /** Geocentric ecliptic longitude and latitude of [p]. */
    private fun planetEcliptic(p: Planet, d: Double): Pair<Double, Double> {
        val v = DoubleArray(6) { p.el[it * 2] + p.el[it * 2 + 1] * d }
        val (n, i, w, a, e) = listOf(v[0], v[1], v[2], v[3], v[4])
        val ea = kepler(rev(v[5]), e)
        val xv = a * (cos(r(ea)) - e)
        val yv = a * sqrt(1 - e * e) * sin(r(ea))
        val nu = d(atan2(yv, xv))
        val dist = hypot(xv, yv)
        val nr = r(n); val ir = r(i); val vw = r(nu + w)
        val x = dist * (cos(nr) * cos(vw) - sin(nr) * sin(vw) * cos(ir))
        val y = dist * (sin(nr) * cos(vw) + cos(nr) * sin(vw) * cos(ir))
        val z = dist * sin(vw) * sin(ir)
        val (slon, sr, _) = sunEcliptic(d)
        val gx = x + sr * cos(r(slon))
        val gy = y + sr * sin(r(slon))
        return d(atan2(gy, gx)) to d(atan2(z, hypot(gx, gy)))
    }

    /** Geocentric RA and Dec of [p]. */
    private fun planetRaDec(p: Planet, d: Double): Pair<Double, Double> {
        val (lon, lat) = planetEcliptic(p, d)
        return eclipticToEquatorial(lon, lat, d)
    }

    class MoonState(val ra: Double, val dec: Double, val earthRadii: Double, val lit: Double, val waxing: Boolean, val lonDiff: Double)

    private fun moon(d: Double): MoonState {
        val n = 125.1228 - 0.0529538083 * d
        val i = 5.1454
        val w = 318.0634 + 0.1643573223 * d
        val a = 60.2666
        val e = 0.054900
        val m = rev(115.3654 + 13.0649929509 * d)
        val ea = kepler(m, e)
        val xv = a * (cos(r(ea)) - e)
        val yv = a * sqrt(1 - e * e) * sin(r(ea))
        val nu = d(atan2(yv, xv))
        var dist = hypot(xv, yv)
        val nr = r(n); val ir = r(i); val vw = r(nu + w)
        val xh = dist * (cos(nr) * cos(vw) - sin(nr) * sin(vw) * cos(ir))
        val yh = dist * (sin(nr) * cos(vw) + cos(nr) * sin(vw) * cos(ir))
        val zh = dist * sin(vw) * sin(ir)
        var lon = d(atan2(yh, xh))
        var lat = d(atan2(zh, hypot(xh, yh)))
        val (slon, _, ls) = sunEcliptic(d)
        val ms = rev(356.0470 + 0.9856002585 * d)
        val lm = rev(n + w + m)
        val dm = rev(lm - ls)
        val f = rev(lm - n)
        fun s(x: Double) = sin(r(x))
        lon += -1.274 * s(m - 2 * dm) + 0.658 * s(2 * dm) - 0.186 * s(ms) - 0.059 * s(2 * m - 2 * dm) -
            0.057 * s(m - 2 * dm + ms) + 0.053 * s(m + 2 * dm) + 0.046 * s(2 * dm - ms) +
            0.041 * s(m - ms) - 0.035 * s(dm) - 0.031 * s(m + ms) - 0.015 * s(2 * f - 2 * dm) +
            0.011 * s(m - 4 * dm)
        lat += -0.173 * s(f - 2 * dm) - 0.055 * s(m - f - 2 * dm) - 0.046 * s(m + f - 2 * dm) +
            0.033 * s(f + 2 * dm) + 0.017 * s(2 * m + f)
        dist += -0.58 * cos(r(m - 2 * dm)) - 0.46 * cos(r(2 * dm))
        val (ra, dec) = eclipticToEquatorial(lon, lat, d)
        val elong = d(acos(cos(r(lon - slon)) * cos(r(lat))))
        return MoonState(ra, dec, dist, (1 - cos(r(elong))) / 2, rev(lon - slon) < 180, rev(lon - slon))
    }

    private fun siderealDeg(epochMs: Long, lon: Double): Double {
        val jd = epochMs / 86_400_000.0 + 2440587.5
        return rev(280.46061837 + 360.98564736629 * (jd - 2451545.0) + lon)
    }

    /** Altitude and azimuth of RA/Dec [ra] (degrees) and [dec] from [lat], [lon]. */
    fun altAz(ra: Double, dec: Double, epochMs: Long, lat: Double, lon: Double): Pair<Double, Double> {
        val h = r(siderealDeg(epochMs, lon) - ra)
        val de = r(dec); val la = r(lat)
        val sa = (sin(la) * sin(de) + cos(la) * cos(de) * cos(h)).coerceIn(-1.0, 1.0)
        val alt = d(asin(sa))
        val az = rev(d(atan2(-sin(h) * cos(de), cos(la) * sin(de) - sin(la) * cos(de) * cos(h))))
        return alt to az
    }

    /** Refraction to add near the horizon (Saemundsson): the Sun rises on time. */
    private fun refract(alt: Double): Double {
        val a = maxOf(alt, -1.5)
        return 1.02 / tan(r(a + 10.3 / (a + 5.11))) / 60
    }

    /** Altitude, azimuth and hour angle (negative before noon) of the Sun. */
    class SunPos(val alt: Double, val az: Double, val hourAngle: Double)

    fun sun(epochMs: Long, lat: Double, lon: Double): SunPos {
        val d = day(epochMs)
        val (ra, dec) = eclipticToEquatorial(sunEcliptic(d).first, 0.0, d)
        val (alt, az) = altAz(ra, dec, epochMs, lat, lon)
        val ha = rev(siderealDeg(epochMs, lon) - ra).let { if (it > 180) it - 360 else it }
        return SunPos(alt + refract(alt), az, ha)
    }

    /**
     * The next sunrise ([rising]) or sunset after [fromMs], to the second; null if there is none in
     * the next 26 hours (polar day or night). The Sun's centre 0.27° under the horizon as seen, with
     * refraction ([sun] has it): its upper edge on the horizon, as almanacs give it.
     */
    fun nextSun(fromMs: Long, lat: Double, lon: Double, rising: Boolean): Long? {
        fun f(t: Long) = sun(t, lat, lon).alt + 0.27
        val step = 10 * 60_000L
        var t = fromMs
        var prev = f(t)
        while (t < fromMs + 26 * 3_600_000L) {
            val next = f(t + step)
            if (if (rising) prev < 0 && next >= 0 else prev >= 0 && next < 0) {
                var lo = t
                var hi = t + step
                while (hi - lo > 1000) {
                    val mid = (lo + hi) / 2
                    if ((f(mid) < 0) == rising) lo = mid else hi = mid
                }
                return hi
            }
            prev = next
            t += step
        }
        return null
    }

    class Body(val alt: Double, val az: Double)
    class MoonPos(val alt: Double, val az: Double, val lit: Double, val waxing: Boolean)

    fun moon(epochMs: Long, lat: Double, lon: Double): MoonPos {
        val m = moon(day(epochMs))
        val (alt0, az) = altAz(m.ra, m.dec, epochMs, lat, lon)
        // Seen from the ground, not the Earth's centre: up to a degree lower.
        val alt = alt0 - d(asin(1 / m.earthRadii)) * cos(r(alt0))
        return MoonPos(alt + refract(alt), az, m.lit, m.waxing)
    }

    fun planet(p: Planet, epochMs: Long, lat: Double, lon: Double): Body {
        val (ra, dec) = planetRaDec(p, day(epochMs))
        val (alt, az) = altAz(ra, dec, epochMs, lat, lon)
        return Body(alt + refract(alt), az)
    }

    /** A bright star: right ascension in hours, declination in degrees, magnitude. */
    class Star(val raHours: Double, val dec: Double, val mag: Double)

    /**
     * The sky's brightest stars, with Orion's belt and sword, the Pleiades, the Plough, Cassiopeia
     * and the Square of Pegasus filled in so they read as themselves (J2000, Yale Bright Star
     * Catalogue values).
     */
    val stars = listOf(
        Star(6.752, -16.716, -1.46), Star(6.399, -52.696, -0.74), Star(14.261, 19.182, -0.05), Star(14.660, -60.834, -0.27),
        Star(18.616, 38.784, 0.03), Star(5.278, 45.998, 0.08), Star(5.242, -8.202, 0.13), Star(7.655, 5.225, 0.34),
        Star(1.629, -57.237, 0.46), Star(5.919, 7.407, 0.50), Star(14.064, -60.373, 0.61), Star(19.846, 8.868, 0.76),
        Star(12.443, -63.099, 0.77), Star(4.599, 16.509, 0.86), Star(16.490, -26.432, 0.96), Star(13.420, -11.161, 0.97),
        Star(7.755, 28.026, 1.14), Star(22.961, -29.622, 1.16), Star(20.690, 45.280, 1.25), Star(12.795, -59.689, 1.25),
        Star(10.139, 11.967, 1.35), Star(6.977, -28.972, 1.50), Star(7.577, 31.888, 1.58), Star(12.519, -57.113, 1.63),
        Star(17.560, -37.104, 1.62), Star(5.419, 6.350, 1.64), Star(5.438, 28.608, 1.65), Star(9.220, -69.717, 1.67),
        Star(5.604, -1.202, 1.69), Star(22.137, -46.961, 1.73), Star(5.679, -1.943, 1.77), Star(12.900, 55.960, 1.77),
        Star(11.062, 61.751, 1.79), Star(3.405, 49.861, 1.79), Star(7.140, -26.393, 1.83), Star(17.622, -42.998, 1.86),
        Star(18.403, -34.385, 1.85), Star(8.375, -59.510, 1.86), Star(13.792, 49.313, 1.86), Star(5.992, 44.948, 1.90),
        Star(16.811, -69.028, 1.91), Star(6.629, 16.399, 1.93), Star(20.427, -56.735, 1.94), Star(6.378, -17.956, 1.98),
        Star(9.460, -8.659, 1.98), Star(2.530, 89.264, 1.98), Star(2.120, 23.462, 2.00), Star(0.727, -17.987, 2.04),
        Star(18.921, -26.297, 2.05), Star(5.533, -0.299, 2.23), Star(5.796, -9.670, 2.06), Star(13.399, 54.925, 2.23),
        Star(0.140, 29.090, 2.06), Star(1.162, 35.621, 2.05), Star(14.845, 74.155, 2.08), Star(11.818, 14.572, 2.14),
        Star(3.136, 40.956, 2.10), Star(11.031, 56.383, 2.37), Star(11.897, 53.695, 2.44), Star(12.257, 57.033, 3.31),
        Star(0.675, 56.537, 2.24), Star(0.153, 59.150, 2.28), Star(0.945, 60.717, 2.47), Star(1.430, 60.235, 2.68),
        Star(21.736, 9.875, 2.39), Star(23.079, 15.205, 2.49), Star(23.063, 28.083, 2.42), Star(0.220, 15.184, 2.83),
        Star(5.585, 9.934, 3.39), Star(5.590, -5.910, 2.77), Star(3.791, 24.105, 2.87), Star(3.819, 24.053, 3.62),
        Star(3.748, 24.113, 3.70), Star(3.763, 24.368, 3.87), Star(3.772, 23.948, 4.18), Star(3.754, 24.467, 4.30),
    )

    /** A yearly meteor shower: its peak by the Sun's longitude, radiant, and best hourly rate. */
    enum class Shower(val peakSolarLon: Double, val raDeg: Double, val dec: Double, val zhr: Int) {
        Quadrantids(283.15, 230.0, 49.0, 110),
        Lyrids(32.32, 271.0, 34.0, 18),
        EtaAquariids(45.5, 338.0, -1.0, 50),
        Perseids(140.0, 48.0, 58.0, 100),
        Orionids(208.0, 95.0, 16.0, 20),
        Leonids(235.27, 152.0, 22.0, 15),
        Geminids(262.2, 112.0, 33.0, 150),
        Ursids(270.7, 217.0, 76.0, 10),
    }

    /** The peak of [shower] nearest [epochMs] (within half a year either way). */
    fun peakNear(shower: Shower, epochMs: Long): Long {
        var t = epochMs.toDouble()
        repeat(4) {
            val diff = ((shower.peakSolarLon - solarLongitude(t.toLong()) + 540) % 360) - 180
            t += diff / 0.98564736 * 86_400_000.0
        }
        return t.toLong()
    }

    /** Geocentric RA and Dec (degrees) of the Sun at [epochMs]. */
    fun sunRaDec(epochMs: Long): Pair<Double, Double> {
        val d = day(epochMs)
        return eclipticToEquatorial(sunEcliptic(d).first, 0.0, d)
    }

    /** Geocentric RA and Dec (degrees) of the Moon at [epochMs]. */
    fun moonRaDec(epochMs: Long): Pair<Double, Double> = moon(day(epochMs)).let { it.ra to it.dec }

    /** Geocentric RA and Dec (degrees) of [p] at [epochMs]. */
    fun planetRaDec(p: Planet, epochMs: Long): Pair<Double, Double> = planetRaDec(p, day(epochMs))

    /** The Moon's ecliptic longitude minus the Sun's, 0-360: 0 at new moon, 180 at full. */
    fun moonElongation(epochMs: Long): Double = moon(day(epochMs)).lonDiff

    /** The Moon's distance from the Earth's centre, in Earth radii (60.27 on average). */
    fun moonDistance(epochMs: Long): Double = moon(day(epochMs)).earthRadii

    /** [p]'s ecliptic longitude minus the Sun's, 0-360: 180 at opposition. */
    fun planetElongation(p: Planet, epochMs: Long): Double {
        val d = day(epochMs)
        return rev(planetEcliptic(p, d).first - sunEcliptic(d).first)
    }

    /** The angle between two RA/Dec directions, degrees. */
    fun angle(ra1: Double, dec1: Double, ra2: Double, dec2: Double): Double {
        val c = sin(r(dec1)) * sin(r(dec2)) + cos(r(dec1)) * cos(r(dec2)) * cos(r(ra1 - ra2))
        return d(acos(c.coerceIn(-1.0, 1.0)))
    }

    /** How far apart two directions are, in degrees (0-180). */
    fun separation(az1: Double, az2: Double) = abs(((az1 - az2 + 540) % 360) - 180)
}

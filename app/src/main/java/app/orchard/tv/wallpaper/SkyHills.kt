package app.orchard.tv.wallpaper

import app.orchard.tv.sky.Astro
import app.orchard.tv.sky.SkyPlace
import java.util.TimeZone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The colours and light of one layered-hills picture ([Gradients] draws it). */
internal class HillsLook(
    val sky: IntArray,
    val sunX: Float,
    val sunY: Float,
    val glow: Int,
    val glowA: Float,
    val layers: List<Pair<Int, Int>>,
    /** What is in the sky at night, drawn behind the hills; null for the fixed pictures. */
    val night: NightSky? = null,
)

/**
 * Stars, planets, the Moon and meteors, placed in fractions of the picture: x across, y down, a
 * radius in fractions of its height. [moon]'s [MoonDisc.lightDeg] is the direction its light comes
 * from in the picture (0 = from the right, 90 = from below).
 */
internal class NightSky(val dots: List<Dot>, val moon: MoonDisc?, val meteors: List<Streak>, val labels: List<Label> = emptyList())
internal class Dot(val x: Float, val y: Float, val r: Float, val color: Int, val alpha: Float, val halo: Boolean)
internal class MoonDisc(val x: Float, val y: Float, val r: Float, val lit: Double, val lightDeg: Float, val alpha: Float)
internal class Streak(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val alpha: Float)

/** A faint name under something in the sky: its top centre at [x], [y]. */
internal class Label(val x: Float, val y: Float, val text: String, val alpha: Float)

/** The names the sky's labels use, in the TV's language (Wallpapers sets them; the picture has no Context). */
internal class SkyNames(val planet: (Astro.Planet) -> String, val moon: String, val shower: (Astro.Shower) -> String)

/**
 * "Hills, Through the Day": the layered hills in the light of the real sky. Where the sun is comes
 * from the time and the place (the weather's city; else a point on the time zone's meridian), and
 * the looks blend by its height, with their own set for the morning and the evening. The glow
 * follows the sun across the picture. Drawn again in [SLOT_MINUTES] steps, while Home shows it.
 */
internal object SkyHills {
    const val SLOT_MINUTES = 15

    /** A time to show instead of now (ConfigReceiver's sky_at, to preview the day); null for now. */
    @Volatile var pinnedMs: Long? = null

    /** The time the sky is drawn for. */
    fun now() = pinnedMs ?: System.currentTimeMillis()

    /** Where the sky is for, latitude and longitude in degrees; null to go by the time zone. */
    var locate: () -> Pair<Double, Double>? = { null }

    /**
     * What is in the sky right now goes there with its name under it, rather than in a line of text
     * (the owner, 2026-12-08). Null: no names (tests, and before Wallpapers starts).
     */
    @Volatile var names: SkyNames? = null

    /** Personalize's "Names in the sky" (AerialSettings.skyNames): off, the sky is drawn without them. */
    @Volatile var namesOn = true

    private fun c(vararg v: Long) = v.map { it.toInt() }.toIntArray()
    private fun l(vararg v: Pair<Long, Long>) = v.map { it.first.toInt() to it.second.toInt() }

    val NIGHT = HillsLook(c(0xFF04081C, 0xFF14285A, 0xFF2F4D86), 0.62f, 0.58f, 0xFF78AAFF.toInt(), 0.35f, l(
        0xFF1F3566 to 0xFF253C70, 0xFF162851 to 0xFF182B55, 0xFF0D1B3A to 0xFF0B1733, 0xFF050C1F to 0xFF040917,
    ))
    val DAWN = HillsLook(c(0xFF7B8FD6, 0xFFE9B7C9, 0xFFFFD9B8), 0.7f, 0.6f, 0xFFFFD6AA.toInt(), 0.7f, l(
        0xFFB7A3D8 to 0xFFC9B2D9, 0xFF8F7FC4 to 0xFFA38FC8, 0xFF6A5AA8 to 0xFF7B66AE, 0xFF433878 to 0xFF3A2F66,
    ))
    val MIST = HillsLook(c(0xFFA9C9D8, 0xFFDBE8E3, 0xFFF3EFE2), 0.3f, 0.55f, 0xFFFFFAEB.toInt(), 0.7f, l(
        0xFFA8C2BB to 0xFFB9D0C6, 0xFF7EA79F to 0xFF8FB3A7, 0xFF4F8178 to 0xFF5D8B7D, 0xFF2A5249 to 0xFF24463D,
    ))
    val NOON = HillsLook(c(0xFF3F7FD0, 0xFF8DBDE8, 0xFFD8EAF2), 0.5f, 0.2f, 0xFFFFFFF0.toInt(), 0.5f, l(
        0xFF9CC3A0 to 0xFFADCDA8, 0xFF6FA481 to 0xFF7DAE88, 0xFF457F63 to 0xFF4F8768, 0xFF22523F to 0xFF1D4636,
    ))
    val GOLDEN = HillsLook(c(0xFF4A6FB5, 0xFFE8B98A, 0xFFFFD49A), 0.75f, 0.45f, 0xFFFFD08A.toInt(), 0.75f, l(
        0xFFC9A27E to 0xFFD2AE86, 0xFF9E7A68 to 0xFFA8836E, 0xFF6B5260 to 0xFF725864, 0xFF3A2C42 to 0xFF31243A,
    ))
    val DUSK = HillsLook(c(0xFF16244F, 0xFFC25B6B, 0xFFF59B5B), 0.35f, 0.62f, 0xFFFFA05A.toInt(), 0.65f, l(
        0xFF7D3F63 to 0xFF8A4762, 0xFF552D5A to 0xFF5B2F55, 0xFF33204A to 0xFF2C1C40, 0xFF170F2A to 0xFF120B20,
    ))

    /** Sun height in degrees each look stands at, rising. */
    private val morning = listOf(-12.0 to NIGHT, -2.0 to DAWN, 8.0 to MIST, 30.0 to NOON)
    private val evening = listOf(-12.0 to NIGHT, -1.0 to DUSK, 10.0 to GOLDEN, 30.0 to NOON)

    /** The 15-minute step [epochMs] is in; a new one draws the picture again. */
    fun slot(epochMs: Long) = epochMs / (SLOT_MINUTES * 60_000L)

    /** The look at [epochMs]: in the middle of its [slot], so a whole step shows one picture. */
    fun lookNow(epochMs: Long = now()): HillsLook {
        val mid = slot(epochMs) * SLOT_MINUTES * 60_000L + SLOT_MINUTES * 30_000L
        val (lat, lon) = place(mid)
        return lookAt(mid, lat, lon)
    }

    /** Where the sky is for: the exact place set with sky_place, else the weather's, else 20° N on the time zone's meridian. */
    fun place(epochMs: Long = System.currentTimeMillis()): Pair<Double, Double> =
        SkyPlace.override ?: locate() ?: (20.0 to TimeZone.getDefault().getOffset(epochMs) / 3_600_000.0 * 15)

    fun lookAt(epochMs: Long, lat: Double, lon: Double): HillsLook {
        val sun = Astro.sun(epochMs, lat, lon)
        val keys = if (sun.hourAngle < 0) morning else evening
        val e = sun.alt
        val i = keys.indexOfLast { it.first <= e }
        val look = when {
            i < 0 -> keys.first().second
            i == keys.lastIndex -> keys.last().second
            else -> {
                val (e0, a) = keys[i]
                val (e1, b) = keys[i + 1]
                lerp(a, b, ((e - e0) / (e1 - e0)).toFloat())
            }
        }
        val moon = Astro.moon(epochMs, lat, lon)
        // The glow where the sun is, from 4° under the horizon; below 12° the Moon's, if it is up.
        val day = ((e + 12) / 8).coerceIn(0.0, 1.0).toFloat()
        val sunX = x(sun.az).coerceIn(0.08f, 0.92f)
        val sunY = (0.62 - e / 90 * 0.6).coerceIn(0.15, 0.7).toFloat()
        val moonGlows = moon.alt > 2 && x(moon.az, moon.alt) in 0f..1f
        val nightX = if (moonGlows) x(moon.az, moon.alt) else look.sunX
        val nightY = if (moonGlows) y(moon.alt) else look.sunY
        val glowA = if (moonGlows) mix(look.glowA * (0.35f + 0.65f * moon.lit.toFloat()), look.glowA, day) else look.glowA
        return HillsLook(
            look.sky, mix(nightX, sunX, day), mix(nightY, sunY, day), look.glow, glowA, look.layers,
            nightSky(epochMs, lat, lon, sun, moon),
        )
    }

    /** Across the picture: east at the left edge, south in the middle, west at the right. */
    private fun x(az: Double) = ((((az % 360) + 360) % 360 - 90) / 180).toFloat()

    /**
     * Whether something [alt]° up at [az] is drawn in the picture: a planet or the Moon, placed as
     * [nightSky] places them (high in the north, mirrored over the head). Not whether the hills hide it.
     */
    fun inPicture(az: Double, alt: Double): Boolean = alt >= 0 && seen(x(az, alt), alt)

    /**
     * Where the lines of Home's clock stand, in fractions of the screen, four numbers a line (left,
     * top, right, bottom): the sky's names keep out of them. Null until Home has laid the clock out.
     */
    @Volatile var keepClear: FloatArray? = null

    /** The boxes in [keepClear], one per line. */
    fun clearBoxes(): List<FloatArray> = keepClear?.toList()?.chunked(4)?.filter { it.size == 4 }?.map { it.toFloatArray() }.orEmpty()

    /** A name whose top centre is at [x], [y] (fractions) would sit on the clock's text. */
    private fun onClock(x: Float, y: Float) =
        clearBoxes().any { b -> x in b[0] - 0.04f..b[2] + 0.04f && y in b[1] - 0.03f..b[3] }

    /**
     * Whether a planet [alt]° up at [az] is drawn in the picture with its name: in it, and its name
     * not on the clock's lines (Gradients leaves such a name out). One that is not goes in words.
     */
    fun named(az: Double, alt: Double): Boolean =
        namesOn && inPicture(az, alt) && x(az, alt).let { px -> !onClock(px.coerceIn(0f, 1f), y(alt) + 0.026f) }

    /**
     * Across the picture for something [alt] up: high in the north it is drawn as if seen over the
     * top of the head (mirrored to the south), so a Moon near the zenith is not lost behind us.
     */
    private fun x(az: Double, alt: Double): Float {
        val north = az < 90 || az > 270
        return x(if (north && alt >= HIGH) ((180 - az) % 360 + 360) % 360 else az)
    }

    /**
     * Down the picture: the horizon half-way, 40° up a third of the way to the top, and from there
     * squeezed so the zenith is just under the top edge (the Moon high overhead stays in the sky).
     */
    private fun y(alt: Double): Float = if (alt <= 40) {
        (HORIZON - alt / 60 * (HORIZON - 0.04)).toFloat()
    } else {
        val at40 = HORIZON - 40.0 / 60 * (HORIZON - 0.04)
        (at40 - (alt - 40) / 50 * (at40 - 0.05)).toFloat()
    }

    private const val HIGH = 45.0

    private const val HORIZON = 0.5
    private const val ASPECT = 16f / 9f

    private fun seen(x: Float, alt: Double) = x in -0.02f..1.02f && alt in -3.0..90.0

    /** Null while the sky is too light for anything in it but the Moon, and the Moon is down. */
    private fun nightSky(epochMs: Long, lat: Double, lon: Double, sun: Astro.SunPos, moon: Astro.MoonPos): NightSky? {
        // Stars from 3° below the horizon, all of them out by 15°; the bright planets sooner.
        val dark = ((-sun.alt - 3) / 12).coerceIn(0.0, 1.0).toFloat()
        val dusk = ((-sun.alt - 1) / 7).coerceIn(0.0, 1.0).toFloat()
        val dots = ArrayList<Dot>()
        val labels = ArrayList<Label>()
        val names = names?.takeIf { namesOn }
        if (dark > 0f) for (st in Astro.stars) {
            val (alt, az) = Astro.altAz(st.raHours * 15, st.dec, epochMs, lat, lon)
            val px = x(az, alt)
            if (!seen(px, alt) || alt < 0) continue
            // Fainter low down, through more air.
            val haze = (alt / 12).coerceIn(0.3, 1.0).toFloat()
            val a = (0.95 - (st.mag + 1.5) * 0.12).coerceIn(0.22, 0.95).toFloat() * dark * haze
            val r = (0.0031 - st.mag * 0.00035).coerceIn(0.0014, 0.0042).toFloat()
            dots += Dot(px, y(alt), r, 0xFFF4F6FF.toInt(), a, false)
        }
        if (dusk > 0f) for (p in Astro.Planet.entries) {
            val b = Astro.planet(p, epochMs, lat, lon)
            val px = x(b.az, b.alt)
            if (!seen(px, b.alt) || b.alt < 0) continue
            val bright = p == Astro.Planet.Venus || p == Astro.Planet.Jupiter
            // Venus and Jupiter in twilight already; the others with the stars.
            val a = (if (bright) dusk else dark) * (b.alt / 8).coerceIn(0.4, 1.0).toFloat()
            if (a <= 0f) continue
            val color = when (p) {
                Astro.Planet.Mars -> 0xFFFFB48C
                Astro.Planet.Saturn -> 0xFFF3E2B0
                Astro.Planet.Jupiter -> 0xFFFFF4DC
                Astro.Planet.Venus -> 0xFFFFFDF0
                Astro.Planet.Mercury -> 0xFFE8E2D8
            }.toInt()
            dots += Dot(px, y(b.alt), if (bright) 0.006f else 0.0045f, color, a, true)
            if (names != null) labels += Label(px, y(b.alt) + 0.026f, names.planet(p), a * LABEL_ALPHA)
        }
        val moonDisc = if (moon.alt > -1 && x(moon.az, moon.alt) in -0.03f..1.03f) {
            // The light from where the Sun is in the picture (projected past the edges if need be).
            val mx = x(moon.az, moon.alt); val my = y(moon.alt)
            val sx = x(sun.az); val sy = y(sun.alt)
            // In pixels: across is 16/9 of down, as for the meteors.
            val light = Math.toDegrees(atan2((sy - my).toDouble(), ((sx - mx) * ASPECT).toDouble())).toFloat()
            // Pale by day, full at night.
            MoonDisc(mx, my, 0.024f, moon.lit, light, 0.45f + 0.55f * dusk)
        } else null
        // The Moon named from dusk: by day it is plain enough what it is.
        if (moonDisc != null && names != null && dusk > 0f && moon.alt > 0) {
            labels += Label(moonDisc.x, moonDisc.y + moonDisc.r + 0.02f, names.moon, moonDisc.alpha * dusk * LABEL_ALPHA)
        }
        val shower = if (dark > 0.6f) showerNow(epochMs) else null
        val meteors = if (shower != null) meteors(shower, epochMs, lat, lon) else emptyList()
        // The shower's name where its meteors come from, while that is up.
        if (shower != null && names != null) {
            val (alt, az) = Astro.altAz(shower.raDeg, shower.dec, epochMs, lat, lon)
            // Placed as the stars around it are (high in the north, mirrored over the head).
            val rx = x(az, alt)
            if (alt > 5 && rx in 0.04f..0.96f) labels += Label(rx, y(alt), names.shower(shower), dark * LABEL_ALPHA)
        }
        if (dots.isEmpty() && moonDisc == null && meteors.isEmpty()) return null
        return NightSky(dots, moonDisc, meteors, labels)
    }

    /** How strong a name is against what it names: faint, there for whoever looks. */
    private const val LABEL_ALPHA = 0.6f

    /** The shower whose peak is within 30 hours of [epochMs], if any. */
    private fun showerNow(epochMs: Long) =
        Astro.Shower.entries.firstOrNull { kotlin.math.abs(Astro.peakNear(it, epochMs) - epochMs) < 30 * 3_600_000L }

    /** The shower's name is drawn at its radiant now: whether [nightSky] at [epochMs] does (for the line under the clock). */
    fun showerShown(epochMs: Long, lat: Double, lon: Double): Astro.Shower? {
        if (!namesOn) return null
        val sun = Astro.sun(epochMs, lat, lon)
        if ((-sun.alt - 3) / 12 <= 0.6) return null
        val shower = showerNow(epochMs) ?: return null
        val (alt, az) = Astro.altAz(shower.raDeg, shower.dec, epochMs, lat, lon)
        val rx = x(az, alt)
        return shower.takeIf { alt > 5 && rx in 0.04f..0.96f && !onClock(rx, y(alt)) }
    }

    /**
     * On a shower's peak night, three meteors frozen mid-flight, each pointing away from the
     * radiant, as the real ones do. Where they are is fixed for the night, so redrawing every 15
     * minutes does not make them jump about.
     */
    private fun meteors(shower: Astro.Shower, epochMs: Long, lat: Double, lon: Double): List<Streak> {
        val (alt, az) = Astro.altAz(shower.raDeg, shower.dec, epochMs, lat, lon)
        val rx = x(az); val ry = y(alt)
        var seed = (Astro.peakNear(shower, epochMs) / 86_400_000L) * 7919 + shower.ordinal
        fun rnd(): Float { seed = (seed * 16807) % 2147483647; return (seed and 0xFFFF) / 65535f }
        return List(3) {
            val px = 0.12f + rnd() * 0.76f
            val py = 0.07f + rnd() * 0.3f
            // In heights, so the direction holds on a 16:9 picture.
            val dx = (px - rx) * ASPECT; val dy = py - ry
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(0.001f)
            val l = 0.08f + rnd() * 0.08f
            Streak(px, py, px + dx / len * l / ASPECT, py + dy / len * l, 0.55f + rnd() * 0.35f)
        }
    }

    class Sun(val elevation: Double, val hourAngle: Double)

    /** The Sun's height (with refraction) and hour angle (negative before noon), in degrees. */
    fun sun(epochMs: Long, lat: Double, lon: Double): Sun = Astro.sun(epochMs, lat, lon).let { Sun(it.alt, it.hourAngle) }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = channel((a shr s) and 0xFF, (b shr s) and 0xFF, t)
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun channel(a: Int, b: Int, t: Float) = (a + (b - a) * t).toInt().coerceIn(0, 255)

    fun lerp(a: HillsLook, b: HillsLook, t: Float) = HillsLook(
        IntArray(a.sky.size) { mix(a.sky[it], b.sky[it], t) },
        mix(a.sunX, b.sunX, t), mix(a.sunY, b.sunY, t),
        mix(a.glow, b.glow, t), mix(a.glowA, b.glowA, t),
        a.layers.zip(b.layers) { x, y -> mix(x.first, y.first, t) to mix(x.second, y.second, t) },
    )
}

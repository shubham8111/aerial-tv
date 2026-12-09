package app.orchard.tv.wallpaper

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.asAndroidPath
import androidx.core.graphics.createBitmap
import kotlin.math.sin

/**
 * Aerial's own wallpapers, in the manner of the Mac's: layered hills, dunes in side light, a sea
 * at the horizon, Big Sur's stacked colour bands, and soft fields of light. They are drawn on the
 * TV at its real resolution rather than shipped as pictures, so they cost nothing to install and
 * stay sharp on a 4K UI. Apple's own wallpapers cannot ship in an MIT app; these are original.
 *
 * Every shape is laid out on fractions of the picture, so a thumbnail and the full picture match.
 */
class GradientPreset(
    val key: String,
    val nameZh: String,
    val nameEn: String,
    internal val draw: Canvas.(w: Float, h: Float) -> Unit,
)

object Gradients {
    /** The key of "Hills, Through the Day", whose picture changes with the time. */
    const val SKY_HILLS = "hills_sky"

    val presets = listOf(
        GradientPreset("hills_dawn", "山丘 · 黎明", "Hills, Dawn") { w, h -> hills(w, h, SkyHills.DAWN) },
        GradientPreset("hills_dusk", "山丘 · 暮色", "Hills, Dusk") { w, h -> hills(w, h, SkyHills.DUSK) },
        GradientPreset("hills_mist", "山丘 · 晨雾", "Hills, Mist") { w, h -> hills(w, h, SkyHills.MIST) },
        GradientPreset("hills_night", "山丘 · 夜", "Hills, Night") { w, h -> hills(w, h, SkyHills.NIGHT) },
        // After the four (presets.first() is the stand-in picture). Follows the sky outside: SkyHills, drawn again every 15 minutes while Home shows it.
        GradientPreset(SKY_HILLS, "山丘 · 随时间", "Hills, Through the Day") { w, h -> hills(w, h, SkyHills.lookNow()) },
        GradientPreset("dunes_gold", "沙丘 · 金色", "Dunes, Gold") { w, h ->
            dunes(w, h, sky(0xFF4F7FBF, 0xFFA7C3DD, 0xFFF5D3A0), 0.8f, 0.45f, 0xFFFFE6B4, 0.5f, listOf(
                0xFFF3C58A to 0xFFE7A96A, 0xFFEEB06C to 0xFFD98E4F, 0xFFE39A52 to 0xFFC9733A, 0xFFD4843F to 0xFFB25D2B,
            ), listOf(0x73A05028, 0x808C411E, 0x8C783419, 0x99642814))
        },
        GradientPreset("dunes_moon", "沙丘 · 月夜", "Dunes, Moonlight") { w, h ->
            dunes(w, h, sky(0xFF0B0F2E, 0xFF2B2F6B, 0xFF6C5A9E), 0.2f, 0.4f, 0xFFB4AAFF, 0.3f, listOf(
                0xFF6D63A8 to 0xFF5A4F93, 0xFF5A4F93 to 0xFF463C7C, 0xFF463C7C to 0xFF352C66, 0xFF352C66 to 0xFF251E4F,
            ), listOf(0x730A0828, 0x800A0828, 0x8C0A0828, 0x990A0828))
        },
        GradientPreset("sea_sunset", "海 · 日落", "Sea, Sunset") { w, h ->
            sea(w, h, sky(0xFF2A2F6E, 0xFFC75A7A, 0xFFFFB070), 0xFFFFAA6E, 0.6f, sky(0xFF6A3D6D, 0xFF2A1F48, 0xFF120C26), 0xFFFFF0D2, 0xFFFFC896)
        },
        GradientPreset("sea_clear", "海 · 晴空", "Sea, Clear Sky") { w, h ->
            sea(w, h, sky(0xFF2F6FD6, 0xFF78AEE8, 0xFFD9ECF7), 0xFFFFFFFF, 0.55f, sky(0xFF2D7FC2, 0xFF155A9A, 0xFF0A3566), 0xFFFFFFFA, 0xFFFFFFFF)
        },
        GradientPreset("waves_blue", "波浪 · 深蓝", "Waves, Blue") { w, h ->
            waves(w, h, 0xFF0A1A4A to 0xFF123A8A, listOf(
                0xFF1F5FD0 to 0xFF0D2F7A, 0xFF2E86E8 to 0xFF1446A8, 0xFF3FB2F0 to 0xFF1A64C4, 0xFF7FD3FF to 0xFF2B85DC,
            ))
        },
        GradientPreset("waves_coral", "波浪 · 珊瑚", "Waves, Coral") { w, h ->
            waves(w, h, 0xFF3A0F2E to 0xFF7A1F45, listOf(
                0xFFC23A6B to 0xFF7A1F4A, 0xFFEC5F6A to 0xFFB0334F, 0xFFFF8A5C to 0xFFD9534A, 0xFFFFC078 to 0xFFF08A52,
            ))
        },
        GradientPreset("waves_violet", "波浪 · 紫罗兰", "Waves, Violet") { w, h ->
            waves(w, h, 0xFF120A3A to 0xFF2A1670, listOf(
                0xFF5B3FD0 to 0xFF2C1A85, 0xFF8A5CF0 to 0xFF4F30B8, 0xFFC27BF5 to 0xFF7B45D8, 0xFFF2A6E8 to 0xFFB56AD8,
            ))
        },
        GradientPreset("glow_pink", "光晕 · 柔粉", "Glow, Pink") { w, h ->
            glows(w, h, 0xFFF6D6E0, listOf(
                Blob(0.2f, 0.3f, 0.35f, 0xFFFFB3C7), Blob(0.75f, 0.25f, 0.3f, 0xFFC9B6FF), Blob(0.55f, 0.85f, 0.4f, 0xFFFFD2A8), Blob(0.9f, 0.8f, 0.25f, 0xFFA8D8FF),
            ))
        },
        GradientPreset("aurora", "光晕 · 极光", "Glow, Aurora") { w, h ->
            glows(w, h, 0xFF071029, listOf(
                Blob(0.2f, 0.35f, 0.3f, 0xFF18C79B), Blob(0.65f, 0.2f, 0.35f, 0xFF5B3FD9), Blob(0.5f, 0.9f, 0.4f, 0xFF0E6FFF), Blob(0.95f, 0.6f, 0.2f, 0xFFC14BD8),
            ))
        },
        GradientPreset("glow_lime", "光晕 · 青柠", "Glow, Lime") { w, h ->
            glows(w, h, 0xFFE3F4EA, listOf(
                Blob(0.25f, 0.3f, 0.3f, 0xFF9EE6B8), Blob(0.75f, 0.3f, 0.3f, 0xFFBFE9FF), Blob(0.5f, 0.85f, 0.4f, 0xFFF2F0A0), Blob(0.05f, 0.85f, 0.25f, 0xFF7FD6C8),
            ))
        },
    )

    /**
     * The light fields Aerial shipped before these, so a wallpaper chosen then still resolves: each
     * points at the new one closest in colour. "aurora" kept its key.
     */
    private val renamed = mapOf(
        "sunset" to "sea_sunset", "ocean" to "waves_blue", "violet" to "waves_violet", "forest" to "hills_mist",
        "dune" to "dunes_gold", "rose" to "glow_pink", "graphite" to "hills_night",
    )

    fun byKey(key: String) = presets.firstOrNull { it.key == (renamed[key] ?: key) }

    /** The key a stored choice resolves to today. */
    fun currentKey(key: String) = renamed[key] ?: key

    /** Stands for "Follow App" in the picker. */
    val autoThumb get() = byKey("hills_night")!!

    /** Renders a preset at [width]×[height], dithered so the long gradients do not band. */
    fun render(preset: GradientPreset, width: Int, height: Int): Bitmap {
        val out = createBitmap(width, height)
        Canvas(out).apply { preset.draw(this, width.toFloat(), height.toFloat()) }
        Images.dither(out)
        return out
    }

    // ---- the five kinds ----

    internal class Blob(val x: Float, val y: Float, val r: Float, val color: Long)

    private fun sky(vararg c: Long) = c.map { it.toInt() }.toIntArray()

    private fun paint(shader: Shader) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }

    private fun vertical(y0: Float, y1: Float, colors: IntArray) =
        LinearGradient(0f, y0, 0f, y1, colors, null, Shader.TileMode.CLAMP)

    private fun pair(p: Pair<Long, Long>) = intArrayOf(p.first.toInt(), p.second.toInt())

    private fun Canvas.glowAt(w: Float, h: Float, x: Float, y: Float, r: Float, color: Long, alpha: Float) {
        val c = color.toInt()
        val a = (alpha * 255).toInt() shl 24
        drawRect(0f, 0f, w, h, paint(RadialGradient(x, y, r, (c and 0xFFFFFF) or a, c and 0xFFFFFF, Shader.TileMode.CLAMP)))
    }

    /**
     * A ridge: three sines, seeded so each layer has its own, the same at every size. Closed down
     * to the bottom of the picture, or with [crestOnly] just the line along the top.
     */
    private fun ridge(w: Float, h: Float, base: Float, amp: Float, seed: Int, crestOnly: Boolean = false): Path {
        val wave = wave(seed)
        return Path().apply {
            val steps = 240
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val y = base + amp * wave(t)
                if (i == 0) {
                    if (crestOnly) moveTo(0f, y) else { moveTo(0f, h); lineTo(0f, y) }
                } else {
                    lineTo(t * w, y)
                }
            }
            if (!crestOnly) {
                lineTo(w, h)
                close()
            }
        }
    }

    /** A ridge's rise and fall across the picture ([t] 0 to 1), between -1 and 1. */
    private fun wave(seed: Int): (Float) -> Float {
        var s = seed.toLong()
        fun r(): Float { s = (s * 16807) % 2147483647; return s / 2147483647f }
        val ph = floatArrayOf(r() * 6, r() * 6, r() * 6)
        val f = floatArrayOf(1.3f + r(), 3 + r() * 2, 7 + r() * 3)
        return { t -> sin(t * f[0] + ph[0]) * 0.6f + sin(t * f[1] + ph[1]) * 0.28f + sin(t * f[2] + ph[2]) * 0.12f }
    }

    private const val HILL_SEED = 7
    private const val HILL_BASE = 0.45f
    private const val HILL_AMP = 0.09f

    private fun Canvas.hills(w: Float, h: Float, look: HillsLook) {
        drawRect(0f, 0f, w, h, paint(vertical(0f, h * 0.75f, look.sky)))
        glowAt(w, h, w * look.sunX, h * look.sunY, w * 0.45f, look.glow.toLong() and 0xFFFFFFFFL, look.glowA)
        // Behind the hills, which hide what is low down as real ones would.
        look.night?.let { nightSky(w, h, it) }
        look.layers.forEachIndexed { i, l ->
            val base = h * (HILL_BASE + i * 0.11f)
            drawPath(ridge(w, h, base, h * (HILL_AMP - i * 0.006f), HILL_SEED + i * 13), paint(vertical(base - h * 0.1f, h, intArrayOf(l.first, l.second))))
        }
    }

    private fun Canvas.nightSky(w: Float, h: Float, sky: NightSky) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (d in sky.dots) {
            val cx = d.x * w; val cy = d.y * h; val r = d.r * h
            if (d.halo) {
                val c = d.color and 0xFFFFFF
                p.shader = RadialGradient(cx, cy, r * 5, c or ((d.alpha * 90).toInt() shl 24), c, Shader.TileMode.CLAMP)
                drawCircle(cx, cy, r * 5, p)
                p.shader = null
            }
            p.color = (d.color and 0xFFFFFF) or ((d.alpha * 255).toInt() shl 24)
            drawCircle(cx, cy, r, p)
        }
        for (m in sky.meteors) {
            val x0 = m.x0 * w; val y0 = m.y0 * h; val x1 = m.x1 * w; val y1 = m.y1 * h
            // Faint where it started, brightest at the head.
            drawLine(x0, y0, x1, y1, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = h * 0.0022f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(x0, y0, x1, y1, 0x00FFFFFF, ((m.alpha * 255).toInt() shl 24) or 0xFFFFFF, Shader.TileMode.CLAMP)
            })
        }
        sky.moon?.let { m ->
            val cx = m.x * w; val cy = m.y * h; val r = m.r * h
            val glowA = (m.alpha * (0.12f + 0.3f * m.lit.toFloat()) * 255).toInt()
            p.shader = RadialGradient(cx, cy, r * 6, (glowA shl 24) or 0xE8EEFF, 0x00E8EEFF, Shader.TileMode.CLAMP)
            drawCircle(cx, cy, r * 6, p)
            p.shader = null
            // The dark part faintly, the lit part over it, turned to face the Sun.
            p.color = ((m.alpha * 40).toInt() shl 24) or 0xFFFFFF
            drawCircle(cx, cy, r, p)
            val phase = kotlin.math.acos((1 - 2 * m.lit).coerceIn(-1.0, 1.0)) / (2 * Math.PI)
            val lit = app.orchard.tv.ui.home.MoonPhase.litPath(phase, androidx.compose.ui.geometry.Offset(0f, 0f), r)
            save()
            translate(cx, cy)
            rotate(m.lightDeg)
            p.color = ((m.alpha * 255).toInt() shl 24) or 0xF4F1E8
            drawPath(lit.asAndroidPath(), p)
            restore()
        }
        // Not on a thumbnail, where they would be specks.
        if (h >= 360f) labels(w, h, sky.labels)
    }

    /** The face names in the sky are set in (Wallpapers sets Inter); the system's sans until then. */
    @Volatile var labelFace: Typeface? = null

    /**
     * The names under what is in the sky: small, white and faint, with a soft shadow so they hold
     * over the Moon's glow. One that would overlap another goes under it.
     */
    private fun Canvas.labels(w: Float, h: Float, labels: List<Label>) {
        if (labels.isEmpty()) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = labelFace ?: Typeface.SANS_SERIF
            textSize = h * 0.0165f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.04f
        }
        val line = p.textSize * 1.35f
        val taken = ArrayList<RectF>()
        // Home's clock: a name there would sit on its text.
        val clock = SkyHills.clearBoxes().map { RectF(it[0] * w, it[1] * h, it[2] * w, it[3] * h) }
        val edge = h * 0.02f
        for (l in labels.sortedBy { it.y }) {
            val half = p.measureText(l.text) / 2
            // Whole on the screen: moved in from the edge, still under what it names.
            val cx = (l.x * w).coerceIn(edge + half, w - edge - half)
            var top = l.y * h
            var box = RectF(cx - half, top, cx + half, top + line)
            while (taken.any { RectF.intersects(it, box) }) {
                top += line
                box = RectF(box.left, top, box.right, top + line)
            }
            if (clock.any { RectF.intersects(it, box) }) continue
            taken += box
            val a = (l.alpha.coerceIn(0f, 1f) * 255).toInt()
            p.color = (a shl 24) or 0xFFFFFF
            p.setShadowLayer(h * 0.004f, 0f, 0f, ((a * 0.5f).toInt() shl 24))
            drawText(l.text, box.centerX(), top + p.textSize, p)
        }
    }

    private fun Canvas.dunes(w: Float, h: Float, sky: IntArray, sunX: Float, sunY: Float, glow: Long, glowA: Float, lit: List<Pair<Long, Long>>, shade: List<Long>) {
        drawRect(0f, 0f, w, h, paint(vertical(0f, h * 0.6f, sky)))
        glowAt(w, h, w * sunX, h * sunY, w * 0.4f, glow, glowA)
        for (i in 0 until 4) {
            val base = h * (0.5f + i * 0.12f)
            // Long, low swells: a ridge line with less amplitude than a hill's.
            val dune = ridge(w, h, base, h * (0.06f - i * 0.008f), 41 + i * 17)
            drawPath(dune, paint(vertical(base - h * 0.08f, h, pair(lit[i]))))
            // Light from the sun's side, the far side falling into shadow: a sideways gradient
            // across the dune, so the turn from lit to shaded is soft, as on real sand.
            val c = shade[i].toInt()
            val fromX = if (sunX > 0.5f) w else 0f
            drawPath(dune, paint(LinearGradient(fromX, 0f, w - fromX, 0f,
                intArrayOf(c and 0xFFFFFF, c and 0xFFFFFF, c), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)))
            // A bright crest line where the light grazes the top.
            save()
            translate(0f, h * 0.004f)
            drawPath(ridge(w, h, base, h * (0.06f - i * 0.008f), 41 + i * 17, crestOnly = true), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = h * 0.003f
                color = 0x33FFFFFF
            })
            restore()
        }
    }

    private fun Canvas.sea(w: Float, h: Float, sky: IntArray, glow: Long, glowA: Float, water: IntArray, sun: Long, glint: Long) {
        val horizon = h * 0.58f
        drawRect(0f, 0f, w, horizon, paint(vertical(0f, horizon, sky)))
        save(); clipRect(0f, 0f, w, horizon)
        glowAt(w, h, w * 0.5f, horizon, w * 0.5f, glow, glowA)
        glowAt(w, h, w * 0.5f, horizon, w * 0.06f, sun, 1f)
        restore()
        drawRect(0f, horizon, w, h, paint(vertical(horizon, h, water)))
        // The sun's path on the water: lines that widen and fade toward the viewer.
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val unit = h / 270f
        for (i in 0 until 26) {
            val y = horizon + (3 + i * i * 0.18f) * unit
            val half = w * (0.05f + i * 0.008f) / 2
            p.color = (glint.toInt() and 0xFFFFFF) or (((0.55f - i * 0.02f) * 255).toInt() shl 24)
            drawRect(w * 0.5f - half, y, w * 0.5f + half, y + 1.2f * unit, p)
        }
    }

    private fun Canvas.waves(w: Float, h: Float, bg: Pair<Long, Long>, bands: List<Pair<Long, Long>>) {
        drawRect(0f, 0f, w, h, paint(vertical(0f, h, pair(bg))))
        val unit = w / 480f
        val edge = w * 0.04f
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x59000000
            maskFilter = BlurMaskFilter(24 * unit, BlurMaskFilter.Blur.NORMAL)
        }
        bands.forEachIndexed { i, b ->
            val y0 = h * (0.15f + i * 0.2f)
            val path = Path().apply {
                moveTo(-edge, h + edge); lineTo(-edge, y0 + h * 0.12f)
                cubicTo(w * 0.3f, y0 - h * 0.18f, w * 0.55f, y0 + h * 0.32f, w + edge, y0 - h * 0.02f)
                lineTo(w + edge, h + edge); close()
            }
            // Each band casts a soft shadow up onto the one behind it.
            save()
            translate(0f, -6 * unit)
            drawPath(path, shadow)
            restore()
            drawPath(path, paint(vertical(y0 - h * 0.1f, y0 + h * 0.5f, pair(b))))
        }
    }

    /** Large soft blobs of colour: drawn small, blurred until no edge is left, then scaled up. */
    private fun Canvas.glows(w: Float, h: Float, base: Long, blobs: List<Blob>) {
        val sw = 160
        val sh = 90
        val small = createBitmap(sw, sh)
        Canvas(small).apply {
            drawColor(base.toInt())
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            for (b in blobs) {
                p.color = b.color.toInt()
                val rx = sw * b.r
                drawOval(RectF(sw * b.x - rx, sh * b.y - rx * 0.7f, sw * b.x + rx, sh * b.y + rx * 0.7f), p)
            }
        }
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        repeat(4) { Images.boxBlur(px, sw, sh, 12) }
        small.setPixels(px, 0, sw, 0, 0, sw, sh)
        drawBitmap(small, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        small.recycle()
    }
}

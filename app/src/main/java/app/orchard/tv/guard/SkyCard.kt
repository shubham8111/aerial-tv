package app.orchard.tv.guard

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import app.orchard.tv.R
import app.orchard.tv.sky.SkyEvent
import app.orchard.tv.sky.Tonight
import java.util.Locale

/**
 * The card a plane or a satellite (the ISS, Tiangong, a Starlink train) gets over the app in front, bottom right (HomeGuardService.card): who it is,
 * where it flies from and to, and where to look, with a compass pointing there. Plain views, as
 * the guard's overlay has no Compose; sized on Aerial's 960 x 540 canvas ([dp] is one of its dp).
 */
internal object SkyCard {
    const val WIDTH_DP = 318f

    fun build(context: Context, e: SkyEvent, dp: Float): View {
        val inter = runCatching { ResourcesCompat.getFont(context, R.font.inter) }.getOrNull() ?: Typeface.SANS_SERIF
        fun face(weight: Int) = if (Build.VERSION.SDK_INT >= 28) Typeface.create(inter, weight, false) else inter
        fun text(s: String, sp: Float, weight: Int, color: Int) = TextView(context).apply {
            text = s
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * dp)
            typeface = face(weight)
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * dp).toInt(), (16 * dp).toInt(), (18 * dp).toInt(), (15 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(0xFF161618.toInt())
                cornerRadius = 20 * dp
                setStroke(maxOf(1, (0.75f * dp).toInt()), 0x26FFFFFF)
            }
        }

        // Header: compass, name and what it is, and why it is worth a look.
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bearing = e.bearing
        header.addView(Compass(context, bearing.toFloat(), dp), LinearLayout.LayoutParams((36 * dp).toInt(), (36 * dp).toInt()))
        val titles = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val (title, subtitle) = when (e) {
            is SkyEvent.Plane -> e.name to e.type
            is SkyEvent.Satellite -> Tonight.satelliteName(context, e.body) to
                if (e.inMinutes <= 0) context.getString(R.string.sky_card_iss_now) else context.getString(R.string.sky_card_iss_soon, e.inMinutes)
        }
        titles.addView(text(title, 15.5f, 650, 0xFFFFFFFF.toInt()))
        subtitle?.let {
            titles.addView(text(it, 11.5f, 450, 0x99FFFFFF.toInt()), LinearLayout.LayoutParams(-2, -2).apply { topMargin = (4 * dp).toInt() })
        }
        header.addView(titles, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = (12 * dp).toInt() })
        (e as? SkyEvent.Plane)?.reason?.let { reasonTag(context, it, dp, ::face) }?.let {
            header.addView(it, LinearLayout.LayoutParams(-2, -2).apply { marginStart = (10 * dp).toInt() })
        }
        root.addView(header)

        // A plane's card is where it is going (the owner, 2026-12-08: "flight info should show destination;
        // direction and height doesn't help much"): the route when the Pi knows both ends, else the end it knows.
        if (e is SkyEvent.Plane) {
            val from = e.from ?: e.fromCode
            val to = e.to ?: e.toCode
            if (from != null && to != null) {
                root.addView(
                    Route(context, e.fromCode, e.from, e.toCode, e.to, dp, face(700), face(450)),
                    LinearLayout.LayoutParams(-1, (46 * dp).toInt()).apply { topMargin = (16 * dp).toInt() },
                )
            } else if (to != null || from != null) {
                root.addView(
                    text(if (to != null) context.getString(R.string.sky_card_to, to) else context.getString(R.string.sky_card_from, from!!), 18f, 700, 0xFFFFFFFF.toInt()),
                    LinearLayout.LayoutParams(-2, -2).apply { topMargin = (14 * dp).toInt() },
                )
            }
            return root
        }

        // A satellite's footer: where to look and how high it gets.
        val look = Tonight.look(context, bearing).replaceFirstChar { it.titlecase(Locale.getDefault()) }
        val facts = listOfNotNull(
            look,
            (e as? SkyEvent.Satellite)?.let { s ->
                // Passing: how high it is now; before: how high the pass gets. A train's size after.
                (if (s.inMinutes <= 0) s.elevation?.let { context.getString(R.string.sky_card_up, it) } else null)
                    ?: s.maxAltitude?.let { context.getString(R.string.sky_card_up_to, it) }
            },
            (e as? SkyEvent.Satellite)?.count?.takeIf { e.body == SkyEvent.Body.Starlink && it > 1 }
                ?.let { context.getString(R.string.sky_starlink_count, it) },
        )
        root.addView(
            text(facts.joinToString("  ·  "), 12.5f, 500, 0xCCFFFFFF.toInt()),
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = (14 * dp).toInt() },
        )
        return root
    }

    /**
     * The card for one of the Pi's key moments (a wicket, a result): [mark] in a round badge where a
     * plane's compass goes, [title] and [detail] beside it, and the live [footer] (the score) under.
     */
    fun info(context: Context, mark: String?, title: String, detail: String?, footer: String?, dp: Float): View {
        val inter = runCatching { ResourcesCompat.getFont(context, R.font.inter) }.getOrNull() ?: Typeface.SANS_SERIF
        fun face(weight: Int) = if (Build.VERSION.SDK_INT >= 28) Typeface.create(inter, weight, false) else inter
        fun text(s: String, sp: Float, weight: Int, color: Int, lines: Int = 1) = TextView(context).apply {
            text = s
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * dp)
            typeface = face(weight)
            includeFontPadding = false
            maxLines = lines
            ellipsize = TextUtils.TruncateAt.END
            if (lines > 1) setLineSpacing(3 * dp, 1f)
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * dp).toInt(), (16 * dp).toInt(), (18 * dp).toInt(), (15 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(0xFF161618.toInt())
                cornerRadius = 20 * dp
                setStroke(maxOf(1, (0.75f * dp).toInt()), 0x26FFFFFF)
            }
        }
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (mark != null) {
            header.addView(
                TextView(context).apply {
                    text = mark
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * dp)
                    includeFontPadding = false
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(0x14FFFFFF)
                        setStroke(maxOf(1, (1.2f * dp).toInt()), 0x40FFFFFF)
                    }
                },
                LinearLayout.LayoutParams((36 * dp).toInt(), (36 * dp).toInt()),
            )
        }
        val titles = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(text(title, 15.5f, 650, 0xFFFFFFFF.toInt()))
        detail?.let { titles.addView(text(it, 11.5f, 450, 0x99FFFFFF.toInt(), lines = 2), LinearLayout.LayoutParams(-2, -2).apply { topMargin = (4 * dp).toInt() }) }
        header.addView(titles, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = if (mark != null) (12 * dp).toInt() else 0 })
        root.addView(header)
        footer?.let {
            root.addView(text(it, 12.5f, 500, 0xCCFFFFFF.toInt(), lines = 2), LinearLayout.LayoutParams(-2, -2).apply { topMargin = (14 * dp).toInt() })
        }
        return root
    }

    /**
     * The Pi's banner text in the card's parts: "Wicket! S Iyer c Mendis b Theekshana 34 · IND 191/5"
     * is "Wicket!" over the dismissal; "Result · IND v SL · India won by 4 wickets" is "Result" over
     * the rest. Null detail when the text is one piece.
     */
    fun infoParts(text: String): Pair<String, String?> {
        val pieces = text.split(" \u00B7 ").map { it.trim() }.filter { it.isNotEmpty() }
        val first = pieces.firstOrNull() ?: return text to null
        val bang = first.indexOf('!')
        return if (bang in 1 until first.length - 1) first.substring(0, bang + 1) to first.substring(bang + 1).trim()
        else first to pieces.drop(1).joinToString(" \u00B7 ").ifEmpty { null }
    }

    /** A small coloured tag: BIG JET, MILITARY... */
    private fun reasonTag(context: Context, reason: String, dp: Float, face: (Int) -> Typeface): View? {
        val (res, fg, bg) = when (reason) {
            "big_jet" -> Triple(R.string.sky_reason_big_jet, 0xFFFFC56B, 0x33FFB547)
            "military" -> Triple(R.string.sky_reason_military, 0xFFB9D98A, 0x33A3C46B)
            "helicopter" -> Triple(R.string.sky_reason_helicopter, 0xFF7FD6FF, 0x335AC8FA)
            "very_low" -> Triple(R.string.sky_reason_very_low, 0xFFFF9A9A, 0x33FF6B6B)
            "business_jet" -> Triple(R.string.sky_reason_business_jet, 0xFFD2A8FF, 0x33C08BFF)
            else -> return null
        }
        return TextView(context).apply {
            text = context.getString(res).uppercase(Locale.getDefault())
            setTextColor(fg.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.5f * dp)
            typeface = face(700)
            letterSpacing = 0.08f
            includeFontPadding = false
            setPadding((8 * dp).toInt(), (5 * dp).toInt(), (8 * dp).toInt(), (5 * dp).toInt())
            background = GradientDrawable().apply { setColor(bg.toInt()); cornerRadius = 8 * dp }
        }
    }

    /** A dial with north at the top and an arrow to [bearing]. */
    private class Compass(context: Context, val bearing: Float, val dp: Float) : View(context) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * dp; color = 0x40FFFFFF }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14FFFFFF }
        private val north = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); textSize = 6.5f * dp; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
        private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7FD6FF.toInt() }
        private val tail = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }

        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) - ring.strokeWidth
            c.drawCircle(cx, cy, r, fill)
            c.drawCircle(cx, cy, r, ring)
            c.drawText("N", cx, cy - r + 8.5f * dp, north)
            c.save()
            c.rotate(bearing, cx, cy)
            val l = r * 0.62f; val w = r * 0.2f
            c.drawPath(Path().apply { moveTo(cx, cy - l); lineTo(cx + w, cy); lineTo(cx - w, cy); close() }, arrow)
            c.drawPath(Path().apply { moveTo(cx, cy + l * 0.7f); lineTo(cx + w, cy); lineTo(cx - w, cy); close() }, tail)
            c.restore()
        }
    }

    /** "BLR ····✈···· DEL" with the cities under the codes. */
    private class Route(
        context: Context,
        val fromCode: String?, val from: String?, val toCode: String?, val to: String?,
        val dp: Float, bold: Typeface, regular: Typeface,
    ) : View(context) {
        private val code = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 20 * dp; typeface = bold }
        private val city = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8CFFFFFF.toInt(); textSize = 11 * dp; typeface = regular }
        private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.4f * dp; color = 0x4DFFFFFF; strokeCap = Paint.Cap.ROUND
            pathEffect = DashPathEffect(floatArrayOf(0.1f, 5 * dp), 0f)
        }
        private val plane = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            // A city in place of a missing code is cut to its share of the row.
            fun fit(s: String) = TextUtils.ellipsize(s, android.text.TextPaint(code), w * 0.42f, TextUtils.TruncateAt.END).toString()
            val top = fromCode ?: fit(from.orEmpty())
            val end = toCode ?: fit(to.orEmpty())
            val base = 20 * dp
            code.textAlign = Paint.Align.LEFT
            c.drawText(top, 0f, base, code)
            code.textAlign = Paint.Align.RIGHT
            c.drawText(end, w, base, code)
            // The cities under the codes, if both are known (else the codes are the cities).
            if (fromCode != null && from != null) { city.textAlign = Paint.Align.LEFT; c.drawText(ellipsize(from, w * 0.45f), 0f, base + 17 * dp, city) }
            if (toCode != null && to != null) { city.textAlign = Paint.Align.RIGHT; c.drawText(ellipsize(to, w * 0.45f), w, base + 17 * dp, city) }
            val y = base - 7 * dp
            val x0 = code.apply { textAlign = Paint.Align.LEFT }.measureText(top) + 12 * dp
            val x1 = w - code.measureText(end) - 12 * dp
            if (x1 - x0 < 40 * dp) return
            val mid = (x0 + x1) / 2
            c.drawLine(x0, y, mid - 14 * dp, y, dots)
            c.drawLine(mid + 14 * dp, y, x1, y, dots)
            drawPlane(c, mid, y, 9 * dp)
        }

        private fun ellipsize(s: String, max: Float): String =
            TextUtils.ellipsize(s, android.text.TextPaint(city), max, TextUtils.TruncateAt.END).toString()

        /** A plane seen from above, nose to the right, [s] its half-length. */
        private fun drawPlane(c: Canvas, x: Float, y: Float, s: Float) {
            val p = Path().apply {
                // Fuselage.
                addRoundRect(x - s, y - s * 0.12f, x + s, y + s * 0.12f, s * 0.12f, s * 0.12f, Path.Direction.CW)
                // Wings.
                moveTo(x + s * 0.2f, y); lineTo(x - s * 0.2f, y - s * 0.95f); lineTo(x - s * 0.42f, y - s * 0.95f); lineTo(x - s * 0.12f, y); close()
                moveTo(x + s * 0.2f, y); lineTo(x - s * 0.2f, y + s * 0.95f); lineTo(x - s * 0.42f, y + s * 0.95f); lineTo(x - s * 0.12f, y); close()
                // Tail.
                moveTo(x - s * 0.72f, y); lineTo(x - s * 0.95f, y - s * 0.42f); lineTo(x - s * 1.05f, y - s * 0.42f); lineTo(x - s * 0.9f, y); close()
                moveTo(x - s * 0.72f, y); lineTo(x - s * 0.95f, y + s * 0.42f); lineTo(x - s * 1.05f, y + s * 0.42f); lineTo(x - s * 0.9f, y); close()
            }
            c.drawPath(p, plane)
        }
    }
}

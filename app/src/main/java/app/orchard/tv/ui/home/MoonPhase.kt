package app.orchard.tv.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI

/**
 * The Moon's phase, worked out on the TV from the mean synodic month (no network): [fraction] runs
 * from 0 (new) through 0.5 (full) back to 1. Good to a few hours, plenty for an icon and a name.
 */
data class MoonPhase(val fraction: Double) {
    val name: String get() = when {
        fraction < 0.0339 || fraction >= 0.9661 -> "New moon"
        fraction < 0.2161 -> "Waxing crescent"
        fraction < 0.2839 -> "First quarter"
        fraction < 0.4661 -> "Waxing gibbous"
        fraction < 0.5339 -> "Full moon"
        fraction < 0.7161 -> "Waning gibbous"
        fraction < 0.7839 -> "Last quarter"
        else -> "Waning crescent"
    }

    companion object {
        private const val SYNODIC_DAYS = 29.530588853
        /** A new moon: 2000-01-06 18:14 UTC. */
        private const val NEW_MOON_MS = 947_182_440_000L

        fun at(ms: Long): MoonPhase {
            val days = (ms - NEW_MOON_MS) / 86_400_000.0
            return MoonPhase(((days / SYNODIC_DAYS) % 1.0 + 1.0) % 1.0)
        }

        /**
         * The lit part of a moon of radius [r] at [c], as seen from the north: lit on the right while
         * waxing, on the left while waning. A limb half-circle, closed by the terminator, a half
         * ellipse whose width is r·|cos(2π·fraction)|, bulging toward the light for a crescent.
         */
        fun litPath(fraction: Double, c: Offset, r: Float): Path {
            val k = cos(2 * PI * fraction).toFloat()
            val circle = Rect(c.x - r, c.y - r, c.x + r, c.y + r)
            val w = r * abs(k)
            val ellipse = Rect(c.x - w, c.y - r, c.x + w, c.y + r)
            val waxing = fraction < 0.5
            val crescent = k > 0
            return Path().apply {
                arcTo(circle, -90f, if (waxing) 180f else -180f, true)
                // From the bottom back to the top, through the ellipse's right or left side.
                val throughRight = waxing == crescent
                arcTo(ellipse, 90f, if (throughRight) -180f else 180f, false)
                close()
            }
        }
    }
}

/** The Moon as it is tonight: a faint full disc with its lit part over it. */
@Composable
fun MoonIcon(phase: MoonPhase, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f * 0.94f
        val c = center
        drawCircle(Color.White.copy(alpha = 0.22f), r, c)
        drawPath(MoonPhase.litPath(phase.fraction, c, r), Color(0xFFF4F1E8))
    }
}

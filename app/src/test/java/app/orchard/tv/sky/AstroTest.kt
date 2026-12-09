package app.orchard.tv.sky

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AstroTest {
    // Bengaluru.
    private val lat = 12.9716
    private val lon = 77.5946
    private val ist = ZoneId.of("Asia/Kolkata")

    /** 2026-12-14 22:30 IST. */
    private val t = 1_797_267_600_000L

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, ist).toInstant().toEpochMilli()

    @Test
    fun matchesThePisSkyApp() {
        // Reference values from the Pi's apps/sky/astro.py (checked against PyEphem) at the same instant.
        val sun = Astro.sun(t, lat, lon)
        assertEquals(-62.5, sun.alt, 0.2); assertEquals(243.76, sun.az, 0.2)
        val moon = Astro.moon(t, lat, lon)
        assertEquals(-2.73, moon.alt, 0.2); assertEquals(256.94, moon.az, 0.2)
        assertEquals(0.261, moon.lit, 0.005); assertTrue(moon.waxing)
        fun check(p: Astro.Planet, alt: Double, az: Double) {
            val b = Astro.planet(p, t, lat, lon)
            assertEquals("$p alt", alt, b.alt, 0.2); assertEquals("$p az", az, b.az, 0.2)
        }
        check(Astro.Planet.Venus, -69.87, 87.51)
        check(Astro.Planet.Mars, -9.22, 75.45)
        check(Astro.Planet.Jupiter, 0.12, 76.24)
        check(Astro.Planet.Saturn, 41.15, 259.48)
        check(Astro.Planet.Mercury, -71.89, 234.99)
    }

    @Test
    fun theMoonIsNewAndFullOnItsDates() {
        // New moon 2026-12-09, full moon 2026-12-24.
        assertTrue(Astro.moon(at(2026, 12, 9, 6, 0), lat, lon).lit < 0.02)
        assertTrue(Astro.moon(at(2026, 12, 24, 6, 0), lat, lon).lit > 0.98)
    }

    @Test
    fun showerPeaksFallOnTheirNights() {
        val gem = Astro.peakNear(Astro.Shower.Geminids, at(2026, 12, 7, 20, 0))
        assertTrue(gem in at(2026, 12, 13, 18, 0)..at(2026, 12, 15, 6, 0))
        val per = Astro.peakNear(Astro.Shower.Perseids, at(2027, 8, 1, 0, 0))
        assertTrue(per in at(2027, 8, 12, 0, 0)..at(2027, 8, 14, 0, 0))
    }

    @Test
    fun theGeminidsAreTomorrowThenTonight() {
        val before = Tonight.at(at(2026, 12, 12, 20, 0), lat, lon, ist)
        assertEquals(Astro.Shower.Geminids, before.shower)
        assertFalse(before.showerTonight)
        val on = Tonight.at(at(2026, 12, 13, 19, 0), lat, lon, ist)
        assertEquals(Astro.Shower.Geminids, on.shower)
        assertTrue(on.showerTonight)
        // Gemini is up in the east-northeast after dark, high enough some time in the evening.
        val from = on.showerFrom!!
        assertTrue(from in at(2026, 12, 13, 21, 0)..at(2026, 12, 14, 0, 30))
        // Just after the new moon: no bright moon.
        assertFalse(on.brightMoon)
    }

    @Test
    fun anOrdinaryNightHasNoShower() {
        val t = Tonight.at(at(2026, 12, 7, 21, 0), lat, lon, ist)
        assertNull(t.shower)
    }

    @Test
    fun sunriseAndSunsetAreTheAlmanacs() {
        // Bengaluru (12.97 N, 77.59 E), 2026-12-08: sunrise about 06:29 IST, sunset about 17:55.
        val bl = 12.9716; val bo = 77.5946
        val noon = at(2026, 12, 8, 12, 0)
        val set = Astro.nextSun(noon, bl, bo, rising = false)!!
        val rise = Astro.nextSun(at(2026, 12, 8, 0, 0), bl, bo, rising = true)!!
        assertEquals(at(2026, 12, 8, 17, 55).toDouble(), set.toDouble(), 4 * 60_000.0)
        assertEquals(at(2026, 12, 8, 6, 29).toDouble(), rise.toDouble(), 4 * 60_000.0)
        // After sunset, the next rise is the next morning's.
        assertTrue(Astro.nextSun(set + 60_000, bl, bo, rising = true)!! > at(2026, 12, 9, 6, 0))
    }
}

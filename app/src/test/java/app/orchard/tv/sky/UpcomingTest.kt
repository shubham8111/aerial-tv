package app.orchard.tv.sky

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpcomingTest {
    // Bengaluru.
    private val lat = 12.9716
    private val lon = 77.5946
    private val ist = ZoneId.of("Asia/Kolkata")

    private fun utc(s: String) = Instant.parse(s).toEpochMilli()
    private val from = ZonedDateTime.of(2026, 12, 7, 0, 0, 0, 0, ist).toInstant().toEpochMilli()
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun events(fromMs: Long = from, days: Int = 60) = Upcoming.events(fromMs, days, lat, lon, ist)

    @Test
    fun findsTheMoonsPhases() {
        val e = events()
        // timeanddate.com moon phases 2026: new moon 9 Dec 00:51 UTC, full moon 24 Dec 01:28 UTC.
        val new = e.first { it.kind == HappeningKind.NewMoon }
        assertTrue(Math.abs(new.timeMs - utc("2026-12-09T00:51:00Z")) < 3 * hour)
        val full = e.first { it.kind == HappeningKind.FullMoon }
        assertTrue(Math.abs(full.timeMs - utc("2026-12-24T01:28:00Z")) < 3 * hour)
        // The next new moon, 7 Jan 2027, is inside 60 days of 7 Dec; a full moon on 3 Jan too.
        assertEquals(2, e.count { it.kind == HappeningKind.NewMoon })
        assertEquals(2, e.count { it.kind == HappeningKind.FullMoon })
    }

    @Test
    fun showsTheGeminids() {
        val g = events().first { it.shower == Astro.Shower.Geminids }
        val d = ZonedDateTime.ofInstant(Instant.ofEpochMilli(g.timeMs), ist)
        assertEquals(12, d.monthValue); assertEquals(14, d.dayOfMonth)
        assertTrue(g.moonLit in 0.0..1.0)
    }

    @Test
    fun listsTheEclipsesSeenFromBengaluru() {
        // timeanddate.com: total lunar eclipse 31 Dec 2028, greatest 16:52:03 UTC, Moon up throughout.
        val e = Upcoming.events(utc("2028-12-01T00:00:00Z"), 60, lat, lon, ist)
        val total = e.first { it.kind == HappeningKind.LunarEclipse }
        assertEquals(EclipseType.Total, total.eclipse)
        assertTrue(Math.abs(total.timeMs - utc("2028-12-31T16:52:03Z")) < 60_000)
        // The Moon is below the horizon at the greatest eclipse of 2033 Oct 8: not listed.
        assertTrue(Upcoming.events(utc("2033-10-01T00:00:00Z"), 20, lat, lon, ist).none { it.kind == HappeningKind.LunarEclipse })
        // The 2027 Aug 2 partial solar eclipse, 49% of the Sun's width, at about 16:53 IST.
        val solar = Upcoming.events(utc("2027-07-25T00:00:00Z"), 20, lat, lon, ist).first { it.kind == HappeningKind.SolarEclipse }
        assertEquals(EclipseType.Partial, solar.eclipse)
        assertEquals(utc("2027-08-02T11:23:20Z"), solar.timeMs)
        // Far from Bengaluru, none.
        assertTrue(Upcoming.events(utc("2027-07-25T00:00:00Z"), 20, 51.5, -0.1, ZoneId.of("UTC")).none { it.kind == HappeningKind.SolarEclipse })
    }

    @Test
    fun findsOppositions() {
        // Mars was at opposition on 2027-02-19, Jupiter 2027-02-11 (JPL / timeanddate.com).
        val e = Upcoming.events(utc("2027-02-01T00:00:00Z"), 60, lat, lon, ist).filter { it.kind == HappeningKind.Opposition }
        val mars = e.first { it.planet == Astro.Planet.Mars }
        assertTrue(Math.abs(mars.timeMs - utc("2027-02-19T00:00:00Z")) < 3 * day)
        val jupiter = e.first { it.planet == Astro.Planet.Jupiter }
        assertTrue(Math.abs(jupiter.timeMs - utc("2027-02-11T00:00:00Z")) < 3 * day)
    }

    @Test
    fun staysSortedAndInsideTheWindow() {
        val e = events()
        assertTrue(e.isNotEmpty())
        assertEquals(e.sortedBy { it.timeMs }.map { it.timeMs }, e.map { it.timeMs })
        assertTrue(e.all { it.timeMs in from..(from + 60 * day) })
        val short = events(days = 20)
        val prefix = e.filter { it.timeMs <= from + 20 * day }
        assertEquals(prefix.size, short.size)
        // Showers' peak times are found from the window's middle: a few seconds apart is the same peak.
        short.zip(prefix).forEach { (a, b) -> assertTrue(Math.abs(a.timeMs - b.timeMs) < 60_000) }
    }

    @Test
    fun conjunctionsAreDarkAndClose() {
        val e = events(utc("2026-12-01T00:00:00Z"), 400).filter { it.kind == HappeningKind.Conjunction }
        assertTrue(e.isNotEmpty())
        for (c in e) {
            assertTrue(Astro.sun(c.timeMs, lat, lon).alt < -6)
            assertTrue(c.separationDeg <= 5.0)
        }
    }

    @Test
    fun printsTheNextSixtyDays() {
        val text = Upcoming.calendar(from, lat, lon, ist)
        println("UPCOMING from 2026-12-07\n$text")
        assertFalse(text.isBlank())
    }
}

class SkyPlaceTest {
    @Test
    fun parsesPlaces() {
        assertEquals(12.9716 to 77.5946, SkyPlace.parse("12.9716,77.5946"))
        assertEquals(-33.9 to 151.2, SkyPlace.parse(" -33.9 , 151.2"))
        assertEquals(null, SkyPlace.parse("91,10"))
        assertEquals(null, SkyPlace.parse("Bengaluru"))
        assertEquals(null, SkyPlace.parse("12.9"))
    }
}

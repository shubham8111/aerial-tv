package app.orchard.tv.wallpaper

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyHillsTest {
    private fun ist(time: String): Long =
        SimpleDateFormat("yyyyMMddHHmm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.parse(time)!!.time

    // New Delhi.
    private val lat = 28.61
    private val lon = 77.21

    @Test
    fun theSunIsWhereTheAlmanacPutsIt() {
        // 2026-12-07, New Delhi: noon at about 12:05 IST, 38.8° high; sunrise near 07:00, sunset near 17:25.
        val noon = SkyHills.sun(ist("202612071205"), lat, lon)
        assertEquals(38.8, noon.elevation, 1.0)
        assertEquals(0.0, noon.hourAngle, 2.0)
        assertEquals(0.0, SkyHills.sun(ist("202612070700"), lat, lon).elevation, 1.5)
        assertEquals(0.0, SkyHills.sun(ist("202612071725"), lat, lon).elevation, 1.5)
        assertTrue(SkyHills.sun(ist("202612070900"), lat, lon).hourAngle < 0)
        assertTrue(SkyHills.sun(ist("202612071500"), lat, lon).hourAngle > 0)
    }

    @Test
    fun nightAndMiddayAreTheirOwnLooks() {
        assertArrayEquals(SkyHills.NIGHT.sky, SkyHills.lookAt(ist("202612070000"), lat, lon).sky)
        // Midday is under 30° high in a Delhi December only near noon: NOON's sky there.
        assertArrayEquals(SkyHills.NOON.sky, SkyHills.lookAt(ist("202612071205"), lat, lon).sky)
    }

    @Test
    fun morningAndEveningTakeDifferentLight() {
        // Both near 2° high: dawn's colours in the morning, dusk's in the evening.
        val morning = SkyHills.lookAt(ist("202612070715"), lat, lon)
        val evening = SkyHills.lookAt(ist("202612071712"), lat, lon)
        assertTrue(morning.sky[2] != evening.sky[2])
        assertTrue(morning.sunX < 0.5f && evening.sunX > 0.5f)
    }

    @Test
    fun aStepIsOnePicture() {
        assertEquals(SkyHills.slot(ist("202612071800")), SkyHills.slot(ist("202612071814")))
        assertTrue(SkyHills.slot(ist("202612071814")) != SkyHills.slot(ist("202612071815")))
    }

    @Test
    fun aMoonNearlyOverheadIsStillInTheSky() {
        // 2026-12-20 20:30 IST, Bengaluru: a waxing gibbous Moon about 70° up, past the old 60° top.
        val moon = SkyHills.lookAt(ist("202612202030"), 12.9716, 77.5946).night?.moon
        assertTrue("the Moon is drawn", moon != null)
        assertTrue("inside the picture", moon!!.x in 0f..1f && moon.y in 0.04f..0.2f)
    }

    private val names = SkyNames({ it.name }, "Moon", { it.name })

    @Test
    fun whatIsUpAtNightIsNamedInThePicture() {
        SkyHills.names = names
        try {
            // 2026-12-20 20:30 IST, Bengaluru: the Moon high in the south-west, named under it.
            val night = SkyHills.lookAt(ist("202612202030"), 12.9716, 77.5946).night!!
            assertTrue(night.labels.any { it.text == "Moon" })
            // Every planet drawn has its name, and nothing else is named but the Moon (no shower then).
            val planets = night.dots.count { it.halo }
            assertEquals(planets, night.labels.count { it.text != "Moon" })
        } finally {
            SkyHills.names = null
        }
    }

    @Test
    fun aShowersRadiantIsNamedOnItsPeakNight() {
        SkyHills.names = names
        try {
            // Geminids peak 2026-12-14: at 00:30 IST the radiant is high, the name where it is.
            val night = SkyHills.lookAt(ist("202612140030"), 12.9716, 77.5946).night!!
            assertTrue(night.labels.any { it.text == "Geminids" })
            assertEquals(app.orchard.tv.sky.Astro.Shower.Geminids, SkyHills.showerShown(ist("202612140030"), 12.9716, 77.5946))
            // A week before, no shower.
            assertEquals(null, SkyHills.showerShown(ist("202612070030"), 12.9716, 77.5946))
        } finally {
            SkyHills.names = null
        }
    }

    @Test
    fun namesOffDrawsTheSkyWithoutThem() {
        SkyHills.names = names
        SkyHills.namesOn = false
        try {
            // The same moonlit night and Geminids peak as above: the Moon and planets still drawn, no
            // name anywhere; nothing counts as named, so the line under the clock says it all.
            val night = SkyHills.lookAt(ist("202612202030"), 12.9716, 77.5946).night!!
            assertTrue(night.labels.isEmpty())
            assertTrue(night.moon != null)
            assertEquals(null, SkyHills.showerShown(ist("202612140030"), 12.9716, 77.5946))
            assertTrue(!SkyHills.named(180.0, 45.0))
        } finally {
            SkyHills.names = null
            SkyHills.namesOn = true
        }
    }
}

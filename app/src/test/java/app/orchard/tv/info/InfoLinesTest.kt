package app.orchard.tv.info

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class InfoLinesTest {
    @Before
    fun empty() = InfoLines.clear(null)

    private fun line(id: String, text: String, until: Long, updated: Long) = InfoLines.Line(id, "cricket", text, until, updated)

    @Test
    fun newestFirstTwoAtMostExpiredGone() {
        InfoLines.put(line("a", "A", until = 1_000, updated = 10))
        InfoLines.put(line("b", "B", until = 1_000, updated = 20))
        InfoLines.put(line("c", "C", until = 1_000, updated = 30))
        InfoLines.put(line("d", "D", until = 50, updated = 40))
        assertEquals(listOf("d", "c"), InfoLines.shown(45).map { it.id })
        assertEquals(listOf("c", "b"), InfoLines.shown(60).map { it.id })
    }

    @Test
    fun aMatchUpdatesInPlaceAndClears() {
        InfoLines.put(line("m1", "IND 10/0 (2)", until = 1_000, updated = 1))
        InfoLines.put(line("m1", "IND 24/1 (4)", until = 1_000, updated = 2))
        assertEquals(listOf("🏏  IND 24/1 (4)"), InfoLines.shown(5).map { it.shown })
        InfoLines.clear("m1")
        assertEquals(0, InfoLines.shown(5).size)
    }

    @Test
    fun theMarkIsNotDoubled() {
        assertEquals("🏏 IND 1/0", line("x", "🏏 IND 1/0", 1, 0).shown)
    }
}

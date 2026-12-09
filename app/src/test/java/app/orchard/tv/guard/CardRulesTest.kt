package app.orchard.tv.guard

import app.orchard.tv.guard.CardRules.Kind
import app.orchard.tv.settings.PlaneCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardRulesTest {
    private fun allowed(
        kind: Kind, notable: Boolean, server: Boolean = true, overApps: Boolean = true,
        planes: PlaneCards = PlaneCards.Notable, satellites: Boolean = true, info: Boolean = true,
    ) = CardRules.allowed(server, overApps, planes, satellites, info, kind, notable)

    @Test
    fun theHomeServerAndTheCardsSwitchGoFirst() {
        for (kind in Kind.entries) for (planes in PlaneCards.entries) {
            assertFalse(allowed(kind, notable = true, server = false, planes = planes))
            assertFalse(allowed(kind, notable = true, overApps = false, planes = planes))
        }
    }

    @Test
    fun planesAsChosen() {
        assertTrue(allowed(Kind.Plane, notable = true))
        assertFalse(allowed(Kind.Plane, notable = false))
        assertTrue(allowed(Kind.Plane, notable = false, planes = PlaneCards.All))
        assertFalse(allowed(Kind.Plane, notable = true, planes = PlaneCards.Off))
    }

    @Test
    fun eachKindHasItsOwnSwitch() {
        // Satellites and info only when the server marks them, and only their own switch matters.
        assertTrue(allowed(Kind.Satellite, notable = true, planes = PlaneCards.Off, info = false))
        assertFalse(allowed(Kind.Satellite, notable = false))
        assertFalse(allowed(Kind.Satellite, notable = true, satellites = false))
        assertTrue(allowed(Kind.Info, notable = true, planes = PlaneCards.Off, satellites = false))
        assertFalse(allowed(Kind.Info, notable = true, info = false))
    }

    @Test
    fun anyKindIsOnUntilAllAreOff() {
        assertTrue(CardRules.anyKind(PlaneCards.Off, false, true))
        assertTrue(CardRules.anyKind(PlaneCards.All, false, false))
        assertEquals(false, CardRules.anyKind(PlaneCards.Off, false, false))
    }

    @Test
    fun aPlaneYouCanHearIsCardedWithNotable() {
        // Not marked notable by the server, but heard: Notable cards it, Off does not.
        assertTrue(allowed(Kind.Plane, notable = false).not())
        assertTrue(CardRules.allowed(true, true, PlaneCards.Notable, true, true, Kind.Plane, notable = false, heard = true))
        assertFalse(CardRules.allowed(true, true, PlaneCards.Off, true, true, Kind.Plane, notable = false, heard = true))
    }

    @Test
    fun heardIsWithinFiveKilometresInAStraightLine() {
        // 2,000 m up overhead (90 deg): 2 km away. 3,000 m at 40 deg: 4.7 km. 3,000 m at 30 deg: 6 km.
        assertTrue(CardRules.heard(2000, 90, null, said = false))
        assertTrue(CardRules.heard(3000, 40, null, said = false))
        assertFalse(CardRules.heard(3000, 30, null, said = false))
        // Cruising at 11 km is never heard; very low always is, as is anything the server says it hears.
        assertFalse(CardRules.heard(11_000, 80, null, said = false))
        assertTrue(CardRules.heard(600, 5, "very_low", said = false))
        assertTrue(CardRules.heard(9000, 20, null, said = true))
        // Unknown angle, or on the horizon: not on the TV's own say.
        assertFalse(CardRules.heard(1500, null, null, said = false))
        assertFalse(CardRules.heard(400, 3, null, said = false))
    }

    @Test
    fun aHeardPlaneHasOneCardAPass() {
        val cards = HashMap<String, Long>()
        assertTrue(CardRules.heardDue(cards, "800abc", 0L))
        cards["800abc"] = 0L
        // The next poll, the same plane: no second card; another plane at once: its own card.
        assertFalse(CardRules.heardDue(cards, "800abc", 20_000L))
        assertTrue(CardRules.heardDue(cards, "800def", 20_000L))
        // Back over the house after the pass (circling): a card again.
        assertTrue(CardRules.heardDue(cards, "800abc", CardRules.PASS_MS + 1))
    }
}

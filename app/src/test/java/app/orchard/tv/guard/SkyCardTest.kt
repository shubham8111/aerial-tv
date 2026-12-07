package app.orchard.tv.guard

import org.junit.Assert.assertEquals
import org.junit.Test

class SkyCardTest {
    @Test
    fun theCricketMomentsSplitIntoHeadlineAndDetail() {
        assertEquals("Wicket!" to "S Iyer c Mendis b Theekshana 34", SkyCard.infoParts("Wicket! S Iyer c Mendis b Theekshana 34 · IND 191/5 (32.1)"))
        assertEquals("Result" to "IND v AUS · India Women won by 6 wickets", SkyCard.infoParts("Result · IND v AUS · India Women won by 6 wickets"))
        assertEquals("Match starts" to "India v Sri Lanka · 1st ODI", SkyCard.infoParts("Match starts · India v Sri Lanka · 1st ODI"))
        assertEquals("Stumps" to null, SkyCard.infoParts("Stumps"))
    }
}

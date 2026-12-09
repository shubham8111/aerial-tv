package app.orchard.tv.guard

import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.PlaneCards

/**
 * Which of the home server's events get a card over the app in front, from Personalize's settings,
 * in one place: the home server's switch, then the one for all cards over apps, then each kind's.
 * Kids mode's time warnings are not the home server's and are not asked about here.
 */
object CardRules {
    enum class Kind { Plane, Satellite, Info }

    /** Whether any kind of card is on. */
    fun anyKind(planes: PlaneCards, satellites: Boolean, info: Boolean) = planes != PlaneCards.Off || satellites || info

    /**
     * Whether an event of [kind] may have a card: [notable] is the server's mark (for a plane or a
     * satellite) or its ask for a banner (info). How often a card may come is the receiver's.
     */
    fun allowed(
        homeServer: Boolean, overApps: Boolean, planes: PlaneCards, satellites: Boolean, info: Boolean,
        kind: Kind, notable: Boolean, heard: Boolean = false,
    ): Boolean = homeServer && overApps && when (kind) {
        Kind.Plane -> planes == PlaneCards.All || (planes == PlaneCards.Notable && (notable || heard))
        Kind.Satellite -> satellites && notable
        Kind.Info -> info && notable
    }

    fun allowed(kind: Kind, notable: Boolean, heard: Boolean = false) = with(AerialSettings) {
        allowed(homeServer, overApps, planeCards, satelliteCards, infoCards, kind, notable, heard)
    }

    /**
     * Within this far in a straight line from the house (metres), a plane is taken to be one the owner
     * can hear: every such plane gets a card, once a pass (the owner, 2026-12-08: "a card for every
     * plane I can hear"). A jet 5 km away is a clear rumble outdoors; the home server can set it
     * (ConfigReceiver's heard_m) or say heard itself.
     */
    const val HEARD_M = 5000

    /** Lower than this in the sky the house's own walls and trees are in the way; the server does not send these. */
    private const val HEARD_MIN_ELEV = 8

    /**
     * Whether a plane [altM] above the house's ground, [elevation]° up, is close enough to hear: the
     * server said so ([said]), it is very low (below 1,000 m), or its straight-line distance
     * (height over the sine of its angle) is within [heardM].
     */
    fun heard(altM: Int, elevation: Int?, reason: String?, said: Boolean, heardM: Int = HEARD_M): Boolean {
        if (said || reason == "very_low") return true
        val e = elevation ?: return false
        if (e < HEARD_MIN_ELEV || altM <= 0) return false
        return altM / kotlin.math.sin(Math.toRadians(e.toDouble())) <= heardM
    }

    /** One card per plane per pass: a plane heard again within this long is the same pass (circling, or the next poll). */
    const val PASS_MS = 10 * 60_000L

    /** Whether a heard plane known as [key] is due a card at [nowMs] (elapsed), given when each last had one; old ones are dropped. */
    fun heardDue(cards: MutableMap<String, Long>, key: String, nowMs: Long): Boolean {
        cards.entries.removeAll { nowMs - it.value > PASS_MS }
        return key !in cards
    }
}

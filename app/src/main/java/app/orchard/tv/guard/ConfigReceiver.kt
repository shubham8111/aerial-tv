package app.orchard.tv.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.orchard.tv.apps.AppCatalog
import app.orchard.tv.apps.TileSheet
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.Effects
import app.orchard.tv.system.DeviceProfile
import app.orchard.tv.system.DiagLog
import app.orchard.tv.system.HisenseSources
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.update.Updates
import app.orchard.tv.ui.components.DiagLayers
import app.orchard.tv.ui.components.UhdCanvas
import app.orchard.tv.wallpaper.AerialQuality
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.wallpaper.Wallpapers
import kotlinx.coroutines.launch

/**
 * Options set from a computer over ADB, e.g.
 *   adb shell am broadcast -a app.orchard.tv.CONFIG -n app.orchard.tv/.guard.ConfigReceiver --ez keep_adb true
 *   ... --ez own_screensaver true   (keep Aerial as the system screensaver; see GuardSetup)
 *   ... --ez guard_off_in_standby true  (Home Guard leaves at screen off, back at screen on;
 *                                   for TVs that do not wake with it enabled, issue #371)
 *   ... --ez clear_pin true         (turn the parental PIN off, for an owner who forgot it; Kids
 *                                   and Elders mode goes off with it, as it cannot be left without)
 *   ... --ez kids_off true          (turn Kids and Elders mode off, PIN kept)
 *   ... --ei kids_used_minutes 55   (count that many minutes as watched today, for trying the
 *                                   limits and their warnings without waiting)
 *   ... --ei kids_continuous_minutes 28  (that many minutes watched since the last break)
 *   ... --ez large_clock true --ez clock_right false --ez one_row_home true
 *       --ez peek_next_row false --ez home_plate true --ez show_all_names false --ei home_columns 6
 *                                   (Home's layout, as in Personalize; for screenshots of each)
 *   ... --ez screensaver_clock false --ez screensaver_caption false
 *                                   (the time and the place name over the aerial and photo
 *                                   screensavers, as in Personalize; past the parental PIN, as ADB is)
 *   ... --ei preview_apps 3         (Home shows only its first 3 tiles until Aerial restarts, or 0;
 *                                   nothing is saved, for trying a nearly empty Home)
 *   ... --ez check_update true      (look for a new version now, not within three hours)
 *   ... --ez update_test true       ("Download and Install" takes files/update-test.apk instead,
 *                                   until Aerial restarts; for trying an update before a release)
 *   ... --ez update_test_self true  (the same with the APK Aerial runs from: a reinstall, for TVs whose
 *                                   shell cannot write Android/data, as TCL MT5879's)
 * The manifest requires the sender to hold WRITE_SECURE_SETTINGS, which the ADB shell has and
 * ordinary apps cannot get, so no other app on the TV can flip these.
 */
class ConfigReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // ... --es export_tiles <name>   (every tile on one picture; see TileSheet)
        // Runs on past the broadcast's time limit; Home keeps the process alive. Look for the file.
        intent.getStringExtra("export_tiles")?.takeIf { Regex("^[A-Za-z0-9_-]+$").matches(it) }?.let { name ->
            val app = context.applicationContext
            @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
            kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { TileSheet.export(app, name) }.onFailure { android.util.Log.e("AerialTiles", "Export failed", it) }
            }
            resultData = "exporting $name"
            return
        }
        // ... --es hide_apps 'pkg1,pkg2'   (hide apps on Home, as its Hide does; --es unhide_apps the
        // same back). Goes through the Home that is showing, so Aerial must have loaded Home.
        // ... --es owner_name 'Name'       (the large clock's greeting: "Good evening, Name"; '' for none)
        // ... --ez large_clock true        (date, time and weather large over the top row)
        intent.getStringExtra("owner_name")?.let { AerialSettings.chooseOwnerName(it); resultData = "owner_name=${AerialSettings.ownerName}" }
        if (intent.hasExtra("large_clock")) AerialSettings.chooseLargeClock(intent.getBooleanExtra("large_clock", false))
        // ... --es home_order 'pkg1,pkg2,...'  (these tiles first, in this order; the rest keep theirs after)
        intent.getStringExtra("home_order")?.let { list ->
            val ops = AppCatalog.layout
            if (ops == null) { resultData = "Home not loaded yet"; return }
            val keys = list.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            var slot = 0
            for (key in keys) {
                val home = AppCatalog.home.map { it.key }
                if (key !in home) continue
                home.getOrNull(slot)?.takeIf { it != key }?.let { ops.move(key, it) }
                slot++
            }
            resultData = "home: " + AppCatalog.home.joinToString(",") { it.key }
        }
        // ... --es pin_source <id>  /  --es unpin_source <id>   (a TV input's tile on Home; ids from list_sources)
        for ((extra, pinned) in listOf("pin_source" to true, "unpin_source" to false)) {
            val id = intent.getStringExtra(extra) ?: continue
            val pin = AppCatalog.pinSource
            if (pin == null || AppCatalog.sources.none { it.id == id }) { resultData = "no input $id (or Home not loaded)"; return }
            pin(id, pinned)
            resultData = "$extra=$id"
        }
        // ... --es aerial_pool 'id1,id2,...'   (the aerial films new ones are drawn from; '' for all)
        intent.getStringExtra("aerial_pool")?.let { list ->
            app.orchard.tv.wallpaper.AerialSet.choosePool(context, list.split(',').map { it.trim() }.filter { it.isNotEmpty() })
            resultData = "aerial_pool: ${app.orchard.tv.wallpaper.AerialSet.pool(context).size} films"
            return
        }
        for ((extra, hide) in listOf("hide_apps" to true, "unhide_apps" to false)) {
            val keys = intent.getStringExtra(extra)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: continue
            val ops = AppCatalog.layout
            if (ops == null) { resultData = "Home not loaded yet"; return }
            keys.forEach { if (hide) ops.hide(it) else ops.unhide(it) }
            resultData = "${if (hide) "hidden" else "shown"}: ${keys.joinToString(",")}"
        }
        // ... --es device_profile '{"hidden":[8],"labels":{"6":"HDMI 2"},"xiaomiSources":{"6":24}}'
        //                                 (this TV's own corrections, see DeviceProfile; replaces
        //                                 the built-in entry; "default" goes back to it. Home
        //                                 lists the inputs again the next time it comes to front)
        intent.getStringExtra("device_profile")?.let { json ->
            val ok = DeviceProfile.setOwn(context, json.takeUnless { it.trim() == "default" })
            val profile = DeviceProfile.current(context).toJson()
            resultData = if (ok) "device_profile=$profile (${DeviceProfile.origin(context)})" else "device_profile not valid JSON; kept $profile"
            return
        }
        // ... --ez list_sources true      (the inputs as JSON: what Home shows, and the hidden ones
        //                                 the profile can bring back, with the Xiaomi source ids)
        if (intent.getBooleanExtra("list_sources", false)) {
            val shown = SystemProbe.sources(context).map { it.id }.toSet()
            val all = (SystemProbe.sources(context) + SystemProbe.inputsToCheck(context).filter { it.hidden }).distinctBy { it.id }
            resultData = org.json.JSONArray(all.map { s ->
                org.json.JSONObject().put("id", s.id).put("label", s.label).put("kind", s.kind.name)
                    .put("shown", s.id in shown).apply {
                        s.hardware?.let { put("hw", it) }
                        s.firmwareLabel?.let { put("firmwareLabel", it) }
                        s.xiaomiInput?.let { put("xiaomiInput", it) }
                    }
            }).toString()
            return
        }
        // ... --es open_source <input id>  (open an input the way its tile does, with this TV's
        //                                 profile; ids are in the diagnostics' Inputs. For
        //                                 tools/selftest.sh and agents checking a profile)
        intent.getStringExtra("open_source")?.let { id ->
            val source = (SystemProbe.inputsToCheck(context) + SystemProbe.sources(context)).firstOrNull { it.id == id }
            resultData = if (source == null) "open_source: no input $id" else runCatching {
                // Hisense's inputs switch by broadcast (HisenseSources.open), the rest by activity.
                if (!HisenseSources.open(context, source.intent)) context.startActivity(source.intent)
                "open_source: ${source.label} -> ${source.intent.component?.flattenToShortString() ?: source.intent.data}" +
                    (source.xiaomiInput?.let { " input=$it" } ?: "")
            }.getOrElse {
                // As the tile does when nothing answers the passthrough intent: the TV's own picker
                // (XGIMI DOHKO, Android 14: the tile switched, this said ActivityNotFoundException;
                // issue #1483, the reporter's selftest).
                if (it is android.content.ActivityNotFoundException && source.intent.data?.host == "android.media.tv" &&
                    SystemProbe.openInputPicker(context)
                ) "open_source: ${source.label} -> the TV's input picker (nothing answers ${source.intent.data})"
                else "open_source: ${it.javaClass.simpleName} ${it.message}"
            }
            return
        }
        if (intent.getBooleanExtra("clear_pin", false)) {
            AerialSettings.init(context)
            AerialSettings.choosePin(null)
            Restricted.init(context)
            Restricted.turnOff()
        }
        if (intent.getBooleanExtra("kids_off", false)) {
            Restricted.init(context)
            Restricted.turnOff()
        }
        if (intent.hasExtra("kids_used_minutes")) {
            Restricted.init(context)
            Restricted.saveUsage(Restricted.usage.copy(usedMs = intent.getIntExtra("kids_used_minutes", 0) * 60_000L, continuousMs = 0, breakUntil = 0, allowUntil = 0))
        }
        if (intent.hasExtra("kids_continuous_minutes")) {
            Restricted.init(context)
            Restricted.saveUsage(Restricted.usage.copy(continuousMs = intent.getIntExtra("kids_continuous_minutes", 0) * 60_000L, breakUntil = 0, allowUntil = 0))
        }
        if (listOf("kids_off", "kids_used_minutes", "kids_continuous_minutes", "clear_pin").any(intent::hasExtra)) KidsWatch.poke()
        val layout = mapOf<String, (Boolean) -> Unit>(
            "large_clock" to AerialSettings::chooseLargeClock,
            "clock_right" to AerialSettings::chooseClockRight,
            "one_row_home" to AerialSettings::chooseOneRowHome,
            "peek_next_row" to AerialSettings::choosePeekNextRow,
            "home_plate" to AerialSettings::chooseHomePlate,
            "show_all_names" to AerialSettings::chooseShowAllNames,
            "screensaver_clock" to AerialSettings::chooseScreensaverClock,
            "screensaver_caption" to AerialSettings::chooseScreensaverCaption,
            // Personalize's sky and home server rows (docs/HOME-SERVER.md).
            "sky_line" to AerialSettings::chooseSkyLine,
            "sky_names" to AerialSettings::chooseSkyNames,
            "sun_times" to AerialSettings::chooseSunTimes,
            "home_server" to AerialSettings::chooseHomeServer,
            "over_apps" to AerialSettings::chooseOverApps,
            "satellite_cards" to AerialSettings::chooseSatelliteCards,
            "info_cards" to AerialSettings::chooseInfoCards,
        ).filterKeys { intent.hasExtra(it) }
        if (layout.isNotEmpty()) {
            AerialSettings.init(context)
            layout.forEach { (key, choose) -> choose(intent.getBooleanExtra(key, false)) }
        }
        // ... --es plane_cards all|notable|off --es card_corner top_left|top_right|bottom_left|bottom_right
        //     --es card_size small|medium|large   (the home server's cards over apps, as in Personalize;
        //                                 the reply says what is set, a word it does not know changes nothing)
        val cardChoices = listOf("plane_cards", "card_corner", "card_size").filter { intent.hasExtra(it) }
        var cardReply: String? = null
        if (cardChoices.isNotEmpty()) {
            AerialSettings.init(context)
            intent.getStringExtra("plane_cards")?.let { k -> app.orchard.tv.settings.PlaneCards.of(k)?.let(AerialSettings::choosePlaneCards) }
            intent.getStringExtra("card_corner")?.let { k -> app.orchard.tv.settings.CardCorner.of(k)?.let(AerialSettings::chooseCardCorner) }
            intent.getStringExtra("card_size")?.let { k -> app.orchard.tv.settings.CardSize.of(k)?.let(AerialSettings::chooseCardSize) }
            cardReply = "plane_cards=${AerialSettings.planeCards.key} card_corner=${AerialSettings.cardCorner.key} card_size=${AerialSettings.cardSize.key}"
        }
        // ... --ei heard_m 5000   (how near in a straight line a plane must be to count as heard, so that
        //                                 it gets a card each pass; CardRules.HEARD_M unless set; 0 goes back to it)
        if (intent.hasExtra("heard_m")) {
            AerialSettings.init(context)
            AerialSettings.chooseHeardMeters(intent.getIntExtra("heard_m", 0))
            cardReply = (cardReply?.let { "$it " } ?: "") + "heard_m=${AerialSettings.heardMeters}"
        }
        if (intent.hasExtra("preview_apps")) AerialSettings.previewApps = intent.getIntExtra("preview_apps", 0).coerceAtLeast(0)
        if (intent.hasExtra("home_columns")) {
            AerialSettings.init(context)
            AerialSettings.chooseHomeColumns(intent.getIntExtra("home_columns", 5))
        }
        // ... --ez diag true / --ez mode_switch false / --ez soft_layer true   (see DiagLog;
        //                                 the last two apply the next time Home starts)
        if (intent.hasExtra("diag")) DiagLog.setEnabled(context, intent.getBooleanExtra("diag", false))
        // ... --ez saver_fade_offscreen true   (issue #654, see DiagLog.saverFadeOffscreen)
        // ... --ez soft_clock true|false   (issue #1658, see DiagLog.softClock; --es soft_clock auto
        //                                 goes back to deciding by the GPU)
        if (intent.extras?.get("soft_clock") is String) DiagLog.clearOption(context, "soft_clock")
        // ... --ez film_in_app true|false   (issue #1759, see FilmFrames.inAppOnly; --es film_in_app
        //                                 auto goes back to deciding by the video decoder; applies
        //                                 the next time Aerial starts)
        if (intent.extras?.get("film_in_app") is String) DiagLog.clearOption(context, "film_in_app")
        for (key in listOf("mode_switch", "soft_layer", "saver_fade_offscreen", "soft_clock", "film_in_app")) {
            if (intent.extras?.get(key) is String) continue
            if (intent.hasExtra(key)) DiagLog.setOption(context, key, intent.getBooleanExtra(key, false))
        }
        // ... --ez uhd_canvas true|false / --es uhd_canvas auto   (Home at the panel's resolution,
        //                                 see UhdCanvas; applies the next time Home starts)
        if (intent.hasExtra("uhd_canvas")) {
            UhdCanvas.choose(context, intent.extras?.get("uhd_canvas") as? Boolean)
        }
        if (intent.hasExtra("update_test")) {
            Updates.testApk = if (intent.getBooleanExtra("update_test", false)) {
                java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, "update-test.apk")
            } else null
        }
        if (intent.getBooleanExtra("update_test_self", false)) Updates.testApk = java.io.File(context.applicationInfo.sourceDir)
        // ... --ez self_compile true   (reinstall the running APK with its dex metadata now, SelfCompile)
        if (intent.getBooleanExtra("self_compile", false)) app.orchard.tv.update.SelfCompile.runNow(context)
        // ... --ez system_compile true   (Android 7-11: have the package manager compile Aerial now, SelfCompile)
        if (intent.getBooleanExtra("system_compile", false)) app.orchard.tv.update.SelfCompile.askSystemNow(context)
        if (intent.getBooleanExtra("check_update", false)) {
            Updates.init(context)
            Updates.checkIfStale(force = true)
        }
        if (intent.hasExtra("keep_adb")) GuardSetup.setKeepAdb(context, intent.getBooleanExtra("keep_adb", false))
        // ... --ei adb_probe_port <port>   (verify the keep_adb toggle without closing a working
        //                                 link, until Aerial restarts; issue #454)
        if (intent.hasExtra("adb_probe_port")) GuardSetup.adbProbePort = intent.getIntExtra("adb_probe_port", 5555)
        if (intent.hasExtra("guard_off_in_standby")) GuardSetup.setOffInStandby(context, intent.getBooleanExtra("guard_off_in_standby", false))
        if (intent.hasExtra("own_screensaver")) GuardSetup.setOwnScreensaver(context, intent.getBooleanExtra("own_screensaver", false))
        // aerial, photos, clock, videos or system.
        intent.getStringExtra("screensaver")?.let { key ->
            Wallpapers.init(context)
            ScreensaverMode.entries.firstOrNull { it.key == key }?.let { Wallpapers.chooseScreensaver(it) }
        }
        // ... --es info_event cricket --es id <match> --es text 'IND 245/4 (38.2) v AUS 296' --ei ttl 180
        //       [--ez banner true --es banner_text 'Wicket! ...']
        //     --es info_event clear [--es id <match>]   (one line, or all of them)
        //                                 (sent by the owner's Raspberry Pi: a line under the clock until
        //                                 ttl seconds pass, two at most, newest first; with banner, also
        //                                 over the app in front, one a minute at most. Ignored while
        //                                 Personalize's home server is off; the card follows its card
        //                                 rows, CardRules. See docs/HOME-SERVER.md)
        intent.getStringExtra("info_event")?.let { kind ->
            val id = intent.getStringExtra("id")?.takeIf { it.isNotBlank() }
            val now = System.currentTimeMillis()
            if (kind == "clear") {
                app.orchard.tv.info.InfoLines.clear(id)
                resultData = "info_event=clear ${id ?: "all"}"
                return
            }
            AerialSettings.init(context)
            AerialSettings.noteHomeServer(now)
            if (!AerialSettings.homeServer) { resultData = "info_event=$kind ignored: home server is off in Personalize"; return }
            val text = intent.getStringExtra("text")?.takeIf { it.isNotBlank() }
            if (text == null) { resultData = "info_event: no text"; return }
            val line = app.orchard.tv.info.InfoLines.Line(
                id ?: kind, kind, text, now + intent.getIntExtra("ttl", 180).coerceIn(5, 6 * 3600) * 1000L, now,
            )
            app.orchard.tv.info.InfoLines.put(line)
            val elapsed = android.os.SystemClock.elapsedRealtime()
            val banner = CardRules.allowed(CardRules.Kind.Info, intent.getBooleanExtra("banner", false)) &&
                !HomeGuardService.homeInFront && elapsed - lastInfoBanner > 60_000L
            if (banner) {
                val mark = app.orchard.tv.info.InfoLines.mark(kind)
                fun unmarked(t: String) = mark?.let { t.removePrefix(it).trim() } ?: t
                val bannerText = intent.getStringExtra("banner_text")?.takeIf { it.isNotBlank() }?.let(::unmarked)
                // The card: the moment over the live line (the line itself when the moment is all there is).
                val shownCard = HomeGuardService.showInfoCard(
                    mark, bannerText ?: unmarked(text), unmarked(text).takeIf { bannerText != null && it != bannerText },
                )
                val shown = bannerText?.let { t -> mark?.let { "$it  $t" } ?: t } ?: line.shown
                if (shownCard || HomeGuardService.showBanner(shown)) lastInfoBanner = elapsed
            }
            resultData = "info_event=$kind id=${line.id} banner=$banner"
            return
        }
        // ... --es sky_event plane --es name 'IndiGo 6E 2135' [--es from Bengaluru --es to Delhi]
        //       --ei alt_m 2400 --ef bearing 45 [--es type A320] [--ez notable true] --ei ttl 60
        //       [--es from_code BLR --es to_code DEL --ei elev 18 --es reason big_jet --es vs up|down]   (for the card)
        //     --es sky_event iss|tiangong|starlink --ei in_min 8 --ef bearing 260 [--ez notable true] [--ei max_alt 67]
        //       [--ei elev 34] [--ei count 40] --ei ttl 600   (0 min: passing now, bearing and elev where it
        //                                 is; count: a Starlink train's satellites, for its card)
        //     --es sky_event clear
        //                                 (sent by the owner's Raspberry Pi, which watches ADS-B and the
        //                                 ISS: a line under the clock until ttl seconds pass; a notable
        //                                 one also as a card over the app in front: a plane the owner can hear
        //                                 (CardRules.heard; [--ez heard true] [--es hex <icao>] from the Pi) every
        //                                 time, once a pass; another notable plane one per 10 minutes; the ISS
        //                                 each time the Pi says notable,
        //                                 which it does twice a pass: 5 minutes before and overhead.
        //                                 Ignored while Personalize's home server is off; cards follow
        //                                 CardRules: plane cards "all" also card a plane not notable)
        intent.getStringExtra("sky_event")?.let { kind ->
            AerialSettings.init(context)
            if (kind != "clear") {
                AerialSettings.noteHomeServer(System.currentTimeMillis())
                if (!AerialSettings.homeServer) { resultData = "sky_event=$kind ignored: home server is off in Personalize"; return }
            }
            val until = System.currentTimeMillis() + intent.getIntExtra("ttl", 60).coerceIn(5, 3600) * 1000L
            val bearing = intent.getFloatExtra("bearing", 0f).toDouble()
            val event = when (kind) {
                "plane" -> app.orchard.tv.sky.SkyEvent.Plane(
                    intent.getStringExtra("name").orEmpty().ifBlank { "?" },
                    intent.getStringExtra("from")?.takeIf { it.isNotBlank() },
                    intent.getStringExtra("to")?.takeIf { it.isNotBlank() },
                    intent.getIntExtra("alt_m", 0), bearing,
                    intent.getStringExtra("type")?.takeIf { it.isNotBlank() },
                    intent.getBooleanExtra("notable", false), until,
                    fromCode = intent.getStringExtra("from_code")?.takeIf { it.isNotBlank() },
                    toCode = intent.getStringExtra("to_code")?.takeIf { it.isNotBlank() },
                    elevation = if (intent.hasExtra("elev")) intent.getIntExtra("elev", 0) else null,
                    reason = intent.getStringExtra("reason")?.takeIf { it.isNotBlank() },
                    vertical = intent.getStringExtra("vs")?.takeIf { it == "up" || it == "down" },
                )
                else -> app.orchard.tv.sky.SkyEvent.Body.of(kind)?.let { body ->
                    app.orchard.tv.sky.SkyEvent.Satellite(
                        body, intent.getIntExtra("in_min", 0), bearing, intent.getBooleanExtra("notable", false), until,
                        maxAltitude = if (intent.hasExtra("max_alt")) intent.getIntExtra("max_alt", 0) else null,
                        elevation = if (intent.hasExtra("elev")) intent.getIntExtra("elev", 0) else null,
                        count = if (intent.hasExtra("count")) intent.getIntExtra("count", 0) else null,
                    )
                }
            }
            app.orchard.tv.sky.SkyEvents.current = event
            val text = event?.let { app.orchard.tv.sky.Tonight.eventText(context, it) }
            val now = android.os.SystemClock.elapsedRealtime()
            // A plane the owner can hear gets its card every time, once a pass (CardRules.heard): known
            // by its ICAO hex if the server sends one, else by its name, flight and type. Any other
            // plane the server marks notable, one card per 10 minutes.
            val plane = event as? app.orchard.tv.sky.SkyEvent.Plane
            val heard = plane != null && CardRules.heard(
                plane.altitudeM, plane.elevation, plane.reason, intent.getBooleanExtra("heard", false), AerialSettings.heardMeters,
            )
            val planeKey = plane?.let { p ->
                intent.getStringExtra("hex")?.takeIf { it.isNotBlank() }?.lowercase()
                    ?: listOf(p.name, intent.getStringExtra("flight").orEmpty(), p.type.orEmpty()).joinToString("|")
            }
            val due = when {
                event is app.orchard.tv.sky.SkyEvent.Satellite -> true
                heard && planeKey != null -> CardRules.heardDue(heardCards, planeKey, now)
                else -> now - lastSkyBanner > CardRules.PASS_MS
            }
            val cardKind = if (plane != null) CardRules.Kind.Plane else CardRules.Kind.Satellite
            val banner = event != null && CardRules.allowed(cardKind, event.notable, heard) && !HomeGuardService.homeInFront && due
            // The card where it can be drawn (Android 8+), the plain banner before.
            if (banner && text != null && (HomeGuardService.showSkyCard(event!!) ||
                    HomeGuardService.showBanner((if (plane != null) "\u2708\uFE0E  " else "\u2726  ") + text))) {
                if (plane != null) lastSkyBanner = now
                if (heard && planeKey != null) heardCards[planeKey] = now
            }
            resultData = "sky_event=$kind banner=$banner heard=$heard ${text.orEmpty()}"
            return
        }
        // ... --es sky_place '12.9716,77.5946'   (the exact place the sky is worked out for, latitude and
        //                                 longitude, kept on this TV only so the coordinates are not in the
        //                                 repository; '' goes back to the weather's city. The reply names
        //                                 the place in use.)
        intent.getStringExtra("sky_place")?.let { text ->
            Wallpapers.init(context)
            val ok = app.orchard.tv.sky.SkyPlace.set(context, text)
            if (ok) Wallpapers.skyPlaceChanged()
            val (lat, lon) = app.orchard.tv.wallpaper.SkyHills.place()
            resultData = "sky_place=$lat,$lon${if (ok) "" else " (not changed: '$text' is not 'lat,lon')"}"
            return
        }
        // ... --ez sky_calendar true   (the next 60 days of the night sky for that place, one event per
        //                                 line in English: meteor shower peaks, full and new moons, the
        //                                 Moon and planets close together, oppositions, eclipses seen
        //                                 from here; for the Raspberry Pi and for debugging)
        if (intent.getBooleanExtra("sky_calendar", false)) {
            Wallpapers.init(context)
            val (lat, lon) = app.orchard.tv.wallpaper.SkyHills.place()
            val from = app.orchard.tv.wallpaper.SkyHills.pinnedMs ?: System.currentTimeMillis()
            resultData = "sky_calendar place=$lat,$lon\n" +
                app.orchard.tv.sky.Upcoming.calendar(from, lat, lon, java.time.ZoneId.systemDefault())
            return
        }
        // ... --es sky_at 06:30 | 2026-12-13T23:00   ("Hills, Through the Day" and the sky line for
        //                                 that time, to preview them; '' goes back to now. Until
        //                                 Aerial restarts.)
        intent.getStringExtra("sky_at")?.let { at ->
            Wallpapers.init(context)
            // "HH:mm" today, or "yyyy-MM-ddTHH:mm" another day (a shower's night, a moonlit one).
            // A time it cannot read changes nothing (and must not throw: this runs in Aerial's process).
            val pinned = at.takeIf { it.isNotBlank() }?.let {
                runCatching {
                    (if ('T' in it) java.time.LocalDateTime.parse(it) else java.time.LocalDate.now().atTime(java.time.LocalTime.parse(it)))
                        .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrElse { resultData = "sky_at: not a time: $at (HH:mm or yyyy-MM-ddTHH:mm)"; return }
            }
            app.orchard.tv.wallpaper.SkyHills.pinnedMs = pinned
            Wallpapers.rotateIfDue()
            resultData = "sky_at=${at.ifBlank { "now" }}"
            return
        }
        // ... --es wallpaper aerial:live   (choose a wallpaper by id, as the phone page does, for
        //                                 measuring with a film; the reply names the one before
        //                                 and the aerial quality, to put the owner's back. ""
        //                                 only reports them.)
        intent.getStringExtra("wallpaper")?.let { id ->
            Wallpapers.init(context)
            AerialSettings.init(context)
            val before = Wallpapers.selectedId
            if (id.isNotEmpty()) Wallpapers.select(id)
            resultData = "wallpaper_before=$before aerial_quality=${AerialSettings.aerialQuality.key}"
            return
        }
        // ... --es skip_layers picture,plate   (parts of Home left undrawn until Aerial restarts, to
        //                                 find what a slow TV's frames cost; see DiagLayers)
        intent.getStringExtra("skip_layers")?.let { list ->
            resultData = "skip_layers=" + DiagLayers.skip(list).joinToString(",")
            return
        }
        // ... --es effects auto|full|lite / --es aerial_quality auto|1080p|4k|dolby_vision
        //                                 (as in Personalize; for comparing frame times of each)
        intent.getStringExtra("effects")?.let { key ->
            AerialSettings.init(context)
            Effects.entries.firstOrNull { it.key == key }?.let(AerialSettings::chooseEffects)
        }
        intent.getStringExtra("aerial_quality")?.let { key ->
            AerialSettings.init(context)
            AerialQuality.entries.firstOrNull { it.key == key }?.let(AerialSettings::chooseAerialQuality)
        }
        // Opt-in for an input ("*" = any recognized Apple TV input). Empty input disables.
        // Optional player and current-input setting key allow testing other firmware routes.
        val cecKeys = listOf("cec_home_input", "cec_home_player", "cec_home_input_setting").filter { intent.hasExtra(it) }
        if (cecKeys.isNotEmpty()) {
            val edit = context.getSharedPreferences("system", Context.MODE_PRIVATE).edit()
            for (key in cecKeys) edit.putString(key, intent.getStringExtra(key)?.takeIf { it.isNotBlank() })
            edit.commit()
            HomeGuardService.refreshCecHome()
        }
        GuardSetup.ensureEnabled(context)
        // After what the card settings above said, which this line would otherwise replace.
        resultData = (cardReply?.let { "$it " } ?: "") +
            "keep_adb=${GuardSetup.keepAdb(context)} guard_off_in_standby=${GuardSetup.offInStandby(context)}" +
            (GuardSetup.keepAdbEnded(context)?.let { " keep_adb_ended=($it)" } ?: "")
    }

    private companion object {
        /** When a plane's card last showed over an app, in elapsed time: one per 10 minutes, for a plane not heard. */
        @Volatile var lastSkyBanner = Long.MIN_VALUE / 2

        /** Heard planes that had their card, by hex (or name, flight and type), when (elapsed): one card a pass. Main thread only. */
        val heardCards = HashMap<String, Long>()

        /** When an info line's banner last showed, in elapsed time: one a minute. */
        @Volatile var lastInfoBanner = Long.MIN_VALUE / 2
    }
}

# Home server features

Some of what Aerial shows comes from a **home server**: a computer on the same network as the TV
that watches the sky and the news for you and tells the TV about it. The owner's is a Raspberry Pi
(its code lives in a separate repository, `~/code/rpi`, not here). Without a home server these
features simply never appear; everything else in Aerial works the same.

## What needs it and what does not

| Feature | Where it shows | Needs a home server |
|---|---|---|
| Plane overhead ("IndiGo (A320) · Bengaluru → Delhi"; where it is going, not its height or direction) | line under the large clock; card over apps | **yes** |
| ISS, Tiangong, Starlink train passes | line under the large clock; card over apps | **yes** |
| Live scores and other updates (cricket) | up to two lines under the large clock; card over apps for key moments | **yes** |
| Tonight's sky (meteor shower, planets up, next event) | line under the large clock | no, worked out on the TV |
| Names in the sky (planets, Moon, a shower's radiant) | the "Hills, Through the Day" wallpaper | no |
| Sunrise and sunset | end of the large clock's weather row | no |

The TV works the sky out from the weather's city, or from an exact place set on the phone page
(see "Sky location" below). Neither needs the home server.

## What the home server must do

Aerial never connects to the home server and adds no server address anywhere. The server pushes to
the TV over **ADB**, with the same broadcast Aerial's other ADB settings use:

```bash
adb -s <tv-ip>:5555 shell am broadcast -a app.orchard.tv.CONFIG \
  -n app.orchard.tv/.guard.ConfigReceiver <extras>
```

So the server needs:

1. **Network ADB enabled on the TV**, and kept on: `--ez keep_adb true` makes Home Guard switch ADB
   back on when the firmware turns it off (see `docs/HANDOFF.md`).
2. **The server's ADB key accepted on the TV** once (the TV asks on screen the first time).
3. **One ADB server only.** A second machine running `adb` against the same TV (a laptop, say)
   takes the connection, and the home server's broadcasts fail with "device offline" until that
   one is stopped (`adb kill-server`).
4. **Home Guard running** (the accessibility service) for cards over apps. Cards need Android 8 or
   later; before that a plain line at the top of the screen is shown instead.

### Messages

All are documented in full above each handler in `guard/ConfigReceiver.kt`. In short:

| Extra | What it is |
|---|---|
| `--es sky_event plane --es name … --ei alt_m … --ef bearing … [--es type, flight, hex, from, to, from_code, to_code, reason, vs] [--ei elev] [--ez notable true] [--ez heard true] --ei ttl S` | A plane over the house |
| `--es sky_event iss\|tiangong\|starlink --ei in_min N --ef bearing AZ [--ei max_alt M] [--ei elev E] [--ei count C] [--ez notable true] --ei ttl S` | A satellite pass: `in_min 0` while it is passing |
| `--es sky_event clear` | Takes the plane or satellite away |
| `--es info_event cricket --es id … --es text … [--ez banner true --es banner_text …] --ei ttl S` | A line of live information; `banner` asks for a card |
| `--es info_event clear [--es id …]` | Takes one line (or all) away |

The TV holds **one sky event at a time**: a new plane replaces a satellite and the other way round,
so the server decides which matters more. Lines go when `ttl` runs out.

**Every plane you can hear gets a card, once a pass** (`CardRules.heard`). A plane counts as heard
when the server says so (`--ez heard true`), when it is very low (`reason very_low`, below 1,000 m),
or when its straight-line distance from the house, `alt_m / sin(elev)`, is within 5 km
(`--ei heard_m 4000` changes that; `alt_m` is above the house's ground). The TV remembers each heard
plane for 10 minutes so the server's next updates of the same pass do not card it again: by its ICAO
`--es hex` when the server sends one, else by its name, `flight` and type. Other cards are
rate-limited: a plane that is notable but not heard at most every 10 minutes, an info card at most
every minute, a satellite card whenever the server marks the pass notable. On Home itself there is
no card (nothing moves there): the plane is the line under the clock.

## Settings

Personalize → **Sky and home server** on the TV, and the **More** tab of the phone page, have the
same switches. A row only shows where it changes something, as elsewhere in Personalize.

| Setting | Values | Default | Shows when |
|---|---|---|---|
| Tonight's sky | On, Off | On | the large clock is chosen |
| Sunrise and sunset | On, Off | On | the large clock and the weather are on |
| Names in the sky | On, Off | On | "Hills, Through the Day" is the wallpaper |
| Sky location (phone page only) | weather city, or an exact `lat, lon` | weather city | always |
| Home server | On, Off | On | always |
| Cards over apps | On, Off | On | Home server is on |
| Planes | Notable (heard + marked), All, Off | Notable | cards over apps are on |
| Satellites | On, Off | On | cards over apps are on |
| Scores and updates | On, Off | On | cards over apps are on |
| Position | the four corners | Bottom right | cards over apps are on, Android 8+ |
| Size | Small, Medium, Large | Medium | cards over apps are on, Android 8+ |

How they fit together (`guard/CardRules.kt`):

- **Home server off**: Aerial ignores every `sky_event` and `info_event` (the broadcast's reply says
  so), and what was showing goes at once, under the clock and over apps. The TV's own sky features
  are not affected. The time of the last message is still noted, so Personalize can show whether a
  server is sending at all.
- **Cards over apps off**: nothing from the home server is drawn over other apps; the lines under
  the clock stay. **Kids mode's time warnings are not part of this switch** and always show: a
  setting about looks must not be a way round a parental control.
- **Each kind** (planes, satellites, scores) only matters while both switches above are on.
  Turning *Cards over apps* on while all three kinds are off brings the kinds back to their
  defaults, so "on" always shows something.
- **Names in the sky off**: the wallpaper draws the planets and the Moon without names, and the
  line under the clock names them instead (what is drawn and named is never also said in words).
- A row that is hidden keeps its value for when it shows again.

The same settings can be sent over ADB (for the home server to set up a TV):

```
--ez sky_line|sky_names|sun_times|home_server|over_apps|satellite_cards|info_cards true|false
--es plane_cards all|notable|off   --es card_corner top_left|top_right|bottom_left|bottom_right
--es card_size small|medium|large   --es sky_place 'lat,lon'   ('' goes back to the weather city)
--ei heard_m 5000   (how near a plane must be to count as heard; 0 goes back to 5 km)
```

## Sky location

The exact place the sky is worked out for is stored on the TV only (`sky/SkyPlace.kt`), never in
this repository: set it on the phone page (More → Sky → Sky location) or with `--es sky_place`.
The phone page cannot read the phone's GPS (browsers only allow that on HTTPS pages, and the TV's
page is plain HTTP on the home network), so it is typed as latitude and longitude.

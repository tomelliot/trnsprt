# Decisions

Design choices are in `design/`. This file holds the rest.

## Versions

Latest stable on 13 December 2026: AGP 9.5.3 (Kotlin support built in), Gradle 9.9.4, Kotlin 2.5.0, JDK 25, Compose BOM 2026.12.00, Glance 1.2.0, Benchmark and Baseline Profile 1.5.0, Coroutines 1.11.0, OkHttp 5.5.1, Roborazzi 1.82.0, Robolectric 4.18.1. The full list is in `gradle/libs.versions.toml`. compileSdk 37.2, targetSdk and minSdk 37, the API level of the target phone.

## Owner decisions

| Subject | Decision |
|---|---|
| Home, Station | Direction C: departures as bubbles on a time axis |
| Lanes | One component for Home, Station and the widget: badge, axis, direction name above the axis |
| Bubbles | Centred on their time, so `10` sits on the 10-minute line |
| Search | Direction B: field on the keyboard, best match at the bottom |
| Shortcut widget | Direction B: station name and line badges |
| Departures widget | Lanes. Bubbles show `:32`, the scale shows full hours |
| Distance to a station | Metres without a direction arrow. This replaces the bearing arrow of the brief |
| Favourites | One direction of one line. Favourites of one stop share a block on Home. There is no favourite for a whole station, which replaces the brief |
| One trip, two stops of a station | Counts once when the calls are at most 5 minutes apart. Both the pipeline and the matcher do this. Without it 212 stations showed the same bus twice |
| Symbols page | Linked only from the first row of About. One full lane first, then each mark alone, grouped by place |
| Line highlight on the map | A station shows the normal lanes and fades other lines. One line shows its departures along its route. Bubbles for all lines at once were tried: at Alexanderplatz 36 departures kept their number and 40 became dots, and 15 of the 24 next departures were among the dots. Arrival times at the following stops were tried too and dropped |
| Launcher icon | Same family as the dctnry icon. Option B of `design/logo/sheet.png`: a `t` with the umlaut on the right |

## Transit data

- **Zones A and B** come from `zone_id` in `stops.txt` (prefix 5555 and 5656). Checked against the city boundary. A polygon would need a second source.
- **Modes** come from `route_type`. RE, RB, FEX and long-distance names are dropped, and S-Bahn is limited to its operator.
- **Directions** come from the order of stations, not from `direction_id`. The feed uses `direction_id` inconsistently on S2, 37 and M10, among others.
- **A direction** is a side of a line at a station, named after the most common terminus. Short workings stay in it and name their own terminus. U2 to Ruhleben, Olympia-Stadion and Theodor-Heuss-Platz is one lane.
- **Colours**: U-Bahn and S-Bahn from the feed, tram from vbb-line-colors 1.0.5 (ISC), bus purple. Replacement buses take the colour of their line. Text is black where white has a contrast below 3:1.
- **The database is deterministic**: same feed, same bytes. The build date is in a file next to it.
- **Timetable format**: stop patterns and packed trip lists, inverted per station. 7.4 MB instead of 40 MB or more for plain rows, and one station is two indexed reads.
- **Time** counts from noon minus 12 hours, as GTFS defines it, so the days of the clock change are right.

## Real time

- **Station IDs**: the API uses the same stop IDs as the feed. The fixtures of 26 stations match in 1465 of 1465 departures. The pipeline stores the ID to query per station. 35 stations need two queries.
- **Product filters** work on the departures endpoint but are missing from its OpenAPI file. The client uses them.
- **Rate**: the service allows 100 requests a minute. The app stays below 80, sends 3 at once, and never asks for a station twice within 30 s. It backs off from 5 s to 5 min on 429, 5xx and timeouts, and follows `Retry-After`. A tap on refresh skips the pause after a timeout, but not one after an HTTP error.
- **Refresh in the app**: a pull on Home or on a station, or a tap on the state icon of a station (turning arrows, clock or struck cloud), fetches the stations on screen at once, like the refresh button of the widget. The pull indicator turns until the answers are in, for at least 0.6 s. The icon stays its small size, and Compose widens its touch area.
- **Time limit**: 7 s for an answer. It was 4 s, and the service sometimes needed longer.
- **Request log**: one line for each request and for each refresh that the app skipped because of a pause or its own limit, in `requests.csv` on the phone. It has the time, tap or automatic, the result, the duration and the size, and no station, because over time the stations show where someone has been. At 512 kB the oldest half goes. About shows the last 7 days and saves the log as a file. Requests without a connection are listed but do not count in the share of answers.
- **Stale** after 45 s without a successful refresh. After 10 min the app shows the timetable only.
- **Alerts** show disruptions and planned work. General notes and lift notices are left out.
- **Provider switch**: Gradle property `realtime` (`vbb` or `fake`). Product flavours would split `assembleRelease` in two.

## App

- **No navigation library**: five screens and a list of strings.
- **The timeline is one drawing per lane.** It reads the clock and the scroll position while drawing, so a tick never recomposes.
- **Dense lanes**: a service without room for its number becomes a dot under the axis.
- **Home shows at most 4 directions per nearby station**, the soonest ones. The choice holds until one of them runs empty, so lanes do not swap on every refresh.
- **Location**: cached position, last known one, then updates for at most 20 s or until 20 m accuracy. This replaces the single fix of the brief, because the owner asked for a view that gets more precise. Distances have a `~` until the position is younger than 60 s and within 50 m. Moves below 25 m do not reorder the list.
- **Favourites** are stored by name and place in a JSON file, and matched again when the feed changes. A favourite without a match stays in the list with a warning icon and a button to remove it.
- **Typeface**: Sofia Sans Semi Condensed (OFL), subset to Latin, 80 kB. It has tabular figures and fits long station names.

## Network map

- **Schematic, computed from the feed.** `network.py` in the pipeline finds which station follows which, gives each section one of eight directions, places the stations near their true distances and orders parallel lines. Nothing is drawn by hand, so each new timetable brings its own map.
- **Own drawing, not SVG.** Android has no SVG renderer, and a picture of the whole city would be redrawn at every zoom. A background thread turns the visible lines into triangles for 1.8 screens. While the map moves, the graphics processor only moves and scales them. Names, badges and the position are drawn for each frame, because they keep their size.
- **Names never blink.** The zoom from which a name has room is computed once for the whole city. Names appear while the map gets larger and stay on their side of the station.
- **Position**: the stations are not on their true places, so the position moves along with the stations around it. The circle is the uncertainty of the fix. Both are ink, because colours belong to the lines.
- **The map shows the lines of today.** Each section has the days on which it is in use. Night buses belong to the day before until 4:00.
- **Buses share one stroke** in purple. With a stroke for each of them, the streets in the centre would be wider than the blocks.

- **The route of a line at a station** comes from the timetable on the phone. Each trip pattern has the minutes to each stop, so walking from neighbour to neighbour along the pattern gives the way to the terminus. The most frequent pattern of the next hour stands for its direction.

## Widgets

- **Clock times, not minutes.** Android does not redraw a widget every minute, and a wrong "3 min" is worse than `:32`.
- **Lanes are drawn as pictures**, one for light and one for dark. Widgets have no canvas and no custom fonts.
- **Refresh** sends a broadcast to a receiver of the app. Glance creates an `ActionCallback` by reflection, and R8 removes its constructor, so the button did nothing in release builds.
- **Feedback of refresh**: a disc while the finger is down, then the arrow turns until the answer is there, for at least 1.5 s. The arrow is an indeterminate progress bar, one of the few views that can move in a widget. A struck cloud next to the time means that the last try failed.
- **Redraw** when the next departure has left, when the live data turns 10 min old, and at least every 5 min. The alarm is exact and does not wake the phone. `USE_EXACT_ALARM` is fine because the app is not in a store.

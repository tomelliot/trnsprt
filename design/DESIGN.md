# Design system

Abfahrt answers one question: when does my next one leave? Position is time. The distance of a bubble from the left edge is the time left, so a glance works before a number is read.

Values are in `tokens.json`. `node design/tools/tokens.mjs` writes them to `tokens.css` and to `Theme.kt`.

## Encoding

| Meaning | Look |
|---|---|
| Live | Bubble filled with the line colour |
| Timetable only, or data too old | Outlined bubble, grey figure |
| Next service that runs | Large bubble |
| Leaves within a minute | Large bubble in ink, `0` |
| Late | `+3` at the corner, amber |
| Early | `−1` in a filled amber chip, because early means hurry |
| Cancelled | Struck figure in its place, red cross |
| Left less than 60 s ago | Small grey disc with an arrow on the now line, then a fade |
| Ends before the usual terminus | Name of its terminus below the bubble |
| No room for the figure | Dot below the axis, red when cancelled |
| Later than the axis | Time at the right end: minutes up to an hour, then `22:41` |

State of the data, next to the station name: turning arrows while it refreshes, a clock when it is too old, a struck cloud when the last try failed, nothing when it is fresh.

State of the position: the section icon pulses while a better one is on its way. Distances have a `~` and steps of 50 m until it is exact.

The Symbols page in the app explains all of this. It starts with one full lane, because the position of a bubble is the main idea. Then it shows each mark alone, grouped by where it appears. The samples use the drawing code of the real screens. The only link is the first row of About.

![Legend](../app/src/test/screenshots/legend-light.png)

## Components

**Lane** (`Lanes.kt`, `Timeline.kt`, `LanePainter.kt` for the widget). 64 dp high. Badge 46 dp, gap 10 dp, then the axis up to the margin. The name of the direction sits above the axis. 30 minutes fill the width, with a line every 10. On Station a drag moves all lanes up to 60 minutes ahead.

**Badge.** 46 × 24 dp. Pill for S-Bahn, rectangle for the rest. Official colour, text black or white by contrast. A bus icon marks a replacement bus.

**Station block.** Name, data state, distance, lanes. The whole block opens the station.

**Bottom bar.** Search and info, in reach of the thumb. The info icon becomes a warning in the last 7 days of the timetable.

**Favourite.** A star in front of the direction name on Station: outline when not set, filled when set. The name and the axis below it are the button.

**Map** (`MapScreen.kt`, `map/`). Lines in their official colours, buses in one purple stroke. Straight, in eight directions, with round corners. A station is light inside with an edge in ink and reaches over all its lines. The selected station is dark inside. Lines out of focus keep a hint of their colour. The bottom bar is the one of Home, with a switch for each mode in place of the icons.

**Departures along a route** (`Along.kt`). The bubbles of a lane on the line itself, for one line at a time. The route is the axis: 30 dp after the station for now, then 11 dp for each minute at every zoom. No room becomes a dot on the line.

**Table on the map** (`MapScreen.kt`). Name and distance stay in place, the lanes below them scroll. The height is three and a half lanes, so the cut lane shows that there are more.

**Refresh on the widget.** A disc under the finger, then the arrow turns once a second until the answer is there. A struck cloud next to the time when the last try failed.

**Alert.** A warning icon below the badge. A tap opens the text in place.

## Tokens

- **Type**: Sofia Sans Semi Condensed. 32, 21, 17, 15, 13 sp. Nothing below 11 sp.
- **Colour**: cool grey ground, near-black ink, amber for time problems, red for cancelled and failed. Every other colour belongs to a line.
- **Motion**: 200 ms in, 150 ms out, 220 ms for a new order, 180 ms for a departure that fades. Only changes of state and work in progress move: arrows turn once a second, and a slanted band of light sweeps over placeholders, at a different moment for each station.
- **Targets**: 48 dp.

## Screens

| Home | Station | Search |
|---|---|---|
| ![Home](../app/src/test/screenshots/home-light.png) | ![Station](../app/src/test/screenshots/station-light.png) | ![Search](../app/src/test/screenshots/search-light.png) |
| ![Home, dark](../app/src/test/screenshots/home-dark.png) | ![Station, dark](../app/src/test/screenshots/station-dark.png) | ![Search, dark](../app/src/test/screenshots/search-dark.png) |

| First position on its way | Position not exact yet | No location |
|---|---|---|
| ![Locating](../app/src/test/screenshots/home-locating-light.png) | ![Refining](../app/src/test/screenshots/home-refining-light.png) | ![No location](../app/src/test/screenshots/home-no-location-light.png) |

| Map | Station on the map | One line at a station |
|---|---|---|
| ![Map](../app/src/test/screenshots/map-light.png) | ![Station](../app/src/test/screenshots/map-station-light.png) | ![Line](../app/src/test/screenshots/map-station-line-light.png) |

Departure states, in the order live, timetable, leaving, late, early, cancelled, left, short working, beyond the axis, beyond the hour, too old:

![Departure states](../app/src/test/screenshots/departure-states-light.png)

Departures widget, live and too old:

![Widget](../app/src/test/screenshots/widget-lanes-light.png)

Motion: [loading](motion/loading-light.gif), [departures](motion/departures-light.gif) at 15 times the speed.

## Process

[Information architecture](IA.md), [round 1](critique/round-1-directions.md), [round 2](critique/round-2.md), [rounds 3 and 4](critique/round-3.md), [logo](logo/sheet.png). Mock-ups are in `mockups/`, their renders in `screens/`.

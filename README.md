<img src="design/logo/icon.svg" width="96" height="96" alt="Abfahrt icon: a black t with two dots on a green circle">

# Abfahrt

Abfahrt shows the next U-Bahn, S-Bahn, tram and bus departures near you in Berlin. The Android app has the complete timetable on your phone, so it works without a connection. With a connection, it also gets live times, delays and cancellations.

<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/home-dark.png"><img src="app/src/test/screenshots/home-light.png" width="24%" alt="Home screen: the next departures at Eberswalder Str. and three stations nearby, as coloured bubbles with minutes"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/station-dark.png"><img src="app/src/test/screenshots/station-light.png" width="24%" alt="Station screen for Alexanderplatz: one row of departures for each line and direction"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/map-rail-dark.png"><img src="app/src/test/screenshots/map-rail-light.png" width="24%" alt="Network map around Alexanderplatz with S-Bahn, U-Bahn and tram lines. Buses are switched off"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/search-dark.png"><img src="app/src/test/screenshots/search-light.png" width="24%" alt="Search for alex: four stations, with Alexanderplatz at the bottom next to the keyboard"></picture>

## Features

### Time axis

Each direction of a line has one row. The left edge is now, and the right edge is 30 minutes from now. Each bubble is a departure, and the number in it is the minutes until that departure. A filled bubble shows a live time. An outlined bubble shows a timetable time. A delay is next to its bubble, for example `+3`.

### Offline use

Stations, the timetable, search and the map work without a connection. Only live times need one. If the live service does not answer, the app shows timetable times and marks the station with an icon.

### Speed

The home screen shows its stations 267 ms after a cold start. This is the median of 15 starts on a Pixel 9a. [PERF.md](PERF.md) has all measurements.

### Network map

The map has straight lines and 45° corners, like the plan on a station wall. It shows the lines that run today. You can hide S-Bahn, U-Bahn, tram or bus lines.

The map opens with about one kilometre around you. A dot shows your position, and a circle shows how accurate it is.

Tap a station to see its next departures. Lines with no departure from that station in the next hour fade. Tap a line badge to see only that line, with its departures as bubbles along the route. Later departures are further along the route. If a station has only one line, the bubbles show immediately.

### More features

- Favourites for one direction of a line
- Pull down, or tap the icon next to a station name, to load live times again
- Stations up to 500 m away, with the distance to the nearest platform
- Cancelled trips and trips that end early
- Disruption messages for each line
- A home screen widget that shows departures for your favourites, with a reload button
- A home screen widget with a button for each favourite station
- Light and dark themes

## Requirements

- A phone with Android 17 or later
- About 11 MB for the download
- Location permission, to find stations near you. Search and favourites work without it

The app is not in a store, and there is no ready-made download. To install it, [build it yourself](docs/DEVELOPMENT.md).

## Limits

- Abfahrt covers fare zones A and B only.
- It does not include regional trains or ferries.
- It does not plan journeys, sell tickets or send notifications.
- The timetable is part of the app. The current timetable ends on 11 December 2027. To get a new timetable, you must install a new version of the app.

## Privacy

Abfahrt has no ads and needs no account. It does not send your position.

To get live times, the app sends the stations on your screen to v6.vbb.transport.rest. It keeps a log of these requests on your phone. The log contains the time, duration and result of each request, but not the stations.

## Sources and licences

- Timetable: [VBB](https://www.vbb.de), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- Live times: [v6.vbb.transport.rest](https://v6.vbb.transport.rest), a community service
- Tram colours: vbb-line-colors, ISC
- Typeface: Sofia Sans Semi Condensed, [OFL 1.1](design/fonts/OFL.txt)
- Icons: Material Symbols, Apache 2.0

The code does not have a licence yet. Abfahrt is not a product of VBB or BVG.

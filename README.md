<img src="design/logo/icon.svg" width="96" height="96" alt="Abfahrt icon: a black t with two dots on a green circle">

# Abfahrt

Android app that shows the next U-Bahn, S-Bahn, tram and bus departures near you in Berlin. The complete timetable is on the phone.

<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/home-dark.png"><img src="app/src/test/screenshots/home-light.png" width="24%" alt="Home screen: the next departures at Eberswalder Str. and three stations nearby, as coloured bubbles with minutes"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/station-dark.png"><img src="app/src/test/screenshots/station-light.png" width="24%" alt="Station screen for Alexanderplatz: one row of departures for each line and direction"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/map-rail-dark.png"><img src="app/src/test/screenshots/map-rail-light.png" width="24%" alt="Network map around Alexanderplatz with S-Bahn, U-Bahn and tram lines. Buses are switched off"></picture>
<picture><source media="(prefers-color-scheme: dark)" srcset="app/src/test/screenshots/search-dark.png"><img src="app/src/test/screenshots/search-light.png" width="24%" alt="Search for alex: four stations, with Alexanderplatz at the bottom next to the keyboard"></picture>

## How it is different

Most departure apps show a list of times and load it from a server. Abfahrt draws departures on a time axis and reads them from the phone.

### Time axis

Each direction of a line has one row. The left edge is now and the right edge is 30 minutes from now. A 7 in a bubble means a departure in 7 minutes. Filled bubbles have live times. Outlined bubbles come from the timetable. Delays are next to the bubble, for example `+3`.

### Offline

Stations, timetable, search and map work without a connection. Live times need one. If the live service does not answer, the app shows the timetable and marks the station with an icon.

### Speed

Home shows its stations 308 ms after a cold start. This is the median of 15 starts on a Pixel 9a, measured before the network map was added. [PERF.md](PERF.md) has all measurements.

### Network map

The map has straight lines and 45° corners, like the plan on a station wall. It opens with about one kilometre around you. Your position is a dot, and a circle shows how exact it is. You can hide S-Bahn, U-Bahn, trams or buses. The map shows the lines that run today.

Tap a station to see its next departures. Lines without a departure there in the next hour fade. Tap the badge of a line to see only that line, with its departures as bubbles along the route. A bubble further along the route is a later departure. A station with only one line shows these bubbles at once.

## Also included

- Favourites for one direction of one line
- Stations up to 500 m away, with the distance to the nearest platform
- Cancelled trips, and trips that end early
- Disruption messages for each line
- Home screen widget with the departures of your favourites and a reload button
- Home screen widget with a button for each of your favourite stations
- Light and dark theme

## What you need

- A phone with Android 17 or later
- About 11 MB for the download
- Location permission for stations nearby. Search and favourites work without it

Abfahrt covers fare zones A and B. It has no regional trains, no ferries, no journey planner, no tickets and no notifications. The timetable is part of the app. The current one ends on 11 December 2027. A new timetable needs a new version of the app.

No ads. No account. The app does not send your position. To get live times, it sends the stations on your screen to v6.vbb.transport.rest. It keeps a log of these requests on the phone, with the time, the duration and the result, but without the stations.

The app is not in a store and there is no ready download. To install it, [build it yourself](docs/DEVELOPMENT.md).

## Sources and licences

- Timetable: [VBB](https://www.vbb.de), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- Live times: [v6.vbb.transport.rest](https://v6.vbb.transport.rest), a community service
- Tram colours: vbb-line-colors, ISC
- Typeface: Sofia Sans Semi Condensed, [OFL 1.1](design/fonts/OFL.txt)
- Icons: Material Symbols, Apache 2.0

The code has no licence yet. Abfahrt is not a product of VBB or BVG.

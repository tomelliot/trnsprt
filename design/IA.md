# Information architecture

## Job

"When does my next one leave from here?" Everything else is a detour from that question, so the app has one main screen and three leaves.

## Navigation model

```
Home ── station block ───> Station
  ├──── search ────────────> Search ──> Station
  └──── info icon ─────────> About ──> Symbols
Widget row ────────────────> Station     Shortcut ──> Station
```

- No tabs and no drawer. Home holds both answers (favourites and nearby), so a tab would hide one of them.
- Back always goes one level up. A station opened from a widget goes back to Home.
- Search is an action on Home, placed at the bottom in thumb reach. About is a plain icon, because it is opened a few times a year.

## Home: context logic

1. Find the position: cached position first, then the last known one, then fixes that get more precise, for at most 20 s.
2. Find the nearby list: up to 8 stations with a platform within 500 m, nearest first. Distance is measured to the nearest platform, because Alexanderplatz is 400 m wide.
   While no position is known, placeholders with the shape of stations take its place. A cached or rough position (over 50 m) gives a real list at once, with rounded distances (`~150 m`). The section icon pulses until the search ends.
3. Order the sections:
   - A favourite within 300 m: Favourites, then Nearby.
   - Otherwise: Nearby, then Favourites.
   - No location: Favourites only, plus search. One icon row offers the permission.
4. A station with favourites stays in Nearby with its other directions.
5. The order is fixed while a finger is on the list or the list is scrolled. A new position never moves content under the thumb.

Each station is one block: name, distance, then line-direction lanes. Home shows at most 4 rows per nearby station, chosen by soonest departure and kept in network order, with `+n` for the rest. A favourite is one direction of one line. All favourites of a station share one block, which shows only them.

## Station: grouping

Line first, then direction. Riders pick the line before the platform, and the line badge is the fastest thing to find. Each direction is a lane on a shared time axis. A horizontal drag moves all lanes together.

- Lines are in network order: S, U, tram, bus, night bus, then by number. The order never depends on the clock, so a line stays where it was a moment ago.
- A direction is the side of the line, named after its most common terminus from this station. Short workings stay in their direction and name their own terminus on the departure.
- Lines without a departure in the window are left out, except favourites, which show the clock time of the next departure.
- Alerts belong to a line. The icon sits in the line header and the text opens in place.

## Direction as a concept

A direction is (line, side, main terminus at this station). The VBB feed has several headsigns per side: U2 runs to Ruhleben, Theodor-Heuss-Platz and Olympia-Stadion on the same track. Three separate rows would split one platform into three partial answers, so they are one row.

## State ownership

| State | Owner |
|---|---|
| live, scheduled, delayed, early, cancelled, departed | departure |
| refreshing, stale, failed | station block (Home), station header (Station), widget row group |
| alerts | line |
| timetable near its end | info icon on Home, row in About |
| no location | Nearby section |

# Performance

Measured on 14 December 2026 on a Pixel 9a (Android 17) with the release build: R8 in full mode, baseline profile and startup profile. Two favourites, location on, live data. `tools/bench.sh bench` repeats the measurement.

Two runs are on this page. The first one was before the network map. The second one has the map in the app and in the profile. It has no query times and no full cold start test, because those two tests did not finish.

## Before the network map

| What | Budget | Median | Worst run | |
|---|---|---|---|---|
| Cold start until Home shows its stations (15 runs) | < 400 ms | 308 ms | 395 ms | met |
| Nearby stations, slowest call of a run (8 runs) | < 5 ms | 3.0 ms | 7.3 ms | met in the median |
| Timetable departures, slowest call of a run | < 10 ms | 4.9 ms | 8.7 ms | met |
| Search, slowest keystroke of a run | < 16 ms | 4.4 ms | 6.7 ms | met |
| Scroll Home, late frames | 0 | 0 of 1667 | | met |
| Search, station and back, late or dropped frames | 0 | 24 of about 2960 | | not met |

The query runs start cold: the system has dropped the database from memory, so the first calls read from storage. A call takes 2.1 ms (nearby), 1.3 ms (departures) and 2.0 ms (search) on average. In an earlier run of the same evening one departures call took 38 ms.

## With the network map

The numbers are milliseconds after the deadline of a frame. Below zero is on time.

| What | 95% of frames | 99% of frames | All frames on time |
|---|---|---|---|
| Scroll Home (5 runs) | -3.8 | -1.9 | not counted |
| Search, station and back (8 runs) | -4.6 | -0.9 | not counted |
| Locating, right after a cold start (5 runs) | -4.5 | 9.2 | no |
| Map: open, move, zoom, select a station and a line (8 runs) | -2.3 | 0.5 | no |

| Cold start until the first picture | Starts | Median | Slowest |
|---|---|---|---|
| Before the map | 15 | 289 ms | 375 ms |
| With the map | 5 | 270 ms | 296 ms |

The second row comes from the log of the phone, from a test that stopped after 5 of 15 starts. It does not show when Home has its stations, and 5 starts are too few to call the app faster.

| Work for the map | Average | Slowest call of a run, median | Slowest call of all runs |
|---|---|---|---|
| Build the scene after a tap or a filter change | 83 ms | 187 ms | 196 ms |
| Prepare the scene for drawing | 11 ms | 24 ms | 35 ms |
| Find the routes of the lines at a station | 13 ms | 13 ms | 29 ms |

The scene is built in the background, and the map keeps moving in the meantime. Before the map was in the baseline profile, 95% of its frames finished 0.6 ms before the deadline and 99% at most 3.7 ms after it. The profile did not make building the scene faster (85 ms before).

## Frames that are not on time

From the run before the network map.

| When | Frames | Cause |
|---|---|---|
| The keyboard slides in | 18 dropped, about 2 for each visit to search | Android gets two frames for one refresh of the display and shows one. The app needs 6 to 10 ms for them, so there is no slow work to remove |
| First frame of a new screen | 6 late in 8 rounds | Composition of the new screen. 99% of all frames finish at most 0.1 ms after their deadline, 95% finish 5.6 ms before it |
| First search after an installation | about 3 late, once | The graphics driver compiles its programs. It keeps them afterwards. The `queries` benchmark clears them before each run, `navigate` does not |
| Locating, right after a cold start | 12 of 1197 late | 8 of them belong to the start itself |

## What made the difference

| Change | Before | After |
|---|---|---|
| Station numbers follow the map, so neighbours share database pages. The index answers the distance question alone | nearby 9.2 ms | 2.2 to 3.7 ms |
| Numbers and line badges are laid out once for all screens, and a badge is drawn in one piece | up to 222 text layouts in one frame | from the cache |
| No empty title while a station loads. It made Android load a second font | 3 to 6 ms | 0 |
| A new screen builds its list over three frames, under its fade | 99th percentile 2.0 ms late | 0.1 to 2.2 ms late |
| Clock and scroll position are read only while drawing | | A tick never recomposes |

## Size

| | Budget | |
|---|---|---|
| Database | < 40 MB | 7.5 MB |
| APK | | 11 MB |

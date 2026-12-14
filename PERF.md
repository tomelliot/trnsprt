# Performance

Measured on 14 December 2026 on a Pixel 9a (Android 17) with the release build: R8 in full mode, baseline profile and startup profile. Two favourites, location on, live data. `tools/bench.sh bench` repeats the measurement.

## Result

| What | Budget | Median | Worst run | |
|---|---|---|---|---|
| Cold start until Home shows its stations (15 runs) | < 400 ms | 308 ms | 395 ms | met |
| Nearby stations, slowest call of a run (8 runs) | < 5 ms | 3.0 ms | 7.3 ms | met in the median |
| Timetable departures, slowest call of a run | < 10 ms | 4.9 ms | 8.7 ms | met |
| Search, slowest keystroke of a run | < 16 ms | 4.4 ms | 6.7 ms | met |
| Scroll Home, late frames | 0 | 0 of 1667 | | met |
| Search, station and back, late or dropped frames | 0 | 24 of about 2960 | | not met |

The query runs start cold: the system has dropped the database from memory, so the first calls read from storage. A call takes 2.1 ms (nearby), 1.3 ms (departures) and 2.0 ms (search) on average. In an earlier run of the same evening one departures call took 38 ms.

## Frames that are not on time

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

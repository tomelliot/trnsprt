# Round 3: final

Renders: `final*.png` in `design/screens/`, and the app itself in `app/src/test/screenshots/`.

| Surface | Glance | State | Speed | Hierarchy | Consistency | Restraint | Total |
|---|---|---|---|---|---|---|---|
| Home | 5 | 5 | 5 | 5 | 5 | 4 | 29 |
| Station | 4 | 5 | 5 | 4 | 5 | 4 | 27 |
| Search | 5 | 5 | 5 | 5 | 5 | 5 | 30 |
| About | 4 | 5 | 4 | 4 | 5 | 5 | 27 |
| Shortcut widget | 5 | 4 | 5 | 5 | 5 | 5 | 29 |
| Departures widget | 5 | 5 | 4 | 4 | 5 | 4 | 27 |

## Changes

- All five issues of round 2 are solved.
- The bearing arrow next to the distance is gone, on request of the owner. The app no longer reads the compass.
- New states for the time before and during a position fix: placeholders, then a real list with rounded distances and a pulsing section icon, then exact distances.

## Found with the real timetable

The mock-ups had at most four departures per lane. The Tuesday rush hour at Alexanderplatz has up to fifteen, and pips covered each other. The screenshot tests with the real timetable showed it.

- The lead pip always has its place. The others follow in time order. One that would cover a neighbour becomes a dot under the axis, red when it is cancelled.
- Names of short workings share the space between neighbours and end in an ellipsis.

The Impeccable detector reports one finding, `repeating-stripes-gradient`. It is the 10-minute grid of the axis, which carries meaning, so it stays.

# Round 4: one lane for all surfaces

Asked for by the owner: the line and the direction took too much width on Station, and sizes differed between screens.

| | Home | Station | Widget |
|---|---|---|---|
| Axis began at (dp), before | 140 | 176 | 136 |
| Axis begins at (dp), now | 72 | 72 | 70 |

- The badge is 46 dp wide and shows once per line. The direction name sits above its axis, where the space was empty. Names fit in full.
- Bubbles are centred on their time. Before, the left edge marked the time, so a bubble on the 10-minute line read `8`.
- Home shows the minute scale too.
- Figures in bubbles use proportional digits, which keeps `:48` narrow.
- The wider axis fits a departure every 4 minutes. Dots are now rare.

The HTML mock-ups show the state before this round. The screenshots of the app are the reference from here on.

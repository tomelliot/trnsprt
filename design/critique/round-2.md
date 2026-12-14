# Round 2: chosen directions, refined

Scores from 1 to 5, in the order of the brief: glanceability, clarity of time and state, interaction speed, hierarchy, consistency, restraint. Renders: `round2*.png` in `design/screens/`.

| Surface | Glance | State | Speed | Hierarchy | Consistency | Restraint | Total |
|---|---|---|---|---|---|---|---|
| Home (C) | 4 | 3 | 5 | 4 | 4 | 4 | 24 |
| Station (C) | 4 | 3 | 4 | 4 | 4 | 4 | 23 |
| Search (B) | 5 | 5 | 5 | 5 | 4 | 5 | 29 |
| About (A) | 4 | 4 | 4 | 4 | 5 | 5 | 26 |
| Shortcut widget (B) | 5 | 4 | 5 | 4 | 5 | 5 | 28 |
| Departures widget, tiles | 4 | 3 | 4 | 4 | 3 | 4 | 22 |
| Departures widget, lanes | 4 | 3 | 4 | 4 | 5 | 3 | 23 |
| Departures widget, board | 5 | 4 | 4 | 4 | 3 | 4 | 24 |

## Solved from round 1

- The large pip is the next service that still runs and has not left. Departed and cancelled ones are small.
- Stale data loses the live style: every pip turns to outline.
- A short working names its terminus under the pip.
- Distance never wraps. Station names may take two lines.
- Lanes are 56 dp on Home and 48 dp on Station.
- White text gives way to black on S5, S8 and M5, where its contrast is below 3:1.
- The minute scale stays on screen while the station list scrolls.

## Found in this round

1. P0: cancel and departed icons render as clipped text, because the delta style overrides the icon font.
2. P1: direction names run into the axis on Station ("Hauptbahnhof").
3. P1: clock times in the widget lanes cover their neighbours ("21:29" hides ":35").
4. P1: the clock time beyond the axis is cut at the right edge.
5. P2: the departed mark is too faint to notice.

## Departures widget

The owner chose **lanes** from the three refined variants, with two changes: pips show `:32` only, and the scale shows full hours (`21`, `22`). That also solves issue 3. The short pips fit, and one number per hour is enough to read a clock time.

# Round 1: direction review

Reviewed from the PNG renders at 412x915 and the mock-up source. All light renders were viewed, plus one dark render per surface (home A, station B, search B, about A, departures widget A, shortcut widget C). Contrast ratios are calculated from the tokens and line colours. Tap target sizes come from the CSS. Not tested: interaction, motion, a real device, other screen widths, larger system fonts.

Scores are 1 to 5, multiplied by the weight. They apply to the mock-ups as drawn, before the fixes below. A P0 affects even the winners.

| Surface | Winner | Merge from the others |
|---|---|---|
| Home | A, board | Bottom search from B. Two-line row from Station A. |
| Station | A, line ledger | Line strip and per-departure terminus from B. |
| Search | B, bottom field | Back arrow from A. |
| About | A, fact list (narrow) | Two-fact priority from B. Words for the ambiguous values from C. |
| Departures widget | C, clock times | Station names and the state icons from A. |
| Shortcut widget | B, line colours | Compact spacing from A. Wide 4x1 layout from C as a resize option. |

## Home

| Criterion | Weight | A | B | C |
|---|---|---|---|---|
| Glanceability | x6 | 3 | 3 | 2 |
| Time and state clarity | x5 | 4 | 4 | 2 |
| Interaction speed | x4 | 3 | 3 | 4 |
| Hierarchy | x3 | 4 | 3 | 3 |
| Consistency | x2 | 4 | 3 | 2 |
| Restraint | x1 | 5 | 2 | 2 |
| **Total of 105** | | **75** | **67** | **53** |

**A, board.** The strongest scan: badges on the left edge, large figures in one right-hand column, all five stations in one screen, no boxes. The main fault is in the figure column. U2 Pankow shows a large 0 for a train that has left, while the useful 4 is small. M10 Turmstr. shows a large cancelled 5, while the useful 15 is small. The later times also sit to the left of the next one, so a row reads "4, 9, 0". Search is at the top, against the IA. Rows are exactly 44 dp, which is the minimum.

**B, tiles.** The 40 px figures are the most readable on the surface, but two columns break the single scan line: the eye moves in a zigzag and compares figures at two x positions. It needs much more height, so only four stations show and the fifth is cut. The departed and cancelled faults are the same as in A, and larger. The search button covers the corner of a tile. The long station name pushes the card grid to 412 dp, so the right margin is gone. There is no About action and nothing separates Favourites from Nearby, so 820 m comes before 210 m without a reason.

**C, timeline.** The only direction where the departed train does not take the main position, and the gap between departures is visible. It fails on the rest. All figures have the same size, so the next departure has to be found on an axis. The departed 0 sits partly behind the U2 badge. "Leaving now" has no marker, and live loses its icon. N2 at 00:42 is outside the 30-minute axis, so its lane is empty, which breaks "never blank a number the app already has". The bottom bar adds a Home tab to an app whose IA has no tabs.

**Winner: A.** Merge the bottom search action from B, but as a bar with its own space and not over the list. Use the two-line row from Station A (destination, later times under it, main figure on the right). It fixes the reversed time order, gives the destination the full width and uses the 56 dp row token. Take the rule from C that a departed service never holds the main position.

## Station

| Criterion | Weight | A | B | C |
|---|---|---|---|---|
| Glanceability | x6 | 4 | 3 | 2 |
| Time and state clarity | x5 | 3 | 4 | 2 |
| Interaction speed | x4 | 3 | 3 | 3 |
| Hierarchy | x3 | 5 | 2 | 2 |
| Consistency | x2 | 5 | 3 | 2 |
| Restraint | x1 | 3 | 4 | 3 |
| **Total of 105** | | **79** | **66** | **47** |

**A, line ledger.** Line first, then two directions, in a fixed order, as the IA specifies. One badge per line makes the line easy to find, and the row keeps time order. Departed services are already filtered out of the main figure. Faults: the cancelled 9 for S5 Westkreuz still holds the main position. Short workings are lost: the 18 under Strausberg Nord ends at Mahlsdorf, and the 16 under U2 Ruhleben ends at Theodor-Heuss-Platz, but neither is marked. The direction stars are 40 dp wide. The text starts 3 dp after the badge. With about 130 dp per line, a late bus at Alexanderplatz is several screens away.

**B, one stream.** Answers "what leaves next, whatever it is", which is rarely the question of a rider who knows their line. The rider must scan for a line and direction, and U2 Ruhleben is at row 14. Rows move every minute, against the IA rule that order never depends on the clock. The first row is a departed train. Its good parts: each departure names its own terminus, the departed row fades as a unit, and the line badges are in thumb reach. Those badges are 46x32 dp, which is too small, and more are hidden to the right.

**C, swim lanes.** Shows the pattern of an hour, which the product does not need. Seven destinations are cut ("Strausberg…", "Hackesche…"). Pips overlap (13 and 17 on M4, the departed 0 and 2 on U2). Delays and the S7 alert are missing. Lanes are 42 dp high. The lanes have no place for a direction favourite.

**Winner: A.** Merge the line strip from B as a jump control: a tap scrolls to the line, the target is 48 dp, and it does not filter or reorder. Merge the per-departure terminus from B for short workings.

## Search

For this surface, glanceability means: how fast is the right station recognised?

| Criterion | Weight | A | B | C |
|---|---|---|---|---|
| Glanceability | x6 | 3 | 4 | 4 |
| Time and state clarity | x5 | 4 | 3 | 3 |
| Interaction speed | x4 | 2 | 5 | 3 |
| Hierarchy | x3 | 3 | 4 | 3 |
| Consistency | x2 | 4 | 5 | 3 |
| Restraint | x1 | 5 | 4 | 2 |
| **Total of 105** | | **68** | **85** | **68** |

**A, top field.** Familiar and calm, with a visible back arrow. Results and field are far from the thumb, with about 280 dp of empty space between the last result and the keyboard. Mode icons separate results weakly: two of the four rows show the same single bus icon.

**B, bottom field.** The best match is directly above the field and the keyboard, so the thumb moves least. Line badges identify a station faster than mode icons and use the design system as intended. Faults: "+n" appears only above eight lines, so Alexander-Meißner-Str. shows M41 and silently drops two lines. The list order is reversed, which is correct here but must not reorder on each key press more than the match requires. There is no visible back action.

**C, answer in the results.** Saves a tap when the first match is right. The preview shows 4 of about 20 line-directions, in the order 6, 0, 3, 3, with no sign that it is a subset. A rider who wants U5 gets nothing from it. The card would change on each key press and move the other results. The field has its own style (32 px, underline), there is no back action, and the touch targets are high on the screen.

**Winner: B.** Replace the search icon in the field with the back arrow from A. The field is already recognisable from the caret and the query. Do not merge the preview from C: Station opens from local data, so the saved tap is cheap and the moving list is not.

## About

For this surface, glanceability means: is the real-time feed working, and is the timetable still valid?

| Criterion | Weight | A | B | C |
|---|---|---|---|---|
| Glanceability | x6 | 3 | 4 | 2 |
| Time and state clarity | x5 | 3 | 2 | 5 |
| Interaction speed | x4 | 4 | 4 | 4 |
| Hierarchy | x3 | 3 | 4 | 2 |
| Consistency | x2 | 4 | 2 | 2 |
| Restraint | x1 | 4 | 2 | 4 |
| **Total of 105** | | **70** | **68** | **67** |

**A, fact list.** Uses the system's rows and icons, and it is cheap to build and extend. Without labels, several values are ambiguous. "12 s" can be an age or a response time. The rows "10.12.26 – 11.12.27" and "2026-12-10" are two date rows in two formats. "HTTP 503" reads as the current state although it is an old error. All seven rows have the same weight, so licences compete with status.

**B, two gauges.** The right priority: two facts first, licences last. The tick strip has no scale, so it is not clear if a tick is a request, a minute or a day, and it needs a request history that nothing else uses. The validity bar is 2% filled and shows less than the end date next to it. Most decoration of the three.

**C, colophon.** The clearest wording: "gültig bis", "zuletzt vor 12 s" and "Letzter Fehler 20:14" leave no doubt. It must be read, not scanned, has no visual order, gives no place for a warning on the timetable row, and goes against the minimal text constraint.

**Winner: A, by a small margin.** The three totals are within 3 points, so the merges matter more than the choice. From B: put feed and timetable first, separated from the licences. From C: use short words where a value is ambiguous ("vor 12 s", "bis 11.12.2027"). Put the last error in the feed row as a secondary value, and put the dataset version in the timetable row.

## Departures widget

| Criterion | Weight | A | B | C |
|---|---|---|---|---|
| Glanceability | x6 | 3 | 3 | 3 |
| Time and state clarity | x5 | 2 | 2 | 4 |
| Interaction speed | x4 | 4 | 4 | 4 |
| Hierarchy | x3 | 4 | 3 | 3 |
| Consistency | x2 | 5 | 4 | 3 |
| Restraint | x1 | 3 | 3 | 4 |
| **Total of 105** | | **69** | **64** | **73** |

**A, mini board.** Best match with Home, and the only direction that names the station. The minutes are its fatal fault. The widget cannot redraw every minute, so "0" and "3" are wrong shortly after drawing. The second example makes this visible: the data is from 20:51, but the widget still shows a filled "leaving now" 0 with a live icon. The station name repeats on three rows.

**B, four windows.** The largest figures, so it shows the wrong minute most strongly. The station is missing, so two favourites of the same line at different stations look the same. Tiles also limit the widget to four rows at this height.

**C, clock times.** The only direction that is still true 20 minutes later. The rider compares with the clock on the phone, which costs a subtraction but never misleads. As drawn it loses information: no station, no live icon, no cancelled icon, and the delay has the size and colour of the time. "21:32+2" can be read as 21:34. A longer destination such as "Hackescher Markt" will be cut.

**Winner: C.** From A: name the station once, as a small heading per group, and bring back the live and cancelled icons. Remove the signed delay from the widget. Show the expected time only. When the data is stale, draw all times in the scheduled style.

## Shortcut widget

For this surface, glanceability means: how fast is the right station recognised?

| Criterion | Weight | A | B | C |
|---|---|---|---|---|
| Glanceability | x6 | 3 | 4 | 2 |
| Time and state clarity | x5 | 3 | 4 | 3 |
| Interaction speed | x4 | 4 | 4 | 4 |
| Hierarchy | x3 | 4 | 4 | 3 |
| Consistency | x2 | 4 | 5 | 3 |
| Restraint | x1 | 5 | 4 | 4 |
| **Total of 105** | | **74** | **86** | **62** |

**A, stack of names.** Simple, with 48 dp targets and three stations. "Schönhauser All…" is cut, although it is a common name length in Berlin. The mode icon adds little: two of three rows show the same train, and Alexanderplatz is much more than S-Bahn.

**B, line colours.** Both names fit, and the colours make each station recognisable before the name is read. Targets are 64 dp high. It shows two stations in the height where A shows almost three. Nothing indicates more than four lines, and the white text on S8 is weak (2.9:1).

**C, dock row.** Looks like the app dock, which helps reach, but two of four names are cut at 13 px ("Eberswalder …", "Schönhauser…"), and three of four icons are the same. The row is hard to scan.

**Winner: B.** Use the 6 dp gap and padding from A. Offer the 4x1 shape from C as a resize option, with two B tiles side by side and not four cut names. Limit badges to one row, with S and U first and "+n" for the rest.

## Cross-cutting issues, ranked

P0 blocks the main job. P1 fixes before the final round. P2 fixes in the final round. P3 is polish.

| # | Severity | Issue | Where | Fix |
|---|---|---|---|---|
| 1 | P0 | The largest number is a service the rider cannot take. Departed and cancelled services hold the main figure, and the useful time is small. | Home A and B, Station A (cancelled), departures widget A, B and C (cancelled) | The main figure is always the next service that is neither departed nor cancelled. Pankow: large 4. Turmstr.: large 15. Show the cancelled 5 small with strikethrough and x before the later times. Show the departed 0 small and faded for 60 s, then remove it. |
| 2 | P0 | Relative minutes in a widget become false after a minute and still look live. | Departures widget A, B | Use clock times. Never show "leaving now" in a widget. Drop passed times at each redraw, and schedule a redraw after the first time shown. |
| 3 | P1 | Stale data keeps its live style. A 38-minute-old widget shows bold times, and in A and B also the arcs. The small footer is the only warning. | Departures widget, all | When the data passes its limit, change each figure to the scheduled style and remove arcs and delay. Keep the history icon and time as the cause. |
| 4 | P1 | A short working looks like a full run. A rider to Strausberg takes the train that ends in Mahlsdorf. | Station A and C | Give each affected later time its own terminus, for example "18 Mahlsdorf", and if it is the next service put the terminus in the destination line. |
| 5 | P1 | Home gives the strongest emphasis to a service that cannot be reached. The filled 0 at a station 140 m away, and a 7 at 820 m, need more walking time than is left. | Home A and B | Estimate walking time from the distance. Use the filled block only when the rider is at the station (about 50 m). Draw services under the walking time in a lighter weight, but keep them visible. |
| 6 | P1 | "330 m" wraps to two lines and the station name is cut. | Home, all | Set distance and arrow to no-wrap and no-shrink. Allow the station name a second line. Test with the longest name in the database and at 360 dp. |
| 7 | P1 | Tap targets under 44 dp: direction stars (40 dp wide), line strip badges (46x32), lanes (42), widget refresh (an 18 dp icon with no larger area drawn). | Station A, B, C, departures widget | Use the 48 dp touch token for all. In the widget, make the footer row 48 dp high and the full right end the refresh target. |
| 8 | P1 | Search is at the top of Home A, against the IA and out of thumb reach. The button in B covers departures. | Home A, B | A bottom bar with search and About, with list padding equal to its height. |
| 9 | P2 | Later times are left of the next one, so time runs "4, 9, 0". | Home A, departures widget A | Use the two-line row: later times under the destination, in ascending order. |
| 10 | P2 | The signed delay is ambiguous: "3 +2" can mean 3 or 5 minutes. Early has the same colour as late, although early is the case where the rider misses the service. | All departure rows | The figure always includes the delay. Keep the sign small and next to the live icon, never on the baseline of the figure. Give early a distinct marker, for example the sign in a filled chip. |
| 11 | P2 | Two zeros with almost opposite meaning: thin with an arrow (departed) and filled (leaving now). | Home A and B, Station B | Issue 1 removes the large departed 0. Keep the outward arrow only on the small faded figure. |
| 12 | P2 | White text on some line colours is under 3:1: S8 2.9, S5 3.0, M5 3.0. Others are under 4.5:1, for example U2 4.4 and S42 3.9. Poor in daylight. | All badges, worst at 13 px in Search B and shortcut B | Keep the official background. Use black text where white is under 3:1 (S5, S8 and M5 then reach 7:1). Use at least 15 px in badges. |
| 13 | P2 | No Station mock-up shows refreshing, stale or failed, although the IA puts it in the header. | Station, all | Reserve the place after the station name, as on Home, so that the icon does not move the title. |
| 14 | P2 | Section icons are unclear. The star looks like a button, and the location arrow looks like the bearing arrows. B and C have no section marker. | Home, all | Draw section icons smaller, muted and away from the action positions. Use "my_location" for Nearby, not an arrow. |
| 15 | P2 | Star meaning is unclear on Station: the station star is filled while all direction stars are empty, and up to 20 stars compete with the figures. | Station A | Show direction stars only when set, and set them with a long press or in an edit mode with one entry in the header. If a visible control stays, draw it lighter than the later times. |
| 16 | P2 | Missing states: no location permission, no favourites, no search results, empty widget, expired timetable, large system font. | All | Render these for the winners in the next round. |
| 17 | P2 | Widgets may not render the bundled font and icon font as the app does. The mock-ups assume they do. | Both widgets | Test early on a device. Use vector drawables for icons, and check that the layout holds with the system font. |
| 18 | P3 | Faint ink on the light ground is 4.3:1. This is acceptable for a large figure, too weak for small cancelled times. | Later times, light theme | Darken the faint token to at least 4.5:1, for example #636C79. |
| 19 | P3 | 3 dp between badge and destination, compared with 10 to 12 dp in other rows. | Station A | Use 12 dp, so that Home and Station share one text edge. |
| 20 | P3 | The CC BY credit has no link to the licence. | About, all | Make the licence row open the licence page. |

## Next round

Use one departure row for Home and Station: badge, destination, later times under it, main figure on the right. Use one rule for the main figure: the next service that still runs and has not left. The widget uses the same order with clock times. Issues 1 to 8 must be visible in the final renders, including one row each for departed, cancelled, short working and stale.

## Decision

The owner of the app picked the directions after seeing the renders: **Home C, Station C, Search B (best match at the bottom), shortcut widget B**. This overrides the scores above for Home and Station. The departures widget had no clear winner and went into another round. About has no pick and follows the score: **A**.

The issues found here still count and are solved inside the chosen directions. See [round 2](round-2.md).

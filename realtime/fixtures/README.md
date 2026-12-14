Real responses from `https://v6.vbb.transport.rest/stops/{id}/departures?duration=60&results=400`, captured on 13 December 2026 at about 21:35. The app requests the same endpoint with the same filters.

- `departures-*.json`: full responses, whitespace removed.
- `stop-id-mapping.json`: 26 stations reduced to stop ID, line, product, direction, destination and planned time. It checks that API stop IDs equal GTFS stop IDs.
- `error-unknown-stop.json`: the body of a 404.

Run `./refresh.sh` in this folder to capture them again. Tests that compare fixtures with the bundled timetable are skipped when the fixtures are older than the feed.

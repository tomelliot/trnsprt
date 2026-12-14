# Development

How to build, test and release Abfahrt. The name is a placeholder. What the app does is in the [README](../README.md).

## Build and install

Needs JDK 25, the Android SDK (platform 37.2) and [uv](https://docs.astral.sh/uv/). Set `sdk.dir` in `local.properties`.

Create a signing key once. The `keystore` folder is git-ignored.

```
mkdir -p keystore
keytool -genkeypair -keystore keystore/abfahrt.jks -alias abfahrt -keyalg RSA -keysize 3072 -validity 10000 -dname CN=Abfahrt
printf 'file=abfahrt.jks\npassword=YOUR_PASSWORD\nalias=abfahrt\n' > keystore/keystore.properties
```

```
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Update the timetable

```
cd tools/build-transit
uv run build-transit --refresh
```

Downloads the VBB feed, writes `data/src/main/assets/transit.db` and prints a summary. The same run draws the network map again from the new lines and stops. Then build and install the app. Favourites stay. The app shows a warning icon from 7 days before the timetable ends.

```
uv run build-transit --svg network.svg
```

Writes the map to a picture as well, to look at before a release. `report.json` has the numbers: sections, crossings and how far stations moved from their true places.

`uv run probe-api-groups` finds out which stations need more than one API query. Run it after large changes to the network.

## Real-time source

```
./gradlew :app:assembleRelease -Prealtime=fake
```

`vbb` is the default and uses [v6.vbb.transport.rest](https://v6.vbb.transport.rest). `fake` makes up delays and cancellations without a network. A new source implements `RealtimeProvider` in `:realtime` and gets a name in `App.kt`.

```
curl -sSo realtime/openapi/vbb-v6.json https://v6.vbb.transport.rest/.well-known/service-desc
realtime/fixtures/refresh.sh
```

The first command updates the API description, the second one the recorded responses for the tests.

## Test

```
cd tools/build-transit && uv run pytest
./gradlew testDebugUnitTest
./gradlew :app:verifyRoborazziDebug
```

`:app:recordRoborazziDebug` accepts the current look as the new reference. 
Before each release, with a phone attached and the departures widget on its home screen:

```
tools/check-release.sh
```

Installs the release build, opens the map, selects a line and presses the reload button of the widget. The unit tests cannot replace this: they run without R8, and R8 once removed the code behind that button.

## Measure

```
tools/bench.sh quick
tools/bench.sh profile
tools/bench.sh bench
```

The script keeps the favourites on the phone. The Gradle tasks for the same job uninstall the app. Install the release build again afterwards. Results are in [PERF.md](../PERF.md).

- Run `quick` first, every time. It does each step once, takes about 7 minutes and finds a broken step early. `profile` and `bench` repeat the steps and take much longer. `quick map` tries one test.
- Measure the final version. A prototype needs a second run anyway.
- Record the profile before the benchmarks. The profile tells Android which code to prepare, so it changes the results.
- Leave the phone connected, unlocked and alone.
- After a failure, look at `build/bench/failure.png` before you change anything.

Rules for the steps in `Journey.kt`:

- Wait for a signal, not for silence. `homeReady` and `mapReady` are there when the screen stands still. `waitForIdle()` takes up to 10 s on the map, because the position moves about once a second.
- `dropJobs()` comes before a cold start. A start also draws the widgets in a background job. If a round ends the app before the job is done, Android starts the app again and the next round fails.
- Find an element again before each step. Android replaces the nodes of the map, and an old reference throws `StaleObjectException`.
- Select stations with `By.res("stop")`. The map lists up to 60 stations on the screen by name while a script is connected.

## Layout

| Path | Content |
|---|---|
| `app/` | Screens, widgets, drawing of the map |
| `data/` | Station database, timetable, search, favourites, network map |
| `realtime/` | API client, cache, matching with the timetable |
| `baselineprofile/` | Startup profile and benchmarks |
| `tools/build-transit/` | VBB feed to database and map |
| `tools/bench.sh` | Startup profile, benchmarks and widget pictures on the phone |
| `tools/check-release.sh` | Check of the release build on the phone |
| `design/` | [Design system](../design/DESIGN.md), mock-ups, reviews |

Why things are as they are: [DECISIONS.md](../DECISIONS.md).

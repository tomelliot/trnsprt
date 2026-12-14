# Abfahrt

The next departures of U-Bahn, S-Bahn, tram and bus in Berlin (zones A and B), on a time axis. Stations, lines and the timetable are on the phone. The network adds live times.

The name is a placeholder.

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

Downloads the VBB feed, writes `data/src/main/assets/transit.db` and prints a summary. Then build and install the app. Favourites stay. The app shows a warning icon from 7 days before the timetable ends.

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

`:app:recordRoborazziDebug` accepts the current look as the new reference. With a phone attached:

```
tools/bench.sh profile
tools/bench.sh bench
```

The script keeps the favourites on the phone. The Gradle tasks for the same job uninstall the app. Install the release build again afterwards.

Results are in [PERF.md](PERF.md).

## Layout

| Path | Content |
|---|---|
| `app/` | Screens, widgets |
| `data/` | Station database, timetable, search, favourites |
| `realtime/` | API client, cache, matching with the timetable |
| `baselineprofile/` | Startup profile and benchmarks |
| `tools/build-transit/` | VBB feed to database |
| `tools/bench.sh` | Startup profile, benchmarks and widget pictures on the phone |
| `design/` | [Design system](design/DESIGN.md), mock-ups, reviews |

Why things are as they are: [DECISIONS.md](DECISIONS.md).

## Data

Timetable: [VBB](https://www.vbb.de), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

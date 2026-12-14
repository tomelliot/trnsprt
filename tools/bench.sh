#!/bin/bash
# Runs the startup profile and the benchmarks on the connected phone, and keeps the app's data.
# The Gradle tasks for this uninstall the app afterwards, and the favourites go with it.
#
#   tools/bench.sh quick [test]       walk through everything once, without results. Always before the next two
#   tools/bench.sh profile            record the baseline and startup profiles
#   tools/bench.sh bench [test]       run all benchmarks, or one, for example navigate
#   tools/bench.sh widgets            picture both widgets with the current favourites
set -euo pipefail
cd "$(dirname "$0")/.."
test=app.abfahrt.baselineprofile
remote=/sdcard/Android/media/$test/out
out=build/bench

run() { # variant, test class, more options for the test runner
  local name=$1 task; task=$(printf %s "${name:0:1}" | tr a-z A-Z)${name:1}
  ./gradlew -q ":app:assemble$task" ":baselineprofile:assemble$task"
  for apk in app/build/outputs/apk/"$name"/*.apk baselineprofile/build/outputs/apk/"$name"/*.apk; do adb install -r -t "$apk" >/dev/null; done
  adb shell rm -rf "$remote"
  adb shell am instrument -w -e class "$test.$2" -e additionalTestOutputDir "$remote" ${3:-} "$test/androidx.test.runner.AndroidJUnitRunner" | tee /dev/stderr | grep '^OK' >/dev/null || {
    mkdir -p "$out"
    adb exec-out screencap -p > "$out/failure.png"
    echo "Failed. $out/failure.png shows the screen after it." >&2
    exit 1
  }
  mkdir -p "$out"
  adb pull "$remote" "$out/$(date +%Y%m%d-%H%M%S)-$name" >/dev/null
}

once="-e androidx.benchmark.dryRunMode.enable true"

case ${1:-} in
  quick)
    run benchmarkRelease "Benchmarks${2:+#$2}" "$once"
    [ -n "${2:-}" ] || run nonMinifiedRelease 'Generator#journey' "$once"
    echo "Everything works. Nothing was measured."
    ;;
  profile)
    run nonMinifiedRelease Generator
    from=$(ls -d "$out"/*-nonMinifiedRelease | tail -1)
    to=app/src/release/generated/baselineProfiles
    mkdir -p "$to"
    sort -u "$from/Generator_journey-baseline-prof.txt" > "$to/baseline-prof.txt"
    sort -u "$from/Generator_startup-startup-prof.txt" > "$to/startup-prof.txt"
    ;;
  bench)
    run benchmarkRelease "Benchmarks${2:+#$2}"
    python3 tools/bench_report.py "$(ls -d "$out"/*-benchmarkRelease | tail -1)"
    ;;
  widgets) run benchmarkRelease Widgets; ls "$(ls -d "$out"/*-benchmarkRelease | tail -1)" ;;
  *) sed -n '2,8p' "$0"; exit 1 ;;
esac

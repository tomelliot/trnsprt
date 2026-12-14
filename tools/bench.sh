#!/bin/bash
# Runs the startup profile and the benchmarks on the connected phone, and keeps the app's data.
# The Gradle tasks for this uninstall the app afterwards, and the favourites go with it.
#
#   tools/bench.sh profile            record the baseline and startup profiles
#   tools/bench.sh bench [test]       run all benchmarks, or one, for example navigate
#   tools/bench.sh widgets            picture both widgets with the current favourites
set -euo pipefail
cd "$(dirname "$0")/.."
test=app.abfahrt.baselineprofile
remote=/sdcard/Android/media/$test/out
out=build/bench

run() { # variant, test class
  local name=$1 task; task=$(printf %s "${name:0:1}" | tr a-z A-Z)${name:1}
  ./gradlew -q ":app:assemble$task" ":baselineprofile:assemble$task"
  for apk in app/build/outputs/apk/"$name"/*.apk baselineprofile/build/outputs/apk/"$name"/*.apk; do adb install -r -t "$apk" >/dev/null; done
  adb shell rm -rf "$remote"
  adb shell am instrument -w -e class "$test.$2" -e additionalTestOutputDir "$remote" "$test/androidx.test.runner.AndroidJUnitRunner" | tee /dev/stderr | grep -q '^OK'
  mkdir -p "$out"
  adb pull "$remote" "$out/$(date +%Y%m%d-%H%M%S)-$name" >/dev/null
}

case ${1:-} in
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

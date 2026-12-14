#!/bin/bash
# Installs the release build on the connected phone and tries what only breaks there: R8 removes code that looks unused,
# and the tests run without R8. Needs the departures widget on one of the first five pages of the home screen. Keeps the app's data.
set -euo pipefail
cd "$(dirname "$0")/.."

# The middle of the first element whose description starts like this or that has this resource ID. Empty without one.
find_on_screen() {
  adb exec-out uiautomator dump /dev/tty 2>/dev/null | python3 -c '
import re, sys
for node in re.findall(r"<node [^>]*>", sys.stdin.read()):
    if f"content-desc=\"{sys.argv[1]}" in node or f"resource-id=\"{sys.argv[1]}\"" in node:
        l, t, r, b = map(int, re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", node).groups())
        print((l + r) // 2, (t + b) // 2)
        break' "$1"
}

# Looks for the element for about 20 s and taps it.
tap() {
  local at
  for _ in 1 2 3 4 5 6 7 8; do
    at=$(find_on_screen "$1")
    [ -n "$at" ] && { adb shell input tap $at; return; }
    sleep 2
  done
  fail "'$1' is not on the screen"
}

fail() {
  mkdir -p build/check
  adb exec-out screencap -p > build/check/failure.png
  echo "FAILED: $1. build/check/failure.png shows the screen." >&2
  exit 1
}

crashed() { adb logcat -d -s AndroidRuntime:E GlanceAppWidget:E | grep -A3 "app.abfahrt\|execution failed" || true; }

./gradlew -q :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk >/dev/null
adb shell dumpsys window | grep -q "isKeyguardShowing=true" && fail "The phone is locked"
adb logcat -c

echo "Home, map, search"
adb shell am start -S -n app.abfahrt/.MainActivity >/dev/null
tap map
tap search
sleep 1
adb shell input text alexanderpl
sleep 1
adb shell input keyevent ENTER
tap "only "
sleep 1

echo "Reload on the widget"
adb shell input keyevent HOME
sleep 2
for _ in 1 2 3 4; do
  [ -n "$(find_on_screen refresh)" ] && break
  adb shell input swipe 900 1200 150 1200 200
  sleep 1
done
for _ in 1 2 3; do
  adb logcat -c
  tap refresh
  for _ in $(seq 12); do
    line=$(adb logcat -d -s Widget:I | grep -o "refresh .*" || true)
    [ -n "$line" ] && break
    sleep 1
  done
  [ -z "$(crashed)" ] || fail "$(crashed)"
  [ -n "$line" ] || fail "The button did nothing"
  case $line in "refresh done"*) echo "OK: $line"; exit 0 ;; esac
  echo "The button works, but the live service did not answer. Again."
done
fail "No live data after three tries"

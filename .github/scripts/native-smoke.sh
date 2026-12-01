#!/usr/bin/env bash
# Opens the Anchorwave Android app on a virtual phone and takes screenshots.
set -u
APK="$1"
adb wait-for-device
adb shell input keyevent 82 || true
adb install -r "$APK" || { echo "INSTALL FAILED"; exit 1; }
adb logcat -c
adb shell monkey -p com.anchorwave.android -c android.intent.category.LAUNCHER 1
mkdir -p "$GITHUB_WORKSPACE/shots"
sleep 20
adb exec-out screencap -p > "$GITHUB_WORKSPACE/shots/01-first-open.png"
echo "=== running? ==="; adb shell pidof com.anchorwave.android || echo "NOT RUNNING"
adb logcat -d > "$GITHUB_WORKSPACE/shots/logcat.txt"
echo "=== crash lines ==="
grep -n -E "FATAL EXCEPTION|Fatal signal|UnsatisfiedLink|Process com.anchorwave.android .* has died" "$GITHUB_WORKSPACE/shots/logcat.txt" | head -40
n=$(grep -n "FATAL EXCEPTION" "$GITHUB_WORKSPACE/shots/logcat.txt" | head -1 | cut -d: -f1)
if [ -n "${n:-}" ]; then sed -n "${n},$((n+50))p" "$GITHUB_WORKSPACE/shots/logcat.txt"; fi

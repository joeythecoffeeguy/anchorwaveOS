#!/usr/bin/env bash
# Opens the Anchorwave Android app on a virtual phone, visits each tab, and takes screenshots.
set -u
APK="$1"
OUT="$GITHUB_WORKSPACE/shots"; mkdir -p "$OUT"
adb wait-for-device
adb shell input keyevent 82 || true
adb install -r "$APK" || { echo "INSTALL FAILED"; exit 1; }
adb logcat -c
adb shell monkey -p com.anchorwave.android -c android.intent.category.LAUNCHER 1
sleep 20
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
tap_text() {  # taps the first thing on screen with this text
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY' | while read x y; do adb shell input tap "$x" "$y"; done
import re,sys
t=sys.argv[1]; xml=open('/tmp/ui.xml',encoding='utf-8').read()
for m in re.finditer(r'<node[^>]*?(?:text|content-desc)="%s"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(t), xml):
    a,b,c,d=map(int,m.groups()); print((a+c)//2,(b+d)//2); break
PY
}
echo "=== running? ==="; adb shell pidof com.anchorwave.android || echo "NOT RUNNING"
shot 00-first-open
tap_text "Skip"; sleep 2
shot 01-home
adb shell input tap 540 1500; sleep 2   # play the first row, if the list is there
tap_text "Search"; sleep 3; shot 02-search
tap_text "Library"; sleep 3; shot 03-library
tap_text "Settings"; sleep 3; shot 04-settings
tap_text "Home"; sleep 3; shot 05-home-again
adb logcat -d > "$OUT/logcat.txt"
echo "=== crash lines ==="
grep -n -E "FATAL EXCEPTION|Fatal signal|UnsatisfiedLink|Process com.anchorwave.android .* has died" "$OUT/logcat.txt" | head -20
n=$(grep -n "FATAL EXCEPTION" "$OUT/logcat.txt" | head -1 | cut -d: -f1)
if [ -n "${n:-}" ]; then sed -n "${n},$((n+50))p" "$OUT/logcat.txt"; fi
echo "=== blocked network calls ==="
grep -c "Blocked: Anchorwave does not connect" "$OUT/logcat.txt" || true
grep -o "Blocked: Anchorwave does not connect to [a-z0-9.-]*" "$OUT/logcat.txt" | sort | uniq -c | head -20

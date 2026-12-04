#!/usr/bin/env bash
# Installs the app on the virtual phone, walks through its main screens and saves a picture of each.
set -u
APK="$1"; PKG=com.anchorwave.android
mkdir -p shots
adb install -r "$APK" || { echo "install failed"; adb logcat -d | tail -40; exit 1; }
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell settings put system screen_off_timeout 1800000
adb shell cmd uimode night no || true
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 15; adb devices; adb shell pidof $PKG || { echo 'app not running'; adb logcat -d -b crash | tail -40; }
sleep 25; adb devices

shot() { adb exec-out screencap -p > "shots/$1.png"; echo "saved $1"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml u.xml >/dev/null 2>&1; }
# Taps the first thing on screen whose text (or description) is exactly $1. Returns 1 when it isn't there.
tap() {
  dump
  local xy
  xy=$(python3 - "$1" <<'PY'
import re,sys
want=sys.argv[1]
try: x=open('u.xml',encoding='utf-8',errors='ignore').read()
except Exception: sys.exit(0)
for m in re.finditer(r'<node [^>]*>',x):
    n=m.group(0)
    t=re.search(r' text="([^"]*)"',n); d=re.search(r'content-desc="([^"]*)"',n); b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
    if b and ((t and t.group(1)==want) or (d and d.group(1)==want)):
        a=list(map(int,b.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
  if [ -z "$xy" ]; then echo "not found: $1"; return 1; fi
  adb shell input tap $xy; sleep "${2:-4}"
}
texts() { dump; python3 -c "
import re;x=open('u.xml',encoding='utf-8',errors='ignore').read()
print(' | '.join(sorted(set(t for t in re.findall(r' text=\"([^\"]+)\"',x)))[:60]))" ; }

echo "== first screen"; texts
shot 00-first
# Anything that asks first (a welcome, what's new): move past it.
for b in "Continue" "Got it" "Skip" "Done" "Not now" "Close"; do tap "$b" 2 || true; done
tap "Today" 6 || true
# A sobriety date makes Today look as it does in use: pick the date offered and save it.
tap "Day count" 3 && { tap "Save" 3 || tap "OK" 3 || adb shell input keyevent 4; }
sleep 3; echo "== today"; texts; shot 01-today
adb shell input swipe 540 1700 540 900 400; sleep 3; shot 02-today-picks
tap "Listen" 8 || true; echo "== listen"; texts; shot 03-listen
adb shell input swipe 540 1800 540 700 400; sleep 3; shot 04-listen-more
tap "Search" 6 || true; echo "== search"; texts; shot 05-search
tap "Library" 6 || true; echo "== library"; texts; shot 06-library
tap "Podcasts" 8 && { echo "== podcasts"; texts; shot 07-podcasts; adb shell input keyevent 4; sleep 2; }
# Play something, then open the player.
tap "Listen" 6 || true
tap "Play something for me" 10 || true
shot 08-playing
adb shell input tap 400 2010; sleep 5; echo "== player"; texts; shot 09-player
ls -l shots

# Anchorwave for Android

A quiet, private Android app for recovery talks. No account, no ads, no tracking.

**This app is open source, under the GNU General Public License v3.0 or later (see `LICENSE`).**

## Where it comes from

Anchorwave for Android is built on **[Prism](https://github.com/Yigder/Prism)** by Yigder (Copyright (C) 2026 Yigder, GPL-3.0-or-later). Prism's player, screens and look are the base of this app. Prism's original README is kept as `UPSTREAM-PRISM-README.md`, and its copyright and licence notices stay in the source files.

## What was changed from Prism

- Renamed to Anchorwave (application id `com.anchorwave.android`).
- The home screen is replaced by Anchorwave's list of recovery talks, read from `https://anchorwave.app/api/catalog`.
- Talks play from `https://audio.anchorwave.app/` (or the public Drive file) through Prism's player.
- Work in progress: removing the YouTube Music, Spotify and Last.fm parts, and adding Anchorwave's day counter, check-in, journal, meetings, Companion and live events.

Anchorwave is an independent app. It is not affiliated with, endorsed by or speaking for any fellowship, nor with Google, YouTube or Prism's author.

## Building

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleDebug
```

Needs JDK 21 and Android SDK platform 37.

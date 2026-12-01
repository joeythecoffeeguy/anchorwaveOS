# What Anchorwave hides from Prism (and how to put it back)

Nothing from Prism was deleted. Each item below is switched off in
`app/src/main/java/com/prism/music/data/anchorwave/Features.kt`. Change a line to `true` to bring it back.

| Switch | What it is | Where it shows up |
|---|---|---|
| `PRISM_TOUR` | Prism's tour, "What's new" and Guide | Guide row in Settings → About (the first-run tour is also forced off in `ui/tour/FirstSteps.kt`, `load()`) |
| `DONATION_ASKS` | "Support", "I've supported…", Supporters | Settings → About |
| `UPDATE_CHECK` | "Check for updates" (asks GitHub about Prism's releases) | Settings → About |
| `DESIGN_GALLERY` | Developer design gallery | Settings → About (debug builds) |
| `PLAYBACK_DIAGNOSTICS` | "Is playback working?" self-test and playback log | Settings → About |
| `TALK_MENU` | Which lines the ⋯ menu offers on a talk | `ui/player/PlayerOptions.kt` (filter before `menuLayout`) |

Not behind a switch (changed in place; the old values are in the comments or git history):

- Tabs: default tabs and the "Listen" name are in `data/prefs/Settings.kt` (`NavTab`, `AppSettings.navTabs`).
- Player buttons / lock-screen buttons defaults: `PlayerButton.DEFAULT`, `SessionButton.DEFAULT` in `Settings.kt`.
- The home, search, library and settings screens are replaced by `ui/screens/Anchorwave*.kt`; Prism's originals
  (`HomeScreen`, `SearchScreen`, `LibraryScreen`, `SettingsScreen`) are still in the code, and the routes are in `MainActivity.kt`.
- Only Anchorwave's own servers may be reached: `data/anchorwave/OnlyAnchorwave.kt`.

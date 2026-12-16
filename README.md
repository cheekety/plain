# Plain — a minimalist text launcher for 3-button navigation

An inkOS-style launcher (text only, black & white, no icons) designed for the
**3-button navigation bar**. HyperOS on the Xiaomi 14 turns off gesture navigation
whenever a third-party launcher is the default, so Plain doesn't depend on swipes at all.

```
 12:45
 Tue, 16 Dec  ·  82%



 WhatsApp
 Gmail
 Spotify
 Maps



 phone          apps          camera     <- three on-screen buttons
 ◁               ○               □       <- system nav bar
```

## How it works (no gestures)

| Action | What happens |
|---|---|
| Tap a home app | Opens it |
| **apps** (middle button) | Opens the app list with the search field focused |
| **phone** / **camera** (side buttons) | Open the dialer / camera. Long-press either one to put any app there, or leave it empty |
| Type in search | Filters as you type (start of the name, start of a word, initials like `gm` for *Google Maps*). Opens the app on its own when only one matches. Enter opens the top match |
| Long-press an app in the list | add to home · rename · hide · app info · uninstall |
| Long-press a home app | change · rename · remove · app info · settings |
| Long-press empty space, or **settings** in the app list | Settings |
| Tap the clock / date / battery | Alarms / calendar / battery usage |
| System **Back** | Closes the app list. Does nothing on home |
| System **Home** | Always takes you back to a clean home screen (list closed, search cleared) |

Settings: number of home apps (0–8), alignment, text size, font (light, sans, condensed,
serif, mono), dark / light / follow-system theme, clock / date / battery / status bar on or off,
12/24-hour clock, the two side buttons, auto-keyboard, auto-open on a single match, hidden apps.

Content is padded around the status bar, the 3-button bar and the keyboard, and the
navigation bar uses the same colour as the background (no grey scrim).
Work-profile apps are listed with a `·work` suffix.

## Install on the Xiaomi 14

1. Copy `plain-launcher.apk` to the phone and open it. Allow installs from your file
   manager or browser when HyperOS asks.
   If the installer refuses it, install over USB with `adb install plain-launcher.apk`.
2. Open **Plain**, long-press empty space → **make default**, or go to
   *Settings → Apps → Manage apps → ⋮ → Default apps → Home screen app* and pick Plain.
3. HyperOS switches to the 3-button bar on its own. If it doesn't:
   *Settings → Additional settings → System navigation → Buttons*.

Recommended on HyperOS so the launcher stays in memory: *Settings → Apps → Plain →
Battery saver → No restrictions*, and lock it in Recents.

## Build

Android Studio (Ladybug or newer): open the folder and run. Or from the command line:

```
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

There are no dependencies besides the Android framework and the Kotlin stdlib.
minSdk 30, targetSdk 35. The release build is signed with the debug key so it installs
straight away; set up your own signing config before publishing anywhere.

`build-local.sh` is a fallback that builds a signed APK without Gradle or the Android SDK
(using Ubuntu's `aapt`, `dalvik-exchange`, `zipalign` and `apksigner`, plus `kotlinc`,
Retrolambda and a Java 8 runtime to desugar the Kotlin stdlib's lambdas, which the old
`dx` dexer can't convert on its own).

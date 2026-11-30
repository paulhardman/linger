# Linger for Android

The Google Play version of Linger, a twin of the iPhone app in `../ios`. It needs no server:
audio is processed on the phone with Media3 Transformer and Sonic (pitch-preserving, like
ffmpeg's `atempo`), so it works anywhere, offline.

## What it does

- Pick an audio file, or share one to Linger from Files, Recorder, Drive, Gmail and so on ("Open with" works too)
- Preview at any speed from 70% to 130%. The slider changes playback live, and playback continues with the screen locked
- **Process & Share** renders an `.m4a` named like `interview-75-slower.m4a`, ready to share or save to the phone

## Toolchain (one-time)

```sh
brew install openjdk@17
brew install --cask android-commandlinetools
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=$HOME/Library/Android/sdk
sdkmanager --sdk_root=$ANDROID_HOME "platform-tools" "platforms;android-36" "build-tools;36.1.0"
```

Android Studio works too: open the `android/` folder.

## Build and run

```sh
cd android
./gradlew assembleDebug                       # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Release build

Play needs an Android App Bundle signed with the **upload key**. Google re-signs it
with the app signing key it keeps (Play App Signing).

The upload key is `~/.android-keys/linger-upload.jks`. `android/keystore.properties`
(not committed) holds its path and password. **Back up both files** to a password manager.
If the upload key is lost, Play support can reset it, but that takes a few days.

```sh
cd android
./gradlew bundleRelease                       # app/build/outputs/bundle/release/app-release.aab
```

Bump `versionCode` in `app/build.gradle.kts` before every upload. Play rejects a
code it has already seen.

## Files

| Path | Purpose |
|---|---|
| `app/src/main/java/ie/ph/linger/AudioProcessor.kt` | Offline tempo change and AAC export (Media3 Transformer + Sonic) |
| `app/src/main/java/ie/ph/linger/LingerViewModel.kt` | App state: import, live preview, export |
| `app/src/main/java/ie/ph/linger/LingerScreen.kt` | The single screen, theme, logo |
| `app/src/main/java/ie/ph/linger/PlaybackService.kt` | Preview player; keeps playing with the screen locked, lock-screen controls |
| `app/src/main/java/ie/ph/linger/MainActivity.kt` | Entry point; receives shared and "Open with" files |
| `app/src/main/AndroidManifest.xml` | Package `ie.ph.linger`, share-sheet filters, permissions |
| `app/build.gradle.kts` | SDK levels, version, dependencies, release signing |
| `PlayStore/listing.md` | Play Console text, store settings and App content answers |
| `PlayStore/check_listing.py` | Checks `listing.md` against Play character limits |
| `PlayStore/screenshots/` | Phone screenshots (1080 × 1920) |
| `PlayStore/feature-graphic.png`, `icon-512.png` | Feature graphic (1024 × 500) and hi-res icon |
| `tools/make_screenshots.sh` | Regenerates the screenshots in an emulator |
| `tools/make_feature_graphic.py` | Regenerates the feature graphic and hi-res icon |

The launcher icon is an adaptive vector (`res/drawable/ic_launcher_*.xml`) generated
from the bar geometry in `../tools/make_icons.py`, with a themed (monochrome) layer.

## Screenshot emulator

Play rejects screenshots more than twice as tall as wide, so the emulator uses a 9:16 screen:

```sh
sdkmanager --sdk_root=$ANDROID_HOME "emulator" "system-images;android-35;google_apis;arm64-v8a"
avdmanager create avd -n linger -k "system-images;android-35;google_apis;arm64-v8a" -d pixel_6
# then in ~/.android/avd/linger.avd/config.ini: hw.lcd.width=1080, hw.lcd.height=1920, hw.lcd.density=420
$ANDROID_HOME/emulator/emulator -avd linger &
android/tools/make_screenshots.sh
```

## Differences from the iPhone app

- **Save to device** button after processing. Android's share sheet has no reliable
  "save to Files" target, so the app offers one directly.
- The Share button uses the Android share icon, and the Speed number uses Roboto instead of SF Rounded.

#!/bin/zsh
# Regenerate the Play Store screenshots in android/PlayStore/screenshots/.
#
#     android/tools/make_screenshots.sh
#
# Needs a running emulator with a 1080 × 1920 screen (Play rejects screenshots more
# than twice as tall as wide; see android/README.md). Installs a debug build, then
# launches it with the debug-only LingerDemo* extras (see LingerViewModel.kt).
set -euo pipefail

ANDROID=${0:A:h:h}
REPO=${ANDROID:h}
OUT=$ANDROID/PlayStore/screenshots
WORK=$(mktemp -d /tmp/linger-shots.XXXXXX)
ADB=${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}
PKG=ie.ph.linger

echo "Building…"
(cd "$ANDROID" && ./gradlew -q assembleDebug)
$ADB uninstall $PKG >/dev/null 2>&1 || true   # a release build has a different signature
$ADB install -r "$ANDROID/app/build/outputs/apk/debug/app-debug.apk" >/dev/null

# Clean status bar: 9:41, full battery and signal, no notifications.
$ADB shell settings put global sysui_demo_allowed 1
demo() { $ADB shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter
demo clock -e hhmm 0941
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4
demo network -e mobile hide
demo notifications -e visible false

# Demo audio: the sample clip looped to realistic lengths, with realistic names.
CLIP=$REPO/tools/assets/podcast-clip.m4a
make_audio() {  # name, seconds
    ffmpeg -loglevel error -y -stream_loop -1 -i "$CLIP" -t "$2" -c copy "$WORK/$1.m4a"
    $ADB push "$WORK/$1.m4a" "/data/local/tmp/$1.m4a" >/dev/null
    $ADB shell chmod 644 "'/data/local/tmp/$1.m4a'"
}
make_audio "Spanish Podcast – Episode 12" 1120
make_audio "Guitar Solo Practice" 190

shot() {  # file name, wait seconds, am start extras…
    local name=$1 wait=$2; shift 2
    $ADB shell am force-stop $PKG
    $ADB shell am start -n $PKG/.MainActivity "$@" >/dev/null
    sleep "$wait"
    $ADB exec-out screencap -p > "$OUT/$name"
    echo "wrote $name"
}

mkdir -p "$OUT"
shot 01-start.png 3 --ei speed 90
shot 02-preview.png 4 --ei speed 80 --es LingerDemoFile "'/data/local/tmp/Spanish Podcast – Episode 12.m4a'" --ei LingerDemoSeek 252
# The finished state is below the fold on a phone, so scroll before the screenshot.
$ADB shell am force-stop $PKG
$ADB shell am start -n $PKG/.MainActivity --ei speed 70 --es LingerDemoFile "'/data/local/tmp/Guitar Solo Practice.m4a'" --ez LingerDemoExport true >/dev/null
sleep 8
$ADB shell input swipe 540 1500 540 300 400
sleep 1
$ADB exec-out screencap -p > "$OUT/03-share.png"
echo "wrote 03-share.png"

$ADB shell am force-stop $PKG
demo exit
$ADB shell rm -f "'/data/local/tmp/Spanish Podcast – Episode 12.m4a'" "'/data/local/tmp/Guitar Solo Practice.m4a'"
rm -rf "$WORK"
sips -g pixelWidth -g pixelHeight "$OUT"/*.png | grep -E "pixel" | paste - - | sort -u

#!/usr/bin/env bash
# Installs the debug APK on the CI emulator, loads sample data and screenshots each screen.
set -u
OUT=screens
mkdir -p "$OUT"
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
shot() { sleep "$2"; adb exec-out screencap -p > "$OUT/$1.png"; }
adb shell am start -W -n com.pippet.app/.MainActivity --ez demo true --es tab chat; shot 1-chat 6
for t in tasks insights progress settings; do
  adb shell am start -W -n com.pippet.app/.MainActivity --es tab $t; shot "2-$t" 3
done
adb shell input swipe 540 1700 540 500 300; shot 3-settings-scrolled 2
adb shell am start -W -n com.pippet.app/.MainActivity --es tab progress
adb shell input swipe 540 1700 540 400 300; shot 3-progress-scrolled 2
adb shell am start -W -n com.pippet.app/.MainActivity --es tab insights
adb shell input swipe 540 1700 540 400 300; shot 3-insights-scrolled 2
adb shell am start -W -n com.pippet.app/.MainActivity --es show lock; shot 4-lock 4
adb shell input keyevent KEYCODE_HOME
adb shell am start -W -n com.pippet.app/.MainActivity --es show nudge; shot 5-nudge 4
adb logcat -d -s AndroidRuntime:E > "$OUT/crash-log.txt" || true
ls -la "$OUT"

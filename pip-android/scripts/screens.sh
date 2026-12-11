#!/usr/bin/env bash
# Installs the debug APK on the CI emulator, loads sample data and screenshots each screen.
set -u
OUT=screens
mkdir -p "$OUT"
P=com.pippet.app
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
shot() { sleep "$2"; adb exec-out screencap -p > "$OUT/$1.png"; }
start() { adb shell am start -W -n $P/.MainActivity "$@" > /dev/null; }

# Splash and the setup questions (before Pip is switched on)
adb shell am start -n $P/.MainActivity --es show splash; shot 0-splash 2.6
adb shell am force-stop $P
for s in 0 1 2 3 4 5; do
  adb shell am force-stop $P
  start --es show setup --ei step $s; shot "0-setup-$s" 3
done
adb shell am force-stop $P

# The app with sample data
start --ez demo true --es tab chat; shot 1-chat 6
for t in tasks insights progress settings; do
  start --es tab $t; shot "2-$t" 3
done
adb shell input swipe 540 1700 540 500 300; shot 3-settings-scrolled 2
start --es tab progress
adb shell input swipe 540 1700 540 400 300; shot 3-progress-scrolled 2
start --es show lock; shot 4-lock 4
adb shell input keyevent KEYCODE_HOME
start --es show nudge; shot 5-nudge 4
adb shell input keyevent KEYCODE_BACK
sleep 1
adb shell input keyevent KEYCODE_HOME

# Switch Pip's accessibility service on, then show the floating Pip over another app
adb shell settings put secure enabled_accessibility_services $P/$P.PipService
adb shell settings put secure accessibility_enabled 1
sleep 3
start --es show float; shot 6-floating 6
adb shell input keyevent KEYCODE_HOME
start --es show run; shot 7-floating-running 1.4

adb logcat -d -s AndroidRuntime:E > "$OUT/crash-log.txt" || true
ls -la "$OUT"

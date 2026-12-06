#!/bin/sh
# Builds the debug APK, installs it, grants All Files Access, and pushes the KOReader patch.
set -eu
cd "$(dirname "$0")/.."
JAVA_HOME="${BOOX_JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
export JAVA_HOME
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm enable com.example.booxlockscreen
adb shell appops set com.example.booxlockscreen MANAGE_EXTERNAL_STORAGE allow
adb shell mkdir -p /sdcard/koreader/patches
adb push koreader/2-boox-lockscreen.lua /sdcard/koreader/patches/
adb shell ls -l /sdcard/Pictures/custom_lock.png /sdcard/koreader/patches/2-boox-lockscreen.lua 2>&1 || true

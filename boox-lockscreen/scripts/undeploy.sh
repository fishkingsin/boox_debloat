#!/bin/sh
# Removes the app, the KOReader patch, and the generated screensaver.
set -eu
adb uninstall com.example.booxlockscreen || true
adb shell rm -f /sdcard/koreader/patches/2-boox-lockscreen.lua /sdcard/Pictures/custom_lock.png
adb shell ls /sdcard/koreader/patches /sdcard/Pictures

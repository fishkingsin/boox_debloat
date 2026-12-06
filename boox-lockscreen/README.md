# BOOX Leaf 5 lock screen dashboard

BOOX Lock Dashboard renders a 1264 by 1680 monochrome PNG to `/storage/emulated/0/Pictures/custom_lock.png` on a BOOX Leaf 5. The app runs no foreground service and stays out of the Android Doze whitelist so standby battery draw stays flat.

## What the card shows

The card draws black primary text and rules alongside dark gray (`#444444`) secondary labels and middle rule on a white E-Ink background. Each render writes four blocks from top to bottom:

- Date header with the current day and date.
- Weather line with temperature, sky condition, and feels-like temperature from Open-Meteo, or `Weather offline` when no forecast is cached.
- Reading block with the latest KOReader book title wrapped to up to three lines, a progress bar, completion percentage, and page count.
- Footer with the current battery percentage and an `Updated HH:mm` timestamp.

## Refresh triggers

Four triggers regenerate `/storage/emulated/0/Pictures/custom_lock.png`:

- **Manual refresh.** Tap **Refresh now** in **BOOX Lock Dashboard**. If Wi-Fi is active, the app fetches fresh Open-Meteo weather first, writes the PNG, and updates the preview.
- **Quick Settings tile.** Tap **Lock card refresh** in the notification shade. The app renders locally first with cached weather. If Wi-Fi is active and the cache is missing or at least two hours old, the app queues a one-time weather worker.
- **KOReader patch.** The patch `2-boox-lockscreen.lua` sends an explicit `com.example.booxlockscreen.action.REFRESH` broadcast to `RefreshReceiver`. It sends on `ReaderUI.onFlushSettings` when at least 60 seconds have passed since the last send. Closing a book, suspending, and the flush gesture all call `onFlushSettings`. It also sends on `ReaderFooter.onPageUpdate` or `ReaderFooter.onPosUpdate` when at least 300 seconds have passed and `percent_finished` changed by at least 0.05. The receiver renders locally first and queues the same one-time weather worker when Wi-Fi is active and the cache is stale.
- **Optional periodic refresh.** Turn on **Refresh every 6 hours on Wi-Fi** in **BOOX Lock Dashboard**. This switch is off by default. When enabled, it schedules the six-hour `WorkManager` job `boox-lockscreen-periodic`. That job respects Doze and requires a network connection.

## Deploy and undeploy

You need JDK 21, `adb`, and USB debugging enabled on the Leaf 5. If more than one Android device is connected, set `ANDROID_SERIAL=ea9d290` before each script or pass `-s ea9d290` to `adb`.

To build the debug APK, install it, grant All Files Access through `appops`, and push the KOReader patch, run:

```sh
ANDROID_SERIAL=ea9d290 boox-lockscreen/scripts/deploy.sh
```

To remove the app, the KOReader patch, and `/sdcard/Pictures/custom_lock.png`, run:

```sh
ANDROID_SERIAL=ea9d290 boox-lockscreen/scripts/undeploy.sh
```

To run the host unit test suite, run:

```sh
cd boox-lockscreen
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./gradlew :app:testDebugUnitTest
```

## Set up on the Leaf 5

Complete these steps on the Leaf 5 after `deploy.sh` succeeds:

1. Open BOOX App Optimization and mark **BOOX Lock Dashboard** unfrozen. If KOReader is frozen, mark KOReader unfrozen as well. Keep **BOOX Lock Dashboard** out of the Android Doze whitelist.
2. Confirm the package is enabled over USB:

   ```sh
   adb -s ea9d290 shell dumpsys package com.example.booxlockscreen | grep -m1 "enabled="
   ```

   Expect `enabled=1` or `enabled=0`. A value of `enabled=3` means BOOX froze the package and Android will drop broadcasts.

3. Open **BOOX Lock Dashboard** on the Leaf 5. If the storage banner appears, tap **Grant storage access** and allow All Files Access.
4. Tap **Refresh now**. Confirm the status line updates and the preview card appears.
5. Tap **Set as BOOX screensaver**. If a toast says BOOX refused the broadcast, open BOOX Screensaver settings and select `Pictures/custom_lock.png` once.
6. Add the **Lock card refresh** tile from the BOOX notification shade editor, or add it over USB:

   ```sh
   adb -s ea9d290 shell cmd statusbar add-tile com.example.booxlockscreen/.refresh.RefreshTile
   ```

## Change the weather location

The app defaults to latitude `22.4445` and longitude `114.0222` in Hong Kong. To switch coordinates:

1. Open **BOOX Lock Dashboard**.
2. Enter decimal degrees in **Latitude** and **Longitude**.
3. Tap **Save location**.
4. Connect to Wi-Fi and tap **Refresh now** to fetch weather for the new coordinates.

## Leaf 5 verification checklist

All 38 host unit tests passed. Cold-start broadcast rendering, Quick Settings tile rendering, and Doze and JobScheduler standby checks also passed on a Sharp A201SH Android 12 dev phone, serial `356327480369708`.

The checks below require the BOOX Leaf 5, serial `ea9d290`, and remain open until that device is connected:

1. **Deploy and unfreeze.** Run `ANDROID_SERIAL=ea9d290 boox-lockscreen/scripts/deploy.sh`. Unfreeze **BOOX Lock Dashboard** in BOOX App Optimization. Confirm `enabled=1` in `dumpsys package com.example.booxlockscreen`.
2. **Activity layout and Traditional Chinese rendering.** Start `com.example.booxlockscreen/.MainActivity` and tap **Refresh now**. Pull `/sdcard/Pictures/custom_lock.png` and inspect the 1264 by 1680 PNG for clipping, font alignment, and sharp rules.
3. **BOOX screensaver registration.** Tap **Set as BOOX screensaver** and confirm the toast `BOOX screensaver set to custom_lock.png`. If firmware 4.3.1 blocks `onyx.action.SCREENSAVER`, select `Pictures/custom_lock.png` in BOOX Screensaver settings and record that limit in `docs/superpowers/specs/2026-12-06-boox-leaf5-lockscreen-design.md`.
4. **Sleep-screen decode check.** This open check confirms that BOOX `ImageDream` decodes the overwritten `custom_lock.png` on sleep instead of serving a cached image. Force-stop `com.example.booxlockscreen`. Send the broadcast with `adb -s ea9d290 shell am broadcast -n com.example.booxlockscreen/.refresh.RefreshReceiver -a com.example.booxlockscreen.action.REFRESH -f 32`. Put the Leaf 5 to sleep with `adb -s ea9d290 shell input keyevent 223`. Confirm the sleep screen shows the new `Updated HH:mm` time, or check `adb -s ea9d290 logcat -d | grep -E "decodeFile src|ScreensaverUtils"` for a `decodeFile src=` line after the render. Wake the device with `adb -s ea9d290 shell input keyevent 224`. If BOOX displays an older cached image, the output path needs a redesign before relying on in-place overwrites.
5. **BOOX SystemUI tile support.** Add and click `com.example.booxlockscreen/.refresh.RefreshTile` with `cmd statusbar`. Confirm `rendered via tile` in `adb -s ea9d290 logcat -d -s BooxLock`. If BOOX SystemUI rejects third-party tiles, remove `RefreshTile.kt`, its manifest entry, and `tile_label`.
6. **KOReader patch delivery.** Open a book in KOReader, turn about ten pages, and close the book. Inspect `adb -s ea9d290 logcat -d -s luajit-launcher BooxLock`. Expect `boox-lockscreen: patch loaded`, `boox-lockscreen: sent refresh broadcast`, and `rendered via broadcast`, with no `JNI DETECTED ERROR` and no `Error applying patch`.
7. **Leaf 5 standby hygiene.** Confirm `adb -s ea9d290 shell dumpsys deviceidle whitelist | grep -c booxlockscreen` prints `0`. Confirm `dumpsys jobscheduler` lists no periodic job while the six-hour switch is off. Toggle **Refresh every 6 hours on Wi-Fi** on and confirm `boox-lockscreen-periodic` registers in `dumpsys jobscheduler`. Toggle it off and confirm the job cancels in `dumpsys jobscheduler`. Confirm `dumpsys activity services com.example.booxlockscreen` shows no foreground service.

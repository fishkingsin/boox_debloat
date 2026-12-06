# BOOX Leaf 5 lock screen dashboard

BOOX Lock Dashboard renders a monochrome PNG to `/storage/emulated/0/Pictures/custom_lock.png` on a BOOX Leaf 5. The app runs no foreground service and stays out of the Android Doze whitelist so standby battery draw stays flat.

## What the card shows

The app matches the current system screen rotation and writes 1264 by 1680 in portrait or 1680 by 1264 in landscape. Light mode draws black primary text and dark gray (`#444444`) secondary labels on white. Turn on **Black mode** to invert the card to white primary text and `#BBBBBB` secondary labels on a black E-Ink background.

Each render writes four blocks from top to bottom:

- Top band. When **Reserve space for BOOX clock** is on (default), the app leaves the top 432 px in portrait and 375 px in landscape blank for BOOX's built-in `ImageDream` clock and date overlay, then draws the header rule below it. When **Reserve space for BOOX clock** is off, the app draws its own serif day and date header in the top band.
- Weather block with the active region label beside `WEATHER`, current temperature, sky condition, and feels-like temperature from Open-Meteo, or `Weather offline` when no forecast is cached.
- Reading block with the latest book title wrapped to up to three lines, a progress bar, completion percentage, and page count.
- Footer with the current battery percentage and an `Updated HH:mm` timestamp.

## BOOX native clock overlay

**Reserve space for BOOX clock** is on by default so BOOX's own `ImageDream` digital clock refreshes on screen during Doze without waking **BOOX Lock Dashboard**. To show BOOX's clock in the reserved top band on the Leaf 5:

1. Open **Screensaver** in BOOX Settings and choose the image screensaver pointing at `Pictures/custom_lock.png`.
2. Turn on the built-in digital clock overlay in **Screensaver** settings.
3. Set the screensaver refresh interval to 5 minutes, or choose 15 minutes for lower standby battery draw.

## Reading source

Choose a **Reading source** in **BOOX Lock Dashboard**:

- **NeoReader** (default). Reads the most recently opened book from the BOOX NeoReader content provider (`content://com.onyx.content.database.ContentProvider/Metadata`).
- **KOReader**. Reads the newest `.sdr/metadata.*.lua` sidecar file on internal storage.
- **Auto**. Reads both sources and picks the entry with the newer last-read timestamp.

## Weather region and location

The app defaults to **Hong Kong (Yuen Long)** (`22.4445`, `114.0222`). You can set the weather location in three ways without GPS or Android location permissions:

- Select a city from the **Region** dropdown. Choosing a preset saves its coordinates, clears the cached forecast, and refreshes the card when storage access is granted.
- Tap **Detect via network**. The app looks up your approximate city and coordinates over HTTPS via `ipwho.is` with a fallback to `get.geojs.io`, clears the cached forecast, updates the inputs, and refreshes the card when storage access is granted.
- Enter decimal degrees in **Latitude** (`-90` to `90`) and **Longitude** (`-180` to `180`), then tap **Save location**. Tap **Refresh now** on Wi-Fi to fetch weather for the new coordinates.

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
4. Pick your **Region** or tap **Detect via network**, choose a **Reading source**, and adjust **Black mode** and **Reserve space for BOOX clock** if desired.
5. Tap **Refresh now**. Confirm the status line updates and the preview card appears.
6. Tap **Set as BOOX screensaver**. If a toast says BOOX refused the broadcast, open BOOX Screensaver settings and select `Pictures/custom_lock.png` once.
7. Add the **Lock card refresh** tile from the BOOX notification shade editor, or add it over USB:

   ```sh
   adb -s ea9d290 shell cmd statusbar add-tile com.example.booxlockscreen/.refresh.RefreshTile
   ```

## Leaf 5 verification results

Every end-to-end check below was verified on the BOOX Leaf 5, serial `ea9d290`, firmware `4.3.1`, Android 13:

1. **Deploy and enable.** `ANDROID_SERIAL=ea9d290 boox-lockscreen/scripts/deploy.sh` built the APK on JDK 21, installed it, enabled `com.example.booxlockscreen`, granted `MANAGE_EXTERNAL_STORAGE`, and pushed `2-boox-lockscreen.lua`.
2. **Activity UI and Traditional Chinese rendering.** `MainActivity` launched cleanly with the default coordinates and no storage banner. Tapping **Refresh now** logged `rendered via manual weather=fresh` in 1,629 ms and produced `/sdcard/Pictures/custom_lock.png` with crisp `2026年12月6日 星期日` serif header, live Open-Meteo weather, two-line wrapped CJK book title, 80 percent solid black progress bar (`254 / 318 pages`), and footer above BOOX's bottom status bar.
3. **BOOX screensaver registration.** Tapping **Set as BOOX screensaver** logged `DreamUtils: setDreamType: IMAGE` from `com.onyx`.
4. **Cold-start broadcast and live sleep-screen decode.** After `am force-stop`, sending `com.example.booxlockscreen.action.REFRESH` with `-f 32` logged `rendered via broadcast weather=cached` in 701 ms. Entering sleep (`keyevent 223`) logged `GetValidDreamImageRequest: getValidImage /storage/emulated/0/Pictures/custom_lock.png`, `setUpNextRefreshTask: refreshIntervalMillis=-1`, and `LoadAndScaleBitmapFromFileRequest: debug dstWidth: 1264, dstHeight: 1680`. Screen capture on sleep confirmed BOOX displayed the freshly updated `Updated 13:48` card.
5. **BOOX Quick Settings tile.** `cmd statusbar add-tile` and `click-tile` logged `rendered via tile weather=cached` in 601 ms.
6. **KOReader patch delivery.** Launching KOReader logged `KOReader: Applying patch: /storage/emulated/0/koreader/patches/2-boox-lockscreen.lua` and `KOReader: boox-lockscreen: patch loaded`. Opening the current book and suspending logged `KOReader: boox-lockscreen: sent refresh broadcast, percent 0.80188679245283`, cold-started `com.example.booxlockscreen`, and logged `BooxLock: rendered via broadcast` in 690 ms with no `JNI DETECTED ERROR` and no `Error applying patch`.
7. **Standby hygiene.** `dumpsys deviceidle whitelist | grep -c booxlockscreen` printed `0`. `dumpsys activity services com.example.booxlockscreen` showed `startForegroundCount=0`. Toggling **Refresh every 6 hours on Wi-Fi** on registered `JOB #u0a118/0` in `dumpsys jobscheduler`, and toggling it off removed it.

**Manual follow-up on device.** Open BOOX App Optimization once and mark **BOOX Lock Dashboard** (and **KOReader**, if desired) unfrozen so BOOX does not auto-freeze the package (`enabled=3`) after idle. To inspect KOReader patch logs later, run `adb -s ea9d290 logcat -d -s KOReader BooxLock`.

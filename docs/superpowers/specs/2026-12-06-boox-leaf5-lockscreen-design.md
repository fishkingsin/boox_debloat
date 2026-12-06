# BOOX Leaf 5 low-power E-Ink lock screen design

## Intent and why

This project builds a native Android lock screen generator for an Onyx BOOX Leaf 5 running China firmware Android 13. The goal is to render a crisp, monochrome E-Ink standby screen showing today's date, current weather, latest KOReader reading progress, and battery level without weakening the device's Doze standby tuning.

The device in this repository is already tuned to 0.65 percent per hour standby battery draw with a trimmed five-app Doze whitelist. A lock screen app that wakes the CPU or Wi-Fi every hour during sleep would undo that work and burn battery for updates the E-Ink screen cannot display while already asleep.

## Goals, non-goals, and anti-goals

Goals cover the core outcomes for daily reading on the Leaf 5.

- Keep standby battery draw flat by doing zero background polling while the device sleeps.
- Produce a high-contrast 1264 by 1680 E-Ink PNG with clean Traditional Chinese and English text rendering.
- Integrate cleanly with BOOX firmware so every sleep cycle displays the latest rendered PNG automatically.
- Refresh KOReader progress automatically when a reading session ends and refresh weather opportunistically when Wi-Fi is already on.

Non-goals keep scope focused on a single personal reader.

- Calendar or agenda integration. The user chose to drop calendar from the lock screen.
- Multi-device or Play Store distribution, dynamic resolution layout engines, or user accounts.
- Live screen repainting while the Leaf 5 is already asleep.

Anti-goals define outcomes that count as failure even when the app compiles.

- Adding the app to the Android Doze battery whitelist or running a persistent foreground service or hourly polling timer.
- Requesting GPS, location, or calendar permissions.
- Overwriting the target PNG in place without an atomic rename, which can cause BOOX to drop the screensaver from its active selection.
- Writing the PNG into a subfolder that BOOX copies once and stops tracking.

## Device constraints verified on the Leaf 5

Direct inspection of the connected Leaf 5 (`ea9d290`), `/system/fonts/`, `/system/etc/fonts.xml`, `dumpsys package org.koreader.launcher`, and `com.onyx` (`kcb-release.apk`, firmware `4.3.1`, Android 13 SDK 33) established nine constraints.

- Display geometry is `1264x1680` portrait at 300 dpi, with Traditional Chinese (`zh_TW`) locale.
- System CJK fonts include both `/system/fonts/NotoSansCJK-Regular.ttc` and `/system/fonts/NotoSerifCJK-Regular.ttc` mapped to `zh-Hant` (index 3, with `NotoSerifCJK` set as `fallbackFor="serif"`), plus `OnyxCustomFont-ZH-Regular.otf`. Built-in `Typeface.SERIF` and `Typeface.SANS_SERIF` render Traditional Chinese without bundling fonts.
- The package state of `org.koreader.launcher` on 2026-12-06 was `enabled=3` (`COMPONENT_ENABLED_STATE_DISABLED_USER`) with `stopped=true`, one day after KOReader last wrote its settings. KOReader appears in none of the debloat scripts in this repository, so BOOX auto-freeze is the inferred actor. Measured: the package state. Inferred: the cause. A disabled package cannot receive Android broadcasts or run a Quick Settings tile. The lock screen app therefore must be unfrozen in BOOX App Optimization, while staying **out** of the Android Doze whitelist and running zero persistent services or scheduled timers so Android's cached-app freezer stops it whenever idle.
- `DreamConstants.STANDBY_IMAGE_DIR_PATH` is `/storage/emulated/0/Pictures/`. When BOOX sets a fixed screensaver from another folder, `SetAsFixedImageScreensaverAction` copies the file once into `/storage/emulated/0/Pictures/<filename>` and reads that copy thereafter. Writing directly to `/storage/emulated/0/Pictures/custom_lock.png` ensures `ImageDream` decodes the updated file from disk on every sleep.
- `GetValidDreamImageRequest` checks that the screensaver file exists and has a size greater than zero before sleep. If the file is missing or zero bytes, BOOX calls `DreamUtils.removeCarouselImage` and removes it from the active screensaver selection. Atomic write via a temporary file in the same directory followed by rename prevents this failure.
- `ScreensaverReceiver` listens to broadcast `onyx.action.SCREENSAVER` with integer extra `type = 16`, string extra `file = "/storage/emulated/0/Pictures/custom_lock.png"`, and boolean extra `show_result_hint = false`, calling `setAsFixedScreensaver`.
- KOReader `v2026.07.1` (`org.koreader.launcher`) loads user patches from `/storage/emulated/0/koreader/patches/*.lua` in natural sort order. The prefix `2-` runs at the `late` priority, after `UIManager` is ready. A patch that raises an error is logged and skipped. Patches are skipped on the F-Droid flavor. The installed APK's dex holds no `fdroid` string (inferred: not F-Droid).
- KOReader reads reading history from `/storage/emulated/0/koreader/history.lua` as 1-indexed nested tables. With the default `document_metadata_folder` setting of `doc`, it writes book metadata to `<book path minus its last suffix>.sdr/metadata.<ext>.lua`, next to the book (measured on this device). The other settings place sidecars under `/storage/emulated/0/koreader/docsettings` and `/storage/emulated/0/koreader/hashdocsettings`. `ReaderUI:saveSettings()` is the only flush point for a sidecar. `ReaderUI:onFlushSettings()` calls it for the explicit flush gesture and for suspend, and closing a book runs it too, because `UIManager:close()` sends `FlushSettings` to the closing reader. Page turns never call it. `ReaderFooter.percent_finished` holds live progress as a `0.0` to `1.0` fraction, and `readerpaging` and `readerrolling` save it as `percent_finished` without the statistics plugin.
- KOReader's `android` Lua module exports `android.jni` (the `JNI:context` helper) and `android.app.activity.clazz` (the Activity object), so a patch can call `Activity.sendBroadcast(Intent)` through JNI. Integer arguments to variadic JNI calls need `ffi.new('int32_t', value)`.

Verified on-device `history.lua` format:

```lua
return {
	[1] = {
		["time"] = 1795745590,
		["file"] = "/storage/emulated/0/Novels/.../book.epub",
	},
}
```

Verified on-device `metadata.epub.lua` fields:

```lua
	["doc_pages"] = 318,
	["doc_props"] = {
		["authors"] = "Author",
		["title"] = " Book Title ",
	},
	["percent_finished"] = 0.80188679245283,
	["stats"] = {
		["pages"] = 318,
		["title"] = " Book Title ",
	},
```

In this schema, `percent_finished` is a `0.0` to `1.0` fraction (multiply values `<= 1.0` by `100.0` and clamp to `0..100`), titles may include leading or trailing spaces, and KOReader writes strings with Lua `%q` escaping: `\"`, `\\`, a backslash before a real newline, and decimal `\ddd` byte escapes.

## Approaches considered

Before picking the design, four refresh architectures and three calendar options were evaluated against standby battery draw and BOOX firmware behavior.

The original unfrozen hourly `WorkManager` approach was dropped because BOOX only decodes the screensaver PNG when entering sleep, so hourly wakeups during Doze burn battery for zero visible update.

1. Event-driven refresh with opportunistic Wi-Fi. Regenerate the PNG on user action, Quick Settings tile tap, or a KOReader suspend or close hook, plus an optional passive Doze-window fallback. Read `history.lua` directly, cache Open-Meteo weather for two hours, and fetch weather only when Wi-Fi is already connected. Preserves Doze standby at the cost of no updates while the reader sits untouched. Selected by the user.
2. Doze-respecting scheduled refresh. Keep `WorkManager` on a three to six hour interval with `NetworkType.CONNECTED` and keep the app inside Doze. Simpler than a KOReader hook, but still schedules periodic wakeups and can lag behind a finished reading session. Rejected.
3. Fully offline E-Ink reading card. Remove weather networking completely and render only local KOReader progress, date, and battery. Lowest possible power draw, at the cost of no weather on the lock screen. Rejected.

For the calendar block, because `com.google.android.syncadapters.calendar` is disabled and `CalendarContract` holds zero calendars on the device, three options were evaluated: drop calendar, parse a private read-only ICS URL on opportunistic Wi-Fi, or re-enable Google Calendar sync. The user selected dropping the calendar block for lowest battery draw and the cleanest E-Ink layout.

## Architecture and behavior

### Project layout

The Android app lives in `boox-lockscreen/` inside this repository as a standalone Gradle Kotlin project targeting `compileSdk 35`, `targetSdk 35`, and `minSdk 26`. The KOReader user patch source lives in `boox-lockscreen/koreader/2-boox-lockscreen.lua` and deploys to `/storage/emulated/0/koreader/patches/2-boox-lockscreen.lua`. `boox-lockscreen/scripts/deploy.sh` builds the APK, installs it, grants All Files Access through `appops`, and pushes the patch.

### Refresh triggers

No persistent foreground service runs in the background, and the app stays out of the Android Doze whitelist so Android's cached-app freezer stops the process whenever idle. Because BOOX App Freeze disables packages with `enabled=3` and blocks broadcasts, the user marks this one app unfrozen in BOOX App Optimization (builder call: zero standby cost because no background service, alarm, or timer runs). Four lightweight paths trigger a render.

- Manual refresh from the **Refresh Now** button inside `MainActivity`.
- Android Quick Settings `TileService` so the user can refresh from the notification shade without opening the app.
- Explicit broadcast receiver (`RefreshReceiver`, declared with `android:exported="true"` in `AndroidManifest.xml`, action `com.example.booxlockscreen.action.REFRESH`) triggered by the KOReader Lua patch with an empty payload. The patch wraps `ReaderUI.onFlushSettings`, `ReaderFooter.onPageUpdate`, and `ReaderFooter.onPosUpdate` and sends after the original returns, so the sidecar is already flushed:
  - `ReaderUI.onFlushSettings` sends unless the last send was under 60 seconds ago. Closing a book also runs it, so `onClose` needs no hook of its own. This covers the suspend flush, which races the BOOX sleep decode.
  - `ReaderFooter.onPageUpdate` and `ReaderFooter.onPosUpdate` send only when at least 300 seconds passed since the last send and `percent_finished` moved at least 0.05. Page turns are the frequent event, so the strict debounce lives here, and the check reads memory only (builder call: the earlier plan to debounce `onFlushSettings` rested on the belief that it fires on page turns, which the KOReader source disproves).

  The patch builds an explicit `Intent` with `setClassName` and `addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)` and calls `Activity.sendBroadcast` through `android.jni` inside `pcall`. Delivery from KOReader to a stopped or cached process will be verified on device (`ea9d290`) via `adb logcat`.
- Optional passive `WorkManager` periodic job, disabled by default and toggleable in the app UI. When enabled, it uses a six-hour interval with `NetworkType.CONNECTED`, respects Doze, and never requests battery whitelist exemption (builder call: disabled by default so out-of-the-box standby overhead is strictly zero).

### Two-phase render pipeline

Every non-manual trigger runs a two-phase render so the lock screen PNG updates immediately without waiting for the network (builder call: guarantees local progress updates finish in under 150 ms).

1. Phase 1 runs locally and synchronously inside a short `goAsync()` window (no network I/O): read KOReader progress, cached weather, and battery state, then render and atomically write `/storage/emulated/0/Pictures/custom_lock.png`.
2. After Phase 1 succeeds, check whether Wi-Fi transport (`NetworkCapabilities.TRANSPORT_WIFI`) is active and the cached weather is older than two hours. Only when both hold, enqueue a single unique `OneTimeWorkRequest` (`ExistingWorkPolicy.KEEP`, `NetworkType.CONNECTED`) instead of performing HTTP I/O inside `goAsync()`. That one-shot worker fetches Open-Meteo, handles timeouts or missing internet routing cleanly without altering Phase 1's output on failure, updates the weather cache on success, and atomically re-renders `custom_lock.png`.

The manual **Refresh Now** button runs the network weather fetch first when Wi-Fi is connected so the on-screen preview shows fresh weather immediately.

### Data sources and caching

**KOReader progress.** Read `/storage/emulated/0/koreader/history.lua` first and walk entries in order starting at `[1]`, extracting each entry's `["file"]` string until one resolves to an existing sidecar folder `<book-path-without-extension>.sdr`. Inside that `.sdr` folder, open `metadata.<ext>.lua` (matching the book's extension such as `.epub`, `.pdf`, `.mobi`, `.cbz`, `.txt`, or `.html`, falling back to the first `metadata.*.lua` in the folder). Parse `["percent_finished"]` (falling back to `["last_percent"]`), normalizing values `<= 1.0` by multiplying by `100.0`, and `["doc_pages"]` (falling back to `["stats"]["pages"]`). Resolve the title with a deterministic fallback chain: `doc_props.title`, then `stats.title`, then the book filename stem stripped of `.sdr` and extension. Trim leading and trailing whitespace, unescape Lua string escapes (`\"`, `\\`, `\n`, and backslash line continuations), and preserve UTF-8 Traditional Chinese titles. If `history.lua` is missing or none of its entries have a readable sidecar, fall back to a strictly bounded scan of `/storage/emulated/0/Novels` (max depth 3), `/storage/emulated/0/Books` (max depth 3), and top-level `/storage/emulated/0/*.sdr` folders (never walking `/Android` or hidden directories) and pick the most recently modified `metadata.*.lua`. When no book is found, render a quiet fallback message.

**Open-Meteo weather.** Store editable latitude and longitude in `SharedPreferences`, defaulting to `22.4445` and `114.0222` (Hong Kong). Store the last successful weather payload and fetch timestamp in `SharedPreferences`. Before making a network request, check two conditions: Wi-Fi transport is active via `ConnectivityManager` (`NetworkCapabilities.TRANSPORT_WIFI`), and either the cached weather is older than two hours or the user explicitly tapped **Refresh Now**. When offline or when the cache is fresh, reuse the cached forecast without opening a socket. When no cached forecast exists and Wi-Fi is unavailable, render `Weather offline`. Use Open-Meteo `current=temperature_2m,apparent_temperature,weather_code,is_day&timezone=auto` with an 8-second connect and read timeout.

**Battery state.** Read `BatteryManager.BATTERY_PROPERTY_CAPACITY` and charging status from the sticky `ACTION_BATTERY_CHANGED` intent, without registering any background receiver.

### Atomic file output and BOOX registration

Render to an in-memory `1264x1680` `Bitmap` (`Bitmap.Config.ARGB_8888`, opaque white background, no alpha transparency). Write PNG bytes to `/storage/emulated/0/Pictures/.custom_lock.png.tmp`, flush and fsync the stream, then atomically rename to `/storage/emulated/0/Pictures/custom_lock.png`. If rename fails across mounts, fall back to overwriting only after the temp file is complete and non-empty. Never leave a zero-byte `custom_lock.png`.

The **Set as BOOX Screensaver** button in `MainActivity` ensures `custom_lock.png` exists and sends broadcast `onyx.action.SCREENSAVER` with extras `type = 16`, `file = "/storage/emulated/0/Pictures/custom_lock.png"`, and `show_result_hint = false`. If BOOX firmware restricts the broadcast from a third-party UID on this build, the UI displays a clear one-line instruction to select `Pictures/custom_lock.png` once in BOOX Screensaver settings.

### E-Ink visual design

Use pure white (`#FFFFFF`) background, pure black (`#000000`) primary text and 3-4 px horizontal rules, and dark gray (`#444444`) secondary labels. Avoid gradients, drop shadows, light gray fills, and anti-aliased thin hairlines that ghost on E-Ink. Use Android's built-in serif and sans-serif font families so Traditional Chinese (`Noto Serif CJK` / `Noto Sans CJK`) and Latin characters render crisply with no bundled font bloat.

Do not display a large `HH:mm` clock in the header because a static PNG freezes the minute until the next sleep cycle. Put the date in the header and a small `Updated HH:mm` note in the footer.

```text
+--------------------------------------------------+
|                                                  |
|  Sun, Dec 6                                      |
|  ==============================================  |
|                                                  |
|  WEATHER                                         |
|  23°C  •  Partly Cloudy            Feels 24°C   |
|  ----------------------------------------------  |
|                                                  |
|  READING                                         |
|  一覺醒來就有了最強裝備跟太空船                     |
|  決定以自家獨棟建築為目標當傭兵自由過活 ７           |
|                                                  |
|  [###########................................]   |
|  24% read                          115 / 481 p  |
|                                                  |
|                                                  |
|                                                  |
|  ==============================================  |
|  Battery 84%                     Updated 14:20   |
+--------------------------------------------------+
```

Wrap long book titles cleanly to up to three lines before ellipsizing so Traditional Chinese light-novel titles stay readable instead of truncating mid-phrase on line one. Draw horizontal dividers and the reading progress bar outline and fill with `Paint.ANTI_ALIAS_FLAG` disabled on integer pixel bounds using `#000000` and `#FFFFFF` fills so 1264 by 1680 rules and bars render razor sharp without gray fringe artifacts on E-Ink. Keep anti-aliasing enabled only for text glyphs.

### Permissions and minimal UI

Request only three permissions in `AndroidManifest.xml`: `INTERNET`, `ACCESS_NETWORK_STATE`, and `MANAGE_EXTERNAL_STORAGE` (plus `READ_EXTERNAL_STORAGE` and `WRITE_EXTERNAL_STORAGE` with `maxSdkVersion="32"`). Do not declare `READ_CALENDAR` or any location permission.

Keep `MainActivity` to one clean E-Ink-friendly white screen with black controls:

- Explicit All Files Access status read from `Environment.isExternalStorageManager()` and a button that launches `Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` with `package:<applicationId>` when not granted.
- Editable latitude and longitude inputs with a Save button.
- **Refresh Now** button (forces fresh weather when Wi-Fi is connected, re-renders PNG, updates preview).
- **Set as BOOX Screensaver** button.
- Toggle for optional Doze-only six-hour passive refresh (default off).
- Status line showing last render time, weather cache age, and detected book, plus a scaled preview of `custom_lock.png`.

## Left to the builder

The following implementation details belong to the builder during planning and execution.

- None for the toolchain. The plan pins AGP 8.13.2, Gradle 8.13, Kotlin 2.2.10, and JDK 21, which are all cached on the Mac, with Android SDK 35.
- Exact font sizes, line spacing, padding, and multi-line `StaticLayout` title wrapping tuned on the real `1264x1680` PNG.
- Whether the BOOX SystemUI panel accepts a third-party Quick Settings tile. The plan drops the tile if it does not.
- Verifying on the connected Leaf 5 (`ea9d290`) that `onyx.action.SCREENSAVER`, the KOReader Lua JNI broadcast patch, and `OnyxDaydreamService` reload behavior work end-to-end without violating the Doze whitelist.

# Onyx BOOX Leaf 5 (China Firmware) — Debloat, Battery Optimization & Cantonese / Traditional Chinese Reading Guide

A complete `adb` provisioning guide for the **Onyx BOOX Leaf 5 (China Firmware, Android 13)** tailored for **Cantonese & Traditional Chinese (`zh-TW` / `zh-HK`) readers**.

This setup achieves:
- **Maximum Standby & Reading Battery Life** (disables 36 Onyx, Qualcomm, cellular, VR/XR, and telemetry background services + freezes cached apps).
- **Instant E-Ink Page-Turn Responsiveness** (zero animation latency, no China captive-portal/NTP polling wakelocks).
- **Working Google Cantonese (`yue-HK`) Offline TTS (`聽書`)** (fixes the China firmware `SslGuard` bug where Google Speech Services gets stuck on *"Downloading..."* forever).
- **Simplified → Traditional Chinese EPUB Conversion** using `OpenCC` (`s2twp.json`).

---

## 1. Prerequisites

On your computer (macOS / Linux):
```zsh
brew install android-platform-tools opencc
```

On the **BOOX Leaf 5**:
1. Go to **Settings (設定) → System Settings (系統設定) → Developer Options (開發者選項)** and enable **USB Debugging (USB 調試)**.
2. Connect via USB and authorize the computer prompt on the E-Ink screen.
3. Verify connection and back up the factory package list before making changes:
```zsh
adb devices
adb shell pm list packages -f > boox_leaf5_packages_backup.txt
```

---

## 2. Non-Destructive Debloating (`pm disable-user`)

> **Safety Rule**: Never touch `com.onyx` (core launcher), `com.onyx.kreader` (NeoReader), `com.onyx.kime` (Onyx keyboard), `com.android.systemui`, or `com.android.settings`. Always use `disable-user --user 0` so any package can be re-enabled instantly.

### 2.1 Disable Onyx Bloatware, Cloud Telemetry, AI & Unused Media Apps
```zsh
for pkg in \
  com.onyx.aiassistant \
  com.onyx.appmarket \
  com.onyx.igetshop \
  com.onyx.android.ksync \
  com.onyx.android.onyxotaservice \
  com.onyx.mail \
  com.onyx.easytransfer \
  com.onyx.floatingbutton \
  com.onyx.calculator \
  com.onyx.clock \
  com.onyx.musicplayer \
  com.onyx.voicerecorder \
  com.onyx.android.production.test
do
  adb shell pm disable-user --user 0 "$pkg"
done
```

### 2.2 Disable Unused Qualcomm Cellular, VR/XR, Camera & Android Telemetry Daemons
The Leaf 5 is a Wi-Fi-only monochrome E-Ink reader with no camera, SIM slot, or VR hardware, yet Qualcomm's BSP runs these daemons by default:
```zsh
for pkg in \
  com.android.bips \
  com.android.printspooler \
  com.android.printservice.recommendation \
  com.android.bluetoothmidiservice \
  com.android.adservices.api \
  com.android.ondevicepersonalization.services \
  com.android.dreams.phototable \
  com.android.cameraextensions \
  com.android.smspush \
  com.android.providers.blockednumber \
  com.android.hotspot2.osulogin \
  com.quicinc.voice.activation \
  com.qualcomm.wfd.service \
  com.qualcomm.qti.xrcb \
  com.qualcomm.qti.xrvd.service \
  com.qualcomm.qti.seccamservice \
  com.qualcomm.qti.uim \
  com.qualcomm.qti.dynamicddsservice \
  vendor.qti.imsdatachannel \
  vendor.qti.imsrcs \
  vendor.qti.iwlan \
  com.google.android.gms.location.history \
  com.google.android.syncadapters.calendar
do
  adb shell pm disable-user --user 0 "$pkg"
done
```

---

## 3. E-Ink Responsiveness & Deep Battery Optimization

Eliminate all UI transition animations for crisp E-Ink redraws, replace China NTP/captive portal endpoints, disable background Wi-Fi/BLE/GPS scanning, and enable the Android 13 kernel cached-app freezer:

```zsh
# 1. Zero UI & page-turn animation delay
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

# 2. Replace China NTP & disable captive portal wakelocks
adb shell settings put global ntp_server pool.ntp.org
adb shell settings put global ntp_server_2 en.pool.ntp.org
adb shell settings put global captive_portal_mode 0

# 3. Stop background radio / location scanning & enable Cached Apps Freezer
adb shell settings put global app_standby_enabled 1
adb shell settings put global adaptive_battery_management_enabled 1
adb shell settings put global cached_apps_freezer enabled
adb shell settings put global wifi_scan_always_enabled 0
adb shell settings put global ble_scan_always_enabled 0
adb shell settings put global wifi_wakeup_enabled 0
adb shell settings put secure location_mode 0
adb shell settings put global network_watchlist_enabled 0
```

---

## 4. App Store & Reading Apps Setup

### 4.1 Enable Built-in Google Mobile Services (GMS) + Aurora Store
The China Leaf 5 firmware pre-installs Google Play Services (`com.google.android.gms`) and Google Services Framework (`com.google.android.gsf`) in `/product/priv-app`, which supports Google Sign-In, Google Play Books, and Kobo. Use **Aurora Store** (`com.aurora.store`) as your lightweight Play Store client:

```zsh
# Ensure core Google services are enabled
for pkg in \
  com.google.android.gms \
  com.google.android.gsf \
  com.google.android.configupdater \
  com.google.android.ext.shared \
  com.google.android.tts
do
  adb shell pm enable "$pkg"
done

# Allow Aurora Store to install packages directly
adb shell appops set com.aurora.store REQUEST_INSTALL_PACKAGES allow
```

### 4.2 Whitelist Reading Apps from Doze Battery Kill
Exempt your reading apps so background downloads and sync aren't killed during screen sleep:
```zsh
for pkg in \
  com.aurora.store \
  com.kobobooks.android \
  com.hyread.reader.v3 \
  com.google.android.apps.books \
  app.mihon \
  com.flyersoft.moonreaderp \
  org.koreader.launcher
do
  adb shell dumpsys deviceidle whitelist +"$pkg" 2>/dev/null || true
done
```

### 4.3 Security & Battery Warning: Ad-Supported Manga Apps & Fake Clones
- **Beware of Fake Play Store Clones**: The real **Mihon** manga reader (`app.mihon`) is **only distributed on GitHub** (`mihonapp/mihon`), never on Google Play. Apps on Google Play named "Mihon" (such as `com.mihon.baznasmangeaarena`) are adware clones and should be uninstalled immediately:
  ```zsh
  adb uninstall com.mihon.baznasmangeaarena
  ```
- **Tame Ad-Supported Manga Readers (e.g., MangaMini `com.mhr.mangamini`)**:
  Many Chinese/HK manga apps embed shake-to-open ad SDKs (AppLovin, Pangle, Facebook Ads) that poll the accelerometer at 50ms–200ms intervals and drain battery in the background. Lock them down via `appops`:
  ```zsh
  adb shell appops set com.mhr.mangamini RUN_IN_BACKGROUND ignore
  adb shell appops set com.mhr.mangamini RUN_ANY_IN_BACKGROUND ignore
  adb shell appops set com.mhr.mangamini WAKE_LOCK ignore
  adb shell appops set com.mhr.mangamini BODY_SENSORS ignore
  adb shell appops set com.mhr.mangamini ACTIVITY_RECOGNITION ignore
  adb shell am set-standby-bucket com.mhr.mangamini restricted
  adb shell cmd jobscheduler cancel com.mhr.mangamini
  ```

---

## 5. Enabling Google Cantonese (`yue-HK`) Offline TTS for Reading (`聽書`)

### 5.1 Why Baidu TTS Is Default & Why Google Cantonese Gets Stuck Downloading
1. **Baidu TTS is compiled inside NeoReader (`com.onyx.kreader`)**: There is no standalone Baidu APK to uninstall. NeoReader hardcodes `TtsPackageName.isChineseDefaultTts() -> "baidu"` whenever the system locale is Chinese.
2. **Why Google TTS Cantonese (`yue-hk`) gets stuck at 0% downloading on China Firmware**:
   - `SpeechServicesByGoogle.apk` (`com.google.android.tts`) uses Google's `SslGuard` before downloading voice packs (`yue-hk-x-multi-r43.zvoice`) from `dl.google.com`.
   - `SslGuard` calls `GooglePlayServicesUtil`, which checks if `com.android.vending` (official Google-signed Play Store) is installed with a matching Google signature (`98deb0ca`).
   - Because China Leaf 5 firmware omits `Phonesky.apk` (`com.android.vending`), `SslGuard` throws `java.io.IOException: Blocked unpatched use of SSL stack`, causing the Cantonese voice pack download to hang indefinitely.

### 5.2 Fix: Install Official Google-Signed `Phonesky.apk` & Download Cantonese (`yue-HK`)
1. Install an official Google-signed `com.android.vending` (`Phonesky.apk` + `split_config.arm64_v8a.apk`) so `GooglePlayServicesUtil` signature verification passes:
   ```zsh
   # Switch away from the Onyx launcher first (Onyx blocks installing com.android.vending while com.onyx is in the foreground)
   adb shell am start -a android.settings.SETTINGS
   adb install-multiple -r -g Phonesky.apk split_config.arm64_v8a.apk split_config.en.apk
   ```
2. Set Google TTS and Cantonese (`yue_HK`) as the system default synthesizer:
   ```zsh
   adb shell settings put secure tts_default_synth com.google.android.tts
   adb shell settings put secure tts_default_locale "com.google.android.tts:yue_HK"
   ```
3. Clear `com.google.android.tts` state and open Android TTS Settings to trigger the offline Cantonese (`yue-hk-x-multi-r43.zvoice`) download:
   ```zsh
   adb shell pm clear com.google.android.tts
   adb shell am start -a com.android.settings.TTS_SETTINGS
   ```
   *(Verify in `adb logcat -d | grep -E "VoiceData|SP "` that `Downloaded voice yue-hk` succeeds in ~6 seconds).*
4. **Switch NeoReader from Baidu TTS to Google Cantonese**:
   - Open any book in **NeoReader** → tap center of screen → tap **TTS / Headphones (聽書)**.
   - Tap the **Settings Gear (設定)** on the bottom TTS player bar → change **Speech Engine (語音引擎)** from **Baidu (百度)** to **Speech Recognition and Synthesis from Google**, and select **粵語 (香港)**.

---

## 6. Convert Simplified Chinese EPUBs to Traditional Chinese (`zh-TW` / `zh-HK`)

To convert a Simplified Chinese `.epub` into Traditional Chinese while preserving chapter structure, styling, and EPUB `mimetype` compliance:

```zsh
python3 -c '
import zipfile, subprocess, sys

src = "/Users/james/Downloads/尘埃记.epub"
dst = "/Users/james/Downloads/塵埃記.epub"
# Use s2hk.json for Hong Kong Traditional characters/idioms, or s2twp.json for Taiwan Traditional with phrase conversion
config = "s2twp.json"
text_exts = (".html", ".xhtml", ".xml", ".opf", ".ncx", ".css", ".txt")

with zipfile.ZipFile(src, "r") as zin:
    with zipfile.ZipFile(dst, "w", compression=zipfile.ZIP_DEFLATED) as zout:
        if "mimetype" in zin.namelist():
            zout.writestr("mimetype", zin.read("mimetype"), compress_type=zipfile.ZIP_STORED)
        for item in zin.infolist():
            if item.filename == "mimetype":
                continue
            data = zin.read(item.filename)
            if item.filename.lower().endswith(text_exts) and not item.filename.endswith("container.xml"):
                proc = subprocess.run(["opencc", "-c", config], input=data, capture_output=True, check=True)
                text = proc.stdout.decode("utf-8")
                text = text.replace("zh-CN", "zh-TW").replace("zh-Hans", "zh-Hant").replace(">zh<", ">zh-TW<")
                data = text.encode("utf-8")
            zout.writestr(item, data)
print("Converted:", dst)
'

# Push directly to the BOOX Books folder
adb push "/Users/james/Downloads/塵埃記.epub" /sdcard/Books/塵埃記.epub
```

---

## Lock screen dashboard

The `boox-lockscreen/` subproject builds a sideloaded Android app and a KOReader patch that render today's date, Open-Meteo weather, reading progress, and battery level to `/storage/emulated/0/Pictures/custom_lock.png`. The app updates on reading events or manual taps with zero standby wakeups, and [the BOOX Leaf 5 lock screen guide](boox-lockscreen/README.md) covers deployment, device setup, and verification.

---

## 7. Rollback & Manual Device UI Checklist

### Rollback Any Disabled Package
```zsh
adb shell pm enable <package_name>
```

### Recommended On-Device UI Settings
1. **E-Ink Center (E-Ink 中心)**: Set refresh mode to **Normal (普通)** instead of Regal for fast, ghost-free page turns in vertical Traditional Chinese novels and monochrome manga.
2. **Power Management (電源管理)**: Set Auto-Sleep to **5 minutes**, and allow **Disconnect Wi-Fi / Bluetooth on Sleep** so the device consumes near-zero battery when idle.

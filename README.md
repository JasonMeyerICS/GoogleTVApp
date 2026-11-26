# Video Loop for Chromecast with Google TV

A small Android TV app that runs on the Chromecast itself. When the Chromecast boots, it plays
every video in its folder full-screen, in a loop, forever. It also has a **Test Patterns** mode
for checking signal quality, with an audio frequency sweep and a sync timer.

It is built for unattended screens: **no remote and no Wi-Fi are needed** once it is installed.

- Starts automatically at boot. After a power cut it comes back in the same mode.
- Plays MP4, MKV, WebM, MOV, TS, AVI, M4V and 3GP (H.264 / H.265 / VP9).
- Plays audio in AAC, AC3, **E-AC3 (Dolby Digital Plus)**, DTS and TrueHD on any TV. Dolby and
  DTS audio is decoded inside the app (FFmpeg) when the HDMI sink only accepts PCM.
- Has a built-in test-pattern generator with a 20 Hz–20 kHz audio sweep.
- Switches modes **without a remote** using a quick re-plug.

---

## Contents

1. [Requirements](#requirements)
2. [Get the APK](#1-get-the-apk)
3. [Prepare the Chromecast](#2-prepare-the-chromecast)
4. [Install](#3-install-with-installbat)
5. [Using Video Loop](#using-video-loop)
6. [Test Patterns mode](#test-patterns-mode)
7. [Switching modes without a remote](#switching-modes-without-a-remote)
8. [Updating videos or the app](#updating-videos-or-the-app)
9. [Other ways to install](#other-ways-to-install)
10. [Uninstalling](#uninstalling)
11. [Troubleshooting](#troubleshooting)
12. [For developers](#for-developers)

---

## Requirements

| What | Notes |
|---|---|
| Chromecast with Google TV | Tested on the 4K model (Android 14). Other Android TV / Google TV devices running Android 8.0+ should work. |
| Windows PC | Only needed for installation. |
| USB-C data cable | Or use Wi-Fi (wireless debugging), see [Other ways to install](#other-ways-to-install). |
| [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) | Free download of about 7 MB that provides `adb.exe`. Android Studio is **not** required. |

---

## 1. Get the APK

Choose one of these:

**A. GitHub Actions (no installs)**
Every push to this repository builds the app automatically.
1. Open the repository's **Actions** tab and click the latest green run.
2. Download the **VideoLoop-apk** artifact and unzip it.
3. Put `app-debug.apk` next to `install.bat`.

**B. Android Studio**
1. Choose **File > Open** and select this folder. Wait for the Gradle sync to finish.
2. Choose **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
3. The APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

**C. Command line** (needs JDK 17+ and the Android SDK)
```bat
gradlew assembleDebug
```

---

## 2. Prepare the Chromecast

Do this once per Chromecast:

1. **Turn on Developer options:** go to Settings > System > About and press OK on
   **Android TV OS build** 7 times.
2. **Turn on USB debugging:** go to Settings > System > Developer options > **USB debugging** and
   turn it on.
3. Connect the Chromecast's USB-C port to the PC. The cable must carry data, not just power.
   A powered USB-C hub with HDMI still attached works well.
4. On the TV, choose **Allow** in the "Allow USB debugging?" prompt. Tick *Always allow from
   this computer*.

---

## 3. Install with `install.bat`

Set up the folder like this:

```
VideoLoop\
  install.bat
  app-debug.apk         (or VideoLoop.apk)
  platform-tools\       unzipped SDK Platform-Tools (contains adb.exe)
  videos\               your videos, played in alphabetical order
  patterns\             optional: your own test images (png/jpg/webp/bmp)
```

Double-click **`install.bat`**. It:

1. finds `adb` (in the Android SDK under `%LOCALAPPDATA%`, `%ANDROID_HOME%`, or the local
   `platform-tools` folder);
2. installs or updates the app and grants its permissions;
3. allows the app to start itself at boot (the "Display over other apps" permission);
4. turns off the screensaver so it never covers the video;
5. copies the `videos` and `patterns` folders to the Chromecast. Files you removed from the PC
   folder are also removed from the TV;
6. starts the app.

To install and start in Test Patterns mode instead, run:
```bat
install.bat patterns
```

When it finishes you can unplug the PC. From then on the Chromecast only needs power and HDMI.

---

## Using Video Loop

Videos play full-screen in alphabetical order and loop forever. Name files `01-…`, `02-…` to
control the order. Subtitles are turned off.

| Remote key | Action |
|---|---|
| Right | Next video |
| Left | Previous video |
| OK / Play-Pause | Pause / resume |
| Home | Leave the app. Open **Video Loop** from the Apps row to come back. |

If a file has audio the Chromecast can't play, a warning appears at the bottom of the screen for
15 seconds and the video keeps playing silently. If a file can't be played at all, it is skipped.

**No videos = test patterns:** if the videos folder is empty, the app goes straight to Test
Patterns mode.

Besides the folder that `install.bat` fills, videos are also read from `/sdcard/Movies/Autoplay`
if it exists.

---

## Test Patterns mode

Shows a new pattern every 10 seconds (you can change this) in a loop:

- color bars, plus grayscale and color ramps (banding)
- black level and white clipping
- crosshatch geometry and an overscan border
- 1-pixel checkerboard and lines (sharpness / scaling)
- chroma test (4:4:4 vs 4:2:0)
- full red / green / blue / white / black fields (dead pixels, uniformity)
- a motion test with an fps counter (dropped frames, HDMI dropouts)
- then your own images from the `patterns` folder (also read from `/sdcard/Pictures/TestPatterns`)

| Remote key | Action |
|---|---|
| Right / Left | Next / previous pattern |
| OK | Pause on the current pattern |
| Up / Down | More / less time per pattern: 3, 5, 10, 15, 30, 60 or 120 s (remembered) |
| Hold Up | Show / hide the info box (output resolution and refresh rate) |
| Hold Down | Show / hide the sync timer |
| Hold OK | Turn the audio sweep on / off (remembered) |
| Back | Restart at the first pattern and reset the timer |
| Home | Leave the app |

**Audio sweep:** a sine sweep from 20 Hz to 20 kHz (logarithmic, 10 s, repeating) at
-18 dBFS (EBU line-up level) on both channels. It is **on by default**, so it works with no
remote. Use it to check that audio reaches the TV or receiver, and to listen for rattles,
dropouts or missing bass/treble.

**Sync timer:** a large count-up timer (HH:MM:SS.mmm) with a frame number and the time of day.
To measure delay, photograph the TV next to another screen in one shot and compare the two
readings. The time of day lets you compare several Chromecasts, as long as they have had
internet at some point to set their clocks.

> Google TV draws apps at 1920×1080 and upscales them to 4K, so on a 4K output the 1-pixel
> patterns are scaled. The info box warns you when that happens.

---

## Switching modes without a remote

Google TV only shows one tile per app, so **Test Patterns** may not appear in the Apps row. To
switch between Video Loop and Test Patterns, do a **quick re-plug**:

1. Power on the Chromecast and wait for the video or pattern to appear.
2. **Within 2 minutes**, unplug the power and plug it back in.
3. It boots into the **other** mode.

If the Chromecast has been running for more than 2 minutes (for example, after a normal power
outage), it boots back into the **same** mode. With a remote, you can also open either app
from the Apps row. The Chromecast always boots into whichever mode was used last.

---

## Updating videos or the app

- **Change videos:** update the `videos` folder on the PC and run `install.bat` again.
- **Update the app:** replace the APK and run `install.bat` again. Settings and videos are kept.

> **Signing note:** Android only installs an update over an existing copy if both APKs were
> signed with the same key. Debug builds are signed with a key unique to each PC, and to each
> GitHub Actions run. If an install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, uninstall
> first (`platform-tools\adb uninstall local.videoloop`) and then run `install.bat` again. This
> wipes the copied videos and settings, but `install.bat` copies the videos back.
> To avoid this, build every copy from the same PC (or add a fixed release signing key).

---

## Other ways to install

**Wireless (no USB cable)**
1. On the TV, go to Settings > System > Developer options and turn on **Wireless debugging**,
   then choose **Pair device with pairing code**.
2. On the PC, run:
   ```bat
   platform-tools\adb pair <TV-IP>:<pairing-port>
   platform-tools\adb connect <TV-IP>:<port>
   ```
3. Run `install.bat` as usual.

**No PC (Downloader app)**
1. Upload the APK somewhere with a direct download link (for example a GitHub Release).
2. On the TV, install **Downloader** from the Play Store. Allow it to install apps under
   Settings > Apps > Security & restrictions > Unknown sources.
3. Enter the link in Downloader and install.

Limitations of this method:
- To start at boot, grant **Display over other apps** under Settings > Apps > Special app access.
  Some Google TV versions hide this setting, and then the app won't start by itself.
- You have to turn off the screensaver yourself.
- You need another way to get videos onto the device.

---

## Uninstalling

Go to Settings > Apps > Video Loop > Uninstall, or run:
```bat
platform-tools\adb uninstall local.videoloop
```

---

## Troubleshooting

| Problem | Fix |
|---|---|
| `adb.exe not found` | Unzip Platform-Tools into a `platform-tools` folder next to `install.bat`. |
| `no devices/emulators found` or `unauthorized` | Check that USB debugging is on, try another data cable or port, and accept the prompt on the TV. |
| App doesn't start after a reboot | Run `install.bat` again, which grants "Display over other apps". The app starts about 6 s after the home screen appears. |
| Video plays but there's no sound | The audio format isn't supported. A warning at the bottom of the screen names the format. Re-encode the audio to AAC or AC3. |
| Static or crackling audio | The app streams audio without dropouts. Check the HDMI cable, receiver or TV audio settings. |
| Screensaver appears | Run `install.bat` again. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | See the [signing note](#updating-videos-or-the-app). |
| Test Patterns tile is missing | Expected on Google TV. Use the [quick re-plug](#switching-modes-without-a-remote). |

---

## For developers

- Package `local.videoloop`, written in plain Java (no Kotlin).
- minSdk 26, targetSdk 35, compileSdk 36.1. Built with AGP 9.5 and Gradle 9.6, JDK 17+.
- Video playback uses **Media3 ExoPlayer 1.9.0**. Dolby and DTS audio is decoded by the
  **Jellyfin FFmpeg extension** (`org.jellyfin.media3:media3-ffmpeg-decoder`), which must match
  the Media3 version exactly. Only ARM ABIs are packaged.

| File | Purpose |
|---|---|
| `MainActivity.java` | Video playlist player (ExoPlayer). Retries on errors and skips to Test Patterns when there are no videos. |
| `TestPatternActivity.java` | Pattern rotation, remote keys, timing |
| `PatternView.java` | Draws the built-in patterns, info box and sync timer |
| `TonePlayer.java` | Streams the audio sweep with AudioTrack |
| `BootReceiver.java` | Starts the last-used mode at boot. Handles the quick re-plug toggle. |
| `Prefs.java` | Saved settings. Uses `commit()` because power can be pulled at any time. |
| `install.bat` | One-click install and video copy |
| `.github/workflows/build.yml` | CI build that uploads the debug APK as an artifact |

Branches: `main` (current), `test-patterns` and `media3-player` (feature history).

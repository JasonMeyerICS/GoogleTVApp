# Video Loop for Chromecast with Google TV

A small Android TV app that runs on the Chromecast itself. When the Chromecast boots, it plays
every video in its folder full-screen, in a loop, forever. It also has a **Test Patterns** mode
for checking signal quality, with 27 built-in patterns, audio tests (including 5.1 / 7.1 surround
checks) and a sync timer.

**Current version: 2.0.** The version and device details are on the menu's About page.

It is built for unattended screens: **no remote and no Wi-Fi are needed** once it is installed.

- Starts automatically at boot. After a power cut it comes back in the same mode.
- Plays MP4, MKV, WebM, MOV, TS, AVI, M4V and 3GP (H.264 / H.265 / VP9).
- Plays audio in AAC, AC3, **E-AC3 (Dolby Digital Plus)**, DTS and TrueHD on any TV. Dolby and
  DTS audio is decoded inside the app (FFmpeg) when the HDMI sink only accepts PCM.
- Has a built-in test-pattern generator with audio sweeps, tones, pink noise, and left/right,
  5.1 and 7.1 speaker checks.
- Has an on-screen **remote menu** for every control: mode switching, jump lists, startup
  options and an About page.
- Switches modes **without a remote** using a quick re-plug.
- Reopens itself automatically after an app update.

---

## Contents

1. [Requirements](#requirements)
2. [Get the APK](#1-get-the-apk)
3. [Prepare the Chromecast](#2-prepare-the-chromecast)
4. [Install](#3-install-with-installbat)
5. [The remote menu](#the-remote-menu)
6. [Using Video Loop](#using-video-loop)
7. [Test Patterns mode](#test-patterns-mode)
8. [Switching modes and startup options](#switching-modes-and-startup-options)
9. [Updating videos or the app](#updating-videos-or-the-app)
10. [Other ways to install](#other-ways-to-install)
11. [Uninstalling](#uninstalling)
12. [Troubleshooting](#troubleshooting)
13. [For developers](#for-developers)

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

## The remote menu

A remote is optional. When you use one, a faint round menu icon appears in the top-right corner
for 10 seconds.

- **Open the menu:** press **OK** (or the Menu key).
- **Use the menu:** Up/Down moves between rows, Left/Right changes a setting, and OK selects.
- **Close it:** press Back (or Menu). It also closes by itself after 20 seconds without a key
  press.

| Section | What it does |
|---|---|
| Playback | Play/pause, next, previous, restart, **Jump to** any video or pattern from a list |
| Pattern settings | Time per pattern, restart at pattern 1, info box and sync timer on/off, reset the timer |
| Audio test | Tone on/off, signal type, level (-30 to -6 dBFS). All are remembered. |
| Mode | Switch between Video Loop and Test Patterns |
| Startup | Which mode to start in at boot, and whether the quick re-plug switch is used |
| About | App version and build, device, video output (resolution, Hz, HDR), HDMI audio formats the TV accepts, video/image counts, free space, network and IP address |

---

## Using Video Loop

Videos play full-screen in alphabetical order and loop forever. Name files `01-…`, `02-…` to
control the order. Subtitles are turned off.

| Remote key | Action |
|---|---|
| Right | Next video |
| Left | Previous video |
| OK | Open the [menu](#the-remote-menu) |
| Play-Pause | Pause / resume |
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
- motion tests: an fps counter, a frame-skip checker, panning bars and a ticker (judder),
  motion-blur speeds and an animated zone plate
- **A/V sync:** a white flash on screen together with a beep, once a second (the beep plays on
  this pattern even when the tone is off)
- 5%, 20% and 50% gray fields (uniformity, clouding)
- gamma check, saturation steps and small-text readability
- a slow color cycle (OLED care)
- then your own images from the `patterns` folder (also read from `/sdcard/Pictures/TestPatterns`)

That makes 27 built-in patterns. Use **Jump to pattern** in the menu to go straight to one.

| Remote key | Action |
|---|---|
| Right / Left | Next / previous pattern |
| OK | Open the [menu](#the-remote-menu) (pause, jump list, audio and other settings) |
| Menu | Open the menu |
| Info | Show / hide the info box |
| Up / Down | More / less time per pattern: 3, 5, 10, 15, 30, 60 or 120 s (remembered) |
| Hold Up | Show / hide the info box (output resolution and refresh rate) |
| Hold Down | Show / hide the sync timer |
| Hold OK | Turn the audio test on / off (remembered) |
| Back | Restart at the first pattern and reset the timer |
| Home | Leave the app |

**Audio test:** it is **on by default**, so it works with no remote. Choose the signal and level
in the menu under *Audio test*. Both are remembered. The default is the sweep at -18 dBFS (EBU
line-up level).

| Signal | Use it to |
|---|---|
| Sweep 20 Hz–20 kHz | Check that audio reaches the TV or receiver, and listen for rattles, dropouts or missing bass/treble. It is logarithmic, lasts 10 s and repeats. |
| 1 kHz sine | Get a steady reference tone for setting levels. |
| Pink noise | Do speaker level matching and room checks. |
| Left / right check | Check left and right. Left plays one beep, right plays two, and the screen names the side. |
| 5.1 surround check | Check each speaker in turn with 2 s of pink noise: front left, center, front right, surround right, surround left, then the subwoofer with a 50 Hz tone. The speaker's name is shown in large text. |
| 7.1 surround check | Same as 5.1, with separate side and rear surround pairs. |

The surround checks send real multichannel PCM over HDMI. The TV or receiver must accept 6- or
8-channel PCM; About shows the channel count it reports. If it doesn't, the screen shows
"N-channel audio not supported".

**Sync timer:** a large count-up timer (HH:MM:SS.mmm) with a frame number and the time of day.
To measure delay, photograph the TV next to another screen in one shot and compare the two
readings. The time of day lets you compare several Chromecasts, as long as they have had
internet at some point to set their clocks.

> Google TV draws apps at 1920×1080 and upscales them to 4K, so on a 4K output the 1-pixel
> patterns are scaled. The info box warns you when that happens.

---

## Switching modes and startup options

With a remote, open the menu and choose **Mode > Switch to …**.

Google TV only shows one tile per app, so **Test Patterns** may not appear in the Apps row.
Without a remote, switch between Video Loop and Test Patterns with a **quick re-plug**:

1. Power on the Chromecast and wait for the video or pattern to appear.
2. **Within 2 minutes**, unplug the power and plug it back in.
3. It boots into the **other** mode.

If the Chromecast has been running for more than 2 minutes (for example, after a normal power
outage), it boots back into the **same** mode.

**Startup options** (menu > Startup):

| Setting | Values |
|---|---|
| Start in | **Last used** (default), **Video Loop** or **Test Patterns**. A fixed mode always boots into that mode. |
| Quick re-plug switch | On (default) / Off. It only applies when *Start in* is *Last used*. Turn it off if the power may flicker soon after boot. |

---

## Updating videos or the app

- **Change videos:** update the `videos` folder on the PC and run `install.bat` again.
- **Update the app:** replace the APK and run `install.bat` again. Settings and videos are kept.
  Installing an update closes the running app, so the app reopens itself in the same mode when
  the install finishes.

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
| Test Patterns tile is missing | Expected on Google TV. Use the menu or the [quick re-plug](#switching-modes-and-startup-options). |
| Screen goes black when the TV is turned off or switched to another input, and looks frozen | Nothing is wrong. The TV sends an HDMI-CEC standby command and the Chromecast sleeps with it. When the TV comes back the Chromecast wakes and the app carries on. To keep it running regardless, turn off Settings > Display & Sound > **HDMI-CEC** on the Chromecast. The TV remote will then no longer control it. |
| Surround check says "not supported" | The TV or receiver doesn't accept multichannel PCM over HDMI. Connect an AV receiver that does, or check the TV's audio output setting. |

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
| `TestPatternActivity.java` | Pattern rotation, remote keys, timing, menu contents |
| `PatternView.java` | Draws the 27 built-in patterns, info box and sync timer |
| `TonePlayer.java` | Streams the audio tests with AudioTrack: sweep, sine, pink noise, L/R, 5.1/7.1 and the A/V sync beep |
| `MenuPanel.java` | Remote menu overlay: faint icon, slide-in panel, pages and key handling |
| `MenuSections.java` | Startup and About sections shared by both modes |
| `AboutInfo.java` | Builds the About page (version, display, HDMI audio, storage, network) |
| `Util.java` | Folder scanning and full-screen helpers |
| `BootReceiver.java` | Starts the right mode at boot and handles the quick re-plug toggle. Reopens the app after an update. |
| `Prefs.java` | Saved settings. Uses `commit()` because power can be pulled at any time. |
| `install.bat` | One-click install and video copy |
| `.github/workflows/build.yml` | CI build that uploads the debug APK as an artifact |

Branches: `main` (current), `test-patterns` and `media3-player` (feature history).

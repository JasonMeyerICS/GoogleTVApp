VIDEO LOOP for Chromecast with Google TV
========================================
A tiny app that runs on the Chromecast itself: it starts when the Chromecast
boots and plays every video in its folder full-screen, in a loop, forever.
No PC needed once it's installed. Version 2.0.

Remote: Right = next video, Left = previous, Play/Pause = pause/resume,
OK = open the menu. Home leaves the app; open "Video Loop" from the Apps
row to resume.

REMOTE MENU (v2.0)
   When you use the remote, a faint round icon shows in the top-right corner.
   Press OK (or Menu) to open the menu. Up/Down = move, Left/Right = change,
   OK = select, Back = close. It closes by itself after 20 seconds.
   The menu has: play/pause/next/previous, a "Jump to" list of every video
   or pattern, pattern timing and display options, audio test signal and
   level, switch mode (Video Loop / Test Patterns), startup options, and an
   About page (version, display, HDMI audio formats, storage, network/IP).

   STARTUP OPTIONS: "Start in" = Last used (default), Video Loop, or Test
   Patterns. "Quick re-plug switch" = On (default) / Off; it only applies
   when starting in the last used mode.

   After an app update the app reopens itself in the same mode.

1) BUILD THE APK (pick one)
   A. Android Studio (free): File > Open > this folder. Wait for the sync to
      finish, then Build > Build App Bundle(s) / APK(s) > Build APK(s).
      The APK appears in app\build\outputs\apk\debug\app-debug.apk
   B. No installs: put this folder in a GitHub repository. The included
      workflow builds it automatically. Open the repo's Actions tab, click
      the latest run, download "VideoLoop-apk", unzip it, and put
      app-debug.apk next to install.bat.

2) INSTALL
   - Put platform-tools (with adb.exe) in this folder.
   - Put your videos in the "videos" folder. They play in alphabetical order.
     MP4 and MKV (H.264/H.265) both work. Audio in AAC, AC3, E-AC3 (Dolby
     Digital Plus), DTS and TrueHD plays on any TV: it is sent through HDMI
     when the TV/receiver supports it, otherwise decoded by the app.
   - Plug in the Chromecast (USB debugging on) and double-click install.bat.

TEST PATTERNS (signal quality)
   A second app, "Test Patterns", appears in the Apps row. It shows a new
   pattern every 10 seconds (adjustable), forever:
     color bars, grayscale & color ramps (banding), black level, white
     clipping, crosshatch geometry, overscan border, 1-px checkerboard and
     lines (sharpness/scaling), chroma 4:4:4 vs 4:2:0, full red/green/blue/
     white/black fields (dead pixels, uniformity), a motion test with an
     fps counter (dropped frames / HDMI dropouts), frame-skip checker,
     panning bars & ticker (judder), motion blur speeds, animated zone
     plate, A/V sync (flash + beep once a second), 5/20/50% gray fields,
     gamma check, saturation steps, small-text readability, and a color
     cycle (OLED care). 27 built-in patterns in all.
   Remote: Right/Left = next/previous, OK = open the menu (pause, jump to a
   pattern, audio and other settings), Info = info box on/off,
   Up/Down = more/less time per pattern (3, 5, 10, 15, 30, 60 or 120 s;
   remembered across reboots),
   hold Up = hide/show the info box (output resolution, refresh rate),
   hold Down = hide/show the timer, hold OK = audio test tone on/off,
   Back = restart at the first pattern and reset the timer to zero.
   Home leaves the app.

   AUDIO TEST: plays while Test Patterns is open. On by default (remembered
   across reboots), so it works with no remote. The default is a 20 Hz-20 kHz
   sine sweep (logarithmic, 10 seconds, repeating) at -18 dBFS (EBU line-up
   level). Pick another signal and level in the menu under Audio test:
     Sweep 20 Hz-20 kHz, 1 kHz sine, Pink noise,
     Left/right check (left = 1 beep, right = 2 beeps),
     5.1 surround check and 7.1 surround check (pink noise on each speaker
     in turn, 50 Hz tone on the subwoofer; the speaker name is shown on
     screen). The surround checks need a TV/receiver that accepts 6- or
     8-channel PCM over HDMI; otherwise the screen says "not supported".
   Levels: -30, -24, -20, -18, -12 or -6 dBFS.

   SYNC TIMER: a large count-up timer (HH:MM:SS.mmm) sits at the top of every
   pattern and image, with a frame number and the time of day under it. It
   keeps running across pattern changes. To measure delay or check sync,
   photograph the TV next to another screen (or the stream's output) in one
   shot: the difference between the two readings is the offset. The time of
   day lets you compare several Chromecasts, since they all set their clocks
   from the internet.
   Your own test images (png/jpg/webp) go in the "patterns" folder; they are
   shown after the built-in patterns.
   Start in this mode with:   install.bat patterns
   The Chromecast boots back into whichever app was opened last.

   SWITCHING MODES WITHOUT A REMOTE: Google TV only shows one tile per app,
   so "Test Patterns" may not appear in the Apps row. To switch between
   Video Loop and Test Patterns, do a quick re-plug: unplug the Chromecast
   within 2 minutes of the video/pattern appearing, then plug it back in.
   It comes up in the other mode. If it runs longer than 2 minutes (e.g. a
   normal power outage), it keeps the same mode on the next boot.

   NO VIDEOS = TEST PATTERNS: if the videos folder is empty, Video Loop goes
   straight to Test Patterns instead. Add videos and run install.bat to get
   back to video mode.
   Note: Google TV draws apps at 1920x1080 and upscales to 4K, so on a 4K
   output the 1-px patterns are scaled; the info box warns when that happens.

BLACK SCREEN WHEN THE TV IS OFF: when the TV is turned off or switched to
another input, it tells the Chromecast to sleep (HDMI-CEC). This is normal;
the app carries on when the TV comes back. To keep it running regardless,
turn off Settings > Display & Sound > HDMI-CEC on the Chromecast.

To change the videos later, update the "videos" folder and run install.bat again.

To stop it starting at boot, uninstall it: Settings > Apps > Video Loop > Uninstall,
or run:  platform-tools\adb uninstall local.videoloop

VIDEO LOOP for Chromecast with Google TV
========================================
A tiny app that runs on the Chromecast itself: it starts when the Chromecast
boots and plays every video in its folder full-screen, in a loop, forever.
No PC needed once it's installed.

Remote: Right = next video, Left = previous, OK = pause/resume.
Home leaves the app; open "Video Loop" from the Apps row to resume.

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
     MP4 (H.264/H.265) is the safest format.
   - Plug in the Chromecast (USB debugging on) and double-click install.bat.

To change the videos later, update the "videos" folder and run install.bat again.

To stop it starting at boot, uninstall it: Settings > Apps > Video Loop > Uninstall,
or run:  platform-tools\adb uninstall local.videoloop

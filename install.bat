@echo off
setlocal EnableDelayedExpansion
rem ------------------------------------------------------------------
rem  Installs Video Loop on the Chromecast and copies the "videos" folder.
rem  Run it again any time you change the videos.
rem ------------------------------------------------------------------
cd /d "%~dp0"
set PKG=local.videoloop
set REMOTE=/sdcard/Android/data/%PKG%/files/videos

set ADB=adb
if exist "platform-tools\adb.exe" set ADB=platform-tools\adb.exe
"%ADB%" version >nul 2>&1 || (
  echo adb.exe not found. Download "SDK Platform-Tools for Windows" from
  echo   https://developer.android.com/tools/releases/platform-tools
  echo and unzip it here so platform-tools\adb.exe exists.
  pause & exit /b 1
)

set APK=
if exist "VideoLoop.apk" set APK=VideoLoop.apk
if not defined APK if exist "app\build\outputs\apk\debug\app-debug.apk" set APK=app\build\outputs\apk\debug\app-debug.apk
if not defined APK if exist "app-debug.apk" set APK=app-debug.apk

echo Waiting for the Chromecast (accept "Allow USB debugging" on the TV if asked)...
"%ADB%" wait-for-device

if defined APK (
  echo Installing %APK% ...
  "%ADB%" install -r -g "%APK%" || (echo Install failed. & pause & exit /b 1)
) else (
  echo No APK found - skipping install and only copying videos.
)

rem Allow auto-start after boot, and keep the screensaver from covering videos.
"%ADB%" shell appops set %PKG% SYSTEM_ALERT_WINDOW allow
"%ADB%" shell settings put secure screensaver_enabled 0

rem Open the app once so its video folder exists, then mirror the local "videos" folder.
"%ADB%" shell am start -n %PKG%/.MainActivity >nul
timeout /t 3 /nobreak >nul
"%ADB%" shell am force-stop %PKG%
"%ADB%" shell mkdir -p %REMOTE%
"%ADB%" shell "rm -f %REMOTE%/*"

set COUNT=0
for %%F in ("videos\*") do (
  set /a COUNT+=1
  echo Copying %%~nxF ...
  "%ADB%" push "%%F" "%REMOTE%/" >nul || echo   Failed to copy %%~nxF
)
echo Copied !COUNT! video(s).

"%ADB%" shell am start -n %PKG%/.MainActivity >nul
echo.
echo Done. Video Loop is playing and will start by itself whenever the Chromecast boots.
echo You can unplug it from the PC now.
pause

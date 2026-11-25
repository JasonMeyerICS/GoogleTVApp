@echo off
setlocal EnableDelayedExpansion
rem ------------------------------------------------------------------
rem  Installs Video Loop on the Chromecast and copies the "videos" and
rem  "patterns" folders. Run it again any time you change them.
rem
rem    install.bat            start in video mode
rem    install.bat patterns   start in test-pattern mode
rem
rem  The Chromecast boots back into whichever mode was used last.
rem ------------------------------------------------------------------
cd /d "%~dp0"
set PKG=local.videoloop
set REMOTE=/sdcard/Android/data/%PKG%/files/videos
set REMOTE_PAT=/sdcard/Android/data/%PKG%/files/patterns
set START=.MainActivity
if /i "%~1"=="patterns" set START=.TestPatternActivity

set ADB=adb
if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if defined ANDROID_HOME if exist "%ANDROID_HOME%\platform-tools\adb.exe" set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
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

rem Optional test images for Test Patterns mode
"%ADB%" shell mkdir -p %REMOTE_PAT%
"%ADB%" shell "rm -f %REMOTE_PAT%/*"
set PCOUNT=0
if exist "patterns\" (
  for %%F in ("patterns\*") do (
    set /a PCOUNT+=1
    echo Copying %%~nxF ...
    "%ADB%" push "%%F" "%REMOTE_PAT%/" >nul || echo   Failed to copy %%~nxF
  )
)
echo Copied !PCOUNT! test image(s).

"%ADB%" shell am start -n %PKG%/%START% >nul
echo.
echo Done. It is running now and will start by itself whenever the Chromecast boots.
echo You can unplug it from the PC now.
pause

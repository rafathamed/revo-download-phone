@echo off
setlocal
call gradlew.bat :app:assembleDebug
if errorlevel 1 (
  echo.
  echo Build failed. Open this folder in Android Studio ^(JDK 17, Android SDK 35^) and check the Gradle output.
  pause
  exit /b 1
)
echo.
echo APK created at:
echo app\build\outputs\apk\debug\app-debug.apk
pause

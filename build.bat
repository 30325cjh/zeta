@echo off
setlocal
set "GRADLE_VERSION=9.8.0"
set "TOOLS_DIR=%USERPROFILE%\.worldseedviewer"
set "GRADLE_DIR=%TOOLS_DIR%\gradle-%GRADLE_VERSION%"
set "ZIP=%TOOLS_DIR%\gradle-%GRADLE_VERSION%-bin.zip"

where java >nul 2>nul
if errorlevel 1 (
  echo [ERROR] JDK 25 is required. Install JDK 25 and reopen this window.
  pause
  exit /b 1
)
java -version

if not exist "%GRADLE_DIR%\bin\gradle.bat" (
  if not exist "%TOOLS_DIR%" mkdir "%TOOLS_DIR%"
  echo Downloading Gradle %GRADLE_VERSION%...
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest 'https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip' -OutFile '%ZIP%'"
  if errorlevel 1 (echo [ERROR] Gradle download failed.& pause & exit /b 1)
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%ZIP%' -DestinationPath '%TOOLS_DIR%' -Force"
  if errorlevel 1 (echo [ERROR] Gradle extraction failed.& pause & exit /b 1)
)

call "%GRADLE_DIR%\bin\gradle.bat" clean build
if errorlevel 1 (
  echo [ERROR] Build failed. Check the Gradle output above.
  pause
  exit /b 1
)
echo.
echo Build complete. The installable JAR is in build\libs\
pause

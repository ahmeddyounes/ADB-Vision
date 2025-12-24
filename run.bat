@echo off
REM Run ADB Vision universal JAR
REM Requires Java 17 or later

set SCRIPT_DIR=%~dp0
set JAR_FILE=%SCRIPT_DIR%build\libs\ADB-Vision-1.0.0-universal.jar

if not exist "%JAR_FILE%" (
    echo JAR file not found. Building...
    cd /d "%SCRIPT_DIR%"
    call gradlew.bat universal || gradle universal
)

java -jar "%JAR_FILE%" %*

# ADB Vision

A JavaFX desktop application for connecting to Android STB (Set-Top Box) devices via ADB over WiFi, taking screenshots, and recording screen activity.

## Features

- **Auto-Discovery**: Scan your local network to find STB devices with ADB enabled
- **Manual Connection**: Connect to devices by entering IP address directly
- **Screenshots**: Capture and save screenshots instantly
- **Screen Recording**: Record device screen (up to 3 minutes per recording)
- **Dark Theme**: Modern dark UI theme

## Requirements

- Java 21 or later
- ADB (Android Debug Bridge) - bundled or system-installed

## Building

```bash
./gradlew build
```

## Running

```bash
./gradlew run
```

## Usage

1. **Enable ADB over WiFi on your STB device**:
   - Enable Developer Options on your Android STB
   - Enable USB Debugging
   - Connect via USB and run: `adb tcpip 5555`
   - Disconnect USB

2. **Discover or Connect**:
   - Click "Scan Network" to auto-discover devices
   - Or click "Add Manual" to enter an IP address directly

3. **Take Screenshots/Record**:
   - Select a connected device from the list
   - Click "Take Screenshot" for instant capture
   - Click "Start Recording" to begin recording (click again to stop)

4. **Files are saved** to your Desktop by default (configurable via Browse button)

## Project Structure

```
src/main/java/com/adbvision/
├── App.java                    # Application entry point
├── controller/
│   └── MainController.java     # UI controller
├── service/
│   ├── AdbService.java         # ADB command wrapper
│   ├── DeviceDiscovery.java    # Network scanning
│   └── MediaService.java       # Screenshot/recording
├── model/
│   └── Device.java             # Device data model
└── util/
    └── AdbPathResolver.java    # ADB path resolution
```

## Bundling ADB

To bundle ADB binaries with the application, place them in:

- `src/main/resources/adb/mac/adb` (macOS)
- `src/main/resources/adb/windows/adb.exe` (Windows)
- `src/main/resources/adb/linux/adb` (Linux)

If bundled ADB is not found, the application will fall back to system-installed ADB.
